package com.algofuture.premarket.application.service;

import com.algofuture.premarket.application.port.out.DayStorePort;
import com.algofuture.premarket.application.port.out.HistoryPort;
import com.algofuture.premarket.application.port.out.NewsCalendarPort;
import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.Instrument;
import com.algofuture.premarket.domain.model.MarketSeries;
import com.algofuture.premarket.domain.model.NewsCalendar;
import com.algofuture.premarket.domain.model.Session;
import com.algofuture.premarket.domain.service.DayBuilder;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * The per-day statistics: one {@link DayRecord} per instrument and trading day, kept in table premarket_day and in
 * memory. At startup it loads the table (in the background, so the bots start as usual). An empty table is built from
 * the whole history only when {@code premarket.build-if-missing} is true (a one-off job that needs ~1 GB: run it
 * locally, never in the ECS task). Recent days come from a window of the last {@link #WINDOW_DAYS} days of bars kept in
 * memory: after each close ({@code premarket.update-cron}) the finished days are added to the table, and a report for
 * today is computed from the window with the bars up to the request.
 */
@ApplicationScoped
public class PremarketStatsService {
    /**
     * Bump when DayRecord, DayBuilder or the news calendar change: rows of another version are ignored and must be
     * rebuilt (premarket.build-if-missing). Version 4: calendar extended to December 2026.
     */
    static final int VERSION = 4;
    /** Days of bars kept in memory; enough for the 60-day range percentile and the 20-day ADR of the newest days. */
    static final int WINDOW_DAYS = 140;
    /** A day is final once its New York session is over. */
    static final LocalTime SESSION_END = LocalTime.of(16, 15);
    private static final Logger LOG = Logger.getLogger(PremarketStatsService.class);

    public enum State { DISABLED, LOADING, READY, MISSING, FAILED }

    private final HistoryPort history;
    private final NewsCalendarPort news;
    private final DayStorePort store;
    private final boolean enabled;
    private final boolean buildIfMissing;
    private final Set<LocalDate> dataHoles;
    private final Clock clock;
    private final CountDownLatch loaded = new CountDownLatch(1);
    private volatile State state = State.DISABLED;
    /** Final days, stored in premarket_day; read without locking while the window refreshes. */
    private final Map<Instrument, ConcurrentSkipListMap<LocalDate, DayRecord>> days = new EnumMap<>(Instrument.class);
    /** The last WINDOW_DAYS days of bars, and the days built from them (today included, possibly unfinished). */
    private final Map<Instrument, MarketSeries> window = new EnumMap<>(Instrument.class);
    private final Map<Instrument, TreeMap<LocalDate, DayRecord>> recent = new EnumMap<>(Instrument.class);
    private Instant windowEnd;

    @Inject
    public PremarketStatsService(HistoryPort history, NewsCalendarPort news, DayStorePort store,
                                 @ConfigProperty(name = "premarket.enabled") boolean enabled,
                                 @ConfigProperty(name = "premarket.build-if-missing") boolean buildIfMissing,
                                 @ConfigProperty(name = "premarket.data-holes") String dataHoles) {
        this(history, news, store, enabled, buildIfMissing, dataHoles, Clock.systemUTC());
    }

    PremarketStatsService(HistoryPort history, NewsCalendarPort news, DayStorePort store, boolean enabled,
                          boolean buildIfMissing, String dataHoles, Clock clock) {
        this.history = history;
        this.news = news;
        this.store = store;
        this.enabled = enabled;
        this.buildIfMissing = buildIfMissing;
        this.clock = clock;
        this.dataHoles = Arrays.stream(dataHoles.split(",")).map(String::trim).filter(v -> !v.isEmpty())
                .map(LocalDate::parse).collect(Collectors.toCollection(TreeSet::new));
        for (Instrument instrument : Instrument.values()) {
            days.put(instrument, new ConcurrentSkipListMap<>());
        }
    }

    void onStart(@Observes StartupEvent event) {
        if (!enabled) {
            LOG.info("Premarket report off (premarket.enabled=false)");
            loaded.countDown();
            return;
        }
        state = State.LOADING;
        Thread.ofPlatform().daemon().name("premarket-stats").start(() -> {
            try {
                state = load() ? State.READY : State.MISSING;
            } catch (Exception e) {
                state = State.FAILED;
                LOG.error("Premarket statistics could not be loaded", e);
            } finally {
                loaded.countDown();
            }
            // the stored days answer reports from here on; the window of recent bars (today's report, the days not
            // stored yet) loads after, and a request for today waits for it
            if (state == State.READY) {
                try {
                    catchUp();
                } catch (Exception e) {
                    LOG.error("Premarket: the recent days could not be brought up to date", e);
                }
            }
        });
    }

    /** Loads (or builds) the stored days. @return false when the table is empty and building it is not allowed here */
    boolean load() {
        long start = System.nanoTime();
        List<DayRecord> rows = store.load(VERSION);
        if (rows.isEmpty()) {
            if (!buildIfMissing) {
                LOG.warn("Premarket report off: table premarket_day has no rows of version " + VERSION + ". Build it "
                        + "once by starting the app with PREMARKET_BUILD_IF_MISSING=true (needs ~1 GB of memory).");
                return false;
            }
            buildAll();
        } else {
            for (DayRecord d : rows) {
                days.get(d.instrument()).put(d.date(), d);
            }
            LOG.infof("Premarket statistics loaded from premarket_day in %d ms (%s)",
                    (System.nanoTime() - start) / 1_000_000, summary());
        }
        return true;
    }

    /** Builds every day from the whole history and stores the final ones. */
    private void buildAll() {
        long start = System.nanoTime();
        Map<Instrument, MarketSeries> series = new EnumMap<>(Instrument.class);
        Instant now = clock.instant();
        for (Instrument instrument : Instrument.values()) {
            series.put(instrument, history.bars(instrument, history.start(), now));
            LOG.infof("Premarket: read %d bars of %s", series.get(instrument).size(), instrument);
        }
        List<DayRecord> finals = new ArrayList<>();
        builder().build(series).forEach((instrument, list) -> list.stream().filter(d -> isFinal(d.date())).forEach(d -> {
            days.get(instrument).put(d.date(), d);
            finals.add(d);
        }));
        store.save(finals, VERSION);
        LOG.infof("Premarket statistics built from the whole history in %d s and stored in premarket_day (%s)",
                (System.nanoTime() - start) / 1_000_000_000, summary());
    }

    /** After each close: adds the days finished since the last stored one. */
    @Scheduled(identity = "premarket-update", cron = "{premarket.update-cron}", timeZone = "America/New_York",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void dailyUpdate() {
        if (state == State.READY) {
            catchUp();
        }
    }

    /** Refreshes the window and stores every final day after the last stored one. */
    synchronized void catchUp() {
        long start = System.nanoTime();
        refreshWindow();
        LOG.debugf("Premarket: window of recent bars refreshed in %d ms", (System.nanoTime() - start) / 1_000_000);
        List<DayRecord> added = new ArrayList<>();
        for (Instrument instrument : Instrument.values()) {
            ConcurrentSkipListMap<LocalDate, DayRecord> stored = days.get(instrument);
            LocalDate last = stored.isEmpty() ? LocalDate.MIN : stored.lastKey();
            recent.getOrDefault(instrument, new TreeMap<>()).values().stream()
                    .filter(d -> d.date().isAfter(last) && isFinal(d.date()))
                    .forEach(d -> {
                        stored.put(d.date(), d);
                        added.add(d);
                    });
        }
        if (!added.isEmpty()) {
            store.save(added, VERSION);
            LOG.infof("Premarket: stored %d new days (%s)", added.size(), summary());
        }
    }

    /**
     * Loads the window (from {@link #WINDOW_DAYS} days before the oldest last stored day, so a long stop is caught up
     * with full history), or appends the bars since its end; then rebuilds the window's days.
     */
    private synchronized void refreshWindow() {
        Instant now = clock.instant();
        long started = System.nanoTime();
        boolean first = windowEnd == null;
        if (windowEnd == null) {
            LocalDate base = days.values().stream().filter(m -> !m.isEmpty()).map(ConcurrentSkipListMap::lastKey)
                    .min(LocalDate::compareTo).filter(d -> d.isBefore(today())).orElse(today());
            Instant start = base.minusDays(WINDOW_DAYS).atStartOfDay(Session.ZONE).toInstant();
            for (Instrument instrument : Instrument.values()) {
                window.put(instrument, history.bars(instrument, start, now));
            }
        } else {
            long keepFrom = now.minus(Duration.ofDays(WINDOW_DAYS)).getEpochSecond() / 60;
            for (Instrument instrument : Instrument.values()) {
                MarketSeries more = history.bars(instrument, windowEnd, now);
                window.put(instrument, MarketSeries.concat(window.get(instrument), more).from(keepFrom));
            }
        }
        windowEnd = now;
        builder().build(window).forEach((instrument, list) -> {
            TreeMap<LocalDate, DayRecord> byDate = new TreeMap<>();
            list.forEach(d -> byDate.put(d.date(), d));
            recent.put(instrument, byDate);
        });
        if (first) {
            LOG.infof("Premarket: window of the last %d days of bars loaded in %d s", WINDOW_DAYS,
                    (System.nanoTime() - started) / 1_000_000_000);
        }
    }

    // ---- reads

    public State state() {
        return state;
    }

    /** Waits up to {@code timeout} while loading, so a request right after startup gets its report, not a 503. */
    public void awaitLoaded(Duration timeout) {
        if (state == State.LOADING) {
            try {
                loaded.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Final days of an instrument, in date order: what the similar days are picked from. */
    public List<DayRecord> days(Instrument instrument) {
        ready();
        return List.copyOf(days.get(instrument).values());
    }

    /**
     * The day of a date: a stored day, or, for a day after the last stored one (today), the day built from the window
     * with the bars up to now. An unfinished day has no outcome yet.
     */
    public Optional<DayRecord> day(Instrument instrument, LocalDate date) {
        ready();
        ConcurrentSkipListMap<LocalDate, DayRecord> storedDays = days.get(instrument);
        DayRecord stored = storedDays.get(date);
        if (stored != null) {
            return Optional.of(stored);
        }
        if (date.isAfter(today()) || (!storedDays.isEmpty() && !date.isAfter(storedDays.lastKey()))) {
            return Optional.empty();   // the future, or a past day without trading (weekend, holiday)
        }
        return liveDay(instrument, date);
    }

    /** A day after the last stored one, from the window refreshed with the bars up to now. */
    private synchronized Optional<DayRecord> liveDay(Instrument instrument, LocalDate date) {
        refreshWindow();
        return Optional.ofNullable(recent.getOrDefault(instrument, new TreeMap<>()).get(date));
    }

    /** First date with complete data before New York. */
    public LocalDate firstDate(Instrument instrument) {
        ready();
        return days.get(instrument).values().stream()
                .filter(d -> d.exclusion() != DayRecord.Exclusion.NO_DATA_BEFORE_NEW_YORK)
                .findFirst().orElseThrow().date();
    }

    /** The last date a report can be asked for: today (New York). */
    public LocalDate lastDate() {
        return today();
    }

    /** True for today's date while its New York session is not over. */
    public boolean isUnfinished(LocalDate date) {
        return !isFinal(date);
    }

    private void ready() {
        if (state != State.READY) {
            throw new NotReadyException(state);
        }
    }

    // ---- helpers

    private DayBuilder builder() {
        NewsCalendar calendar;
        try {
            calendar = news.calendar();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new DayBuilder(calendar::on, dataHoles);
    }

    private LocalDate today() {
        return ZonedDateTime.now(clock.withZone(Session.ZONE)).toLocalDate();
    }

    private boolean isFinal(LocalDate date) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(Session.ZONE));
        return date.isBefore(now.toLocalDate()) || (date.equals(now.toLocalDate()) && !now.toLocalTime().isBefore(SESSION_END));
    }

    private String summary() {
        return Arrays.stream(Instrument.values())
                .map(i -> {
                    ConcurrentSkipListMap<LocalDate, DayRecord> m = days.get(i);
                    return i + " " + m.size() + " days" + (m.isEmpty() ? "" : " to " + m.lastKey()) + ", "
                            + m.values().stream().filter(DayRecord::counts).count() + " in the statistics";
                })
                .collect(Collectors.joining("; "));
    }

    /** The statistics are off, still loading, missing or failed to load. */
    public static class NotReadyException extends RuntimeException {
        private final State state;

        NotReadyException(State state) {
            super("Premarket statistics are " + state);
            this.state = state;
        }

        public State state() {
            return state;
        }
    }
}

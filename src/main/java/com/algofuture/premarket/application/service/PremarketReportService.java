package com.algofuture.premarket.application.service;

import com.algofuture.premarket.application.port.out.HistoryPort;
import com.algofuture.premarket.application.port.out.NewsCalendarPort;
import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.DayRecord.Exclusion;
import com.algofuture.premarket.domain.model.Instrument;
import com.algofuture.premarket.domain.model.LevelName;
import com.algofuture.premarket.domain.model.MarketSeries;
import com.algofuture.premarket.domain.model.NewsCalendar;
import com.algofuture.premarket.domain.model.NewsType;
import com.algofuture.premarket.domain.model.PremarketReport;
import com.algofuture.premarket.domain.model.PremarketReport.NewsEvent;
import com.algofuture.premarket.domain.model.Report;
import com.algofuture.premarket.domain.model.Session;
import com.algofuture.premarket.domain.service.Candles;
import com.algofuture.premarket.domain.service.IntradayTouch;
import com.algofuture.premarket.domain.service.ReportBuilder;
import com.algofuture.premarket.domain.service.SessionSize;
import com.algofuture.premarket.domain.service.SimilarDays;
import com.algofuture.premarket.domain.service.TrackRecord;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Builds the premarket report of one date for NQ and ES from the stored statistics. Only days before the requested
 * date are compared, so a report never uses what happened after it.
 */
@ApplicationScoped
public class PremarketReportService {
    /** How long a request waits for statistics that are still loading before answering 503. */
    static final Duration LOAD_WAIT = Duration.ofSeconds(30);

    /**
     * The chart of section 1: 3-hour candles over the sessions before the requested day, as many as stay readable
     * next to the zone labels (~90 candles), and the day itself up to 09:29.
     */
    static final int CONTEXT_SESSIONS = 10;
    static final int CONTEXT_CANDLE_MINUTES = 180;
    /** The expected range is ranked against the New York ranges of this many recent sessions. */
    static final int RECENT_SESSIONS = 250;

    /** Intraday models already fitted, by instrument and date (a fit takes seconds; the same day is asked often). */
    private final Map<String, IntradayTouch> intradayModels = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, IntradayTouch> eldest) {
                    return size() > 20;
                }
            });
    private final PremarketStatsService store;
    private final NewsCalendarPort calendar;
    private final HistoryPort history;

    public PremarketReportService(PremarketStatsService store, NewsCalendarPort calendar, HistoryPort history) {
        this.store = store;
        this.calendar = calendar;
        this.history = history;
    }

    /** @param requestNews news the caller sent for that date; empty to use the historical calendar */
    public PremarketReport report(LocalDate date, List<NewsEvent> requestNews) {
        return report(date, requestNews, null);
    }

    /**
     * @param asOf New York time during the session (09:31-16:00) to update the zones to, with the bars before it;
     *             null for the report as of 09:29
     */
    public PremarketReport report(LocalDate date, List<NewsEvent> requestNews, LocalTime asOf) {
        store.awaitLoaded(LOAD_WAIT);
        LocalDate first = null;
        LocalDate last = null;
        for (Instrument instrument : Instrument.values()) {
            first = first == null || store.firstDate(instrument).isAfter(first) ? store.firstDate(instrument) : first;
            last = store.lastDate();
        }
        if (date.isBefore(first) || date.isAfter(last)) {
            throw new UnavailableException(404, "Data only covers " + first + " to " + last + ".");
        }
        boolean fromRequest = requestNews != null && !requestNews.isEmpty();
        NewsType requestType = fromRequest
                ? requestNews.stream().map(n -> NewsType.parse(n.type())).reduce(NewsType.NONE, NewsType::strongest)
                : null;

        List<Report> reports = new ArrayList<>();
        for (Instrument instrument : Instrument.values()) {
            reports.add(instrumentReport(instrument, date, requestType, asOf));
        }

        NewsCalendar news = calendar();
        LocalDate monday = date.with(DayOfWeek.MONDAY);
        List<NewsEvent> week = news.between(monday, monday.plusDays(4)).stream()
                .map(e -> new NewsEvent(e.date(), e.type().label(), e.time(), null))
                .toList();
        List<NewsEvent> today = fromRequest
                ? requestNews.stream().map(n -> new NewsEvent(date, n.type().toUpperCase(java.util.Locale.ROOT), n.time(), n.description())).toList()
                : week.stream().filter(e -> e.date().equals(date)).toList();

        List<String> notes = new ArrayList<>();
        DayRecord nq = store.day(Instrument.NQ, date).orElseThrow();
        if (fromRequest && requestType != nq.conditions().news()) {
            notes.add("The news type comes from the request (" + requestType.label() + "); the historical calendar says "
                    + nq.conditions().news().label() + ".");
        }
        LocalDate requested = date;
        long valid = store.days(Instrument.NQ).stream().filter(d -> d.counts() && d.date().isBefore(requested)).count();
        long excluded = store.days(Instrument.NQ).stream().filter(d -> !d.counts() && d.date().isBefore(requested)).count();
        notes.add("Only days before " + date + " are compared: " + valid + " valid days per market; " + excluded
                + " left out (short or incomplete session, a gap in the data, or no prior history).");
        if (asOf != null) {
            notes.add("Zones updated to " + asOf + " New York time with the bars before it: the % is the chance of being "
                    + "reached between " + asOf + " and 16:00.");
        } else if (store.isUnfinished(date)) {
            notes.add("Built during the day: it uses the bars up to " + nq.refTime() + " New York time; the New York "
                    + "session has not finished.");
        } else if (nq.exclusion() == Exclusion.SHORT_OR_INCOMPLETE_SESSION) {
            notes.add("That day's New York session was short or is incomplete in the data; the report only uses data "
                    + "before 09:30.");
        }
        NewsCalendar cal = calendar();
        notes.add("The news calendar covers CPI, NFP and FOMC from " + cal.firstDate() + " to " + cal.lastDate()
                + "; other news only appears when the request sends it.");

        DayRecord.Conditions c = nq.conditions();
        return new PremarketReport(date, first, last, reports, c.relativeStrength(),
                c.strengthGroup() == null ? null : c.strengthGroup().label(), today, week,
                fromRequest ? "request" : "historical calendar", notes);
    }

    private Report instrumentReport(Instrument instrument, LocalDate date, NewsType requestType, LocalTime asOf) {
        DayRecord day = store.day(instrument, date).orElseThrow(() -> new UnavailableException(404,
                "No data for " + instrument + " on " + date + " (weekend, holiday or a gap in the data)."));
        // data before New York that reaches 09:00 but starts late (a pause in the live feed) still gives a report,
        // with a note; the day stays out of the statistics either way
        boolean lateStart = day.exclusion() == Exclusion.NO_DATA_BEFORE_NEW_YORK && day.refTime().compareTo("09:00") >= 0;
        if (day.exclusion() == Exclusion.NO_DATA_BEFORE_NEW_YORK && !lateStart && store.isUnfinished(date)) {
            throw new UnavailableException(422, "Today's premarket report is available from 09:00 New York time, once "
                    + "the session before New York has data up to then.");
        }
        if (day.exclusion() != null && day.exclusion() != Exclusion.SHORT_OR_INCOMPLETE_SESSION && !lateStart) {
            throw new UnavailableException(422, "Cannot build the report for " + date + " (" + instrument + "): "
                    + day.exclusion().label() + ".");
        }
        if (requestType != null) {
            day = withNews(day, requestType);
        }
        List<DayRecord> pool = store.days(instrument).stream()
                .filter(d -> d.counts() && d.date().isBefore(date))
                .toList();
        List<String> notes = lateStart
                ? List.of("the data before New York has a pause in the feed (it does not start at 18:00), so the "
                + "pre-New York high and low may miss part of the Asia session.")
                : List.of();
        SessionSize.Model size = pool.size() >= SessionSize.MIN_DAYS ? SessionSize.fit(pool) : null;
        double[] recent = pool.subList(Math.max(0, pool.size() - RECENT_SESSIONS), pool.size()).stream()
                .mapToDouble(d -> d.outcome().high() - d.outcome().low()).toArray();
        LocalTime chartEnd = asOf == null ? Session.NEW_YORK.start() : asOf;
        Report report = new ReportBuilder(day, SimilarDays.select(day, pool), size, recent)
                .build(requestType != null ? "request" : "historical calendar", notes,
                        contextCandles(instrument, day, chartEnd), TrackRecord.of(pool, date));
        return asOf == null ? report : report.withIntraday(intraday(instrument, day, pool, size, asOf));
    }

    /**
     * The zones at {@code asOf}: reached ones with their time, the others with the chance of being reached by 16:00
     * ({@link IntradayTouch}), all in the day's contract prices.
     */
    private Report.Intraday intraday(Instrument instrument, DayRecord day, List<DayRecord> pool, SessionSize.Model size,
                                     LocalTime asOf) {
        if (size == null) {
            throw new UnavailableException(422, "Not enough history before " + day.date() + " to update the zones.");
        }
        int minutes = (int) Duration.between(Session.NEW_YORK.start(), asOf).toMinutes();
        Instant from = day.date().atTime(Session.NEW_YORK.start()).atZone(Session.ZONE).toInstant();
        MarketSeries bars = history.bars(instrument, from, from.plusSeconds(minutes * 60L));
        int last = bars.size() == 0 ? -1 : newYorkMinute(bars.utcMinute(bars.size() - 1));
        if (last != minutes - 1) {
            String until = last < 0 ? "no New York bars yet" : "bars up to " + Session.newYorkTime(last);
            throw new UnavailableException(422, "Cannot update " + instrument + " to " + asOf + " on " + day.date()
                    + ": the data has " + until + ".");
        }
        double adj = day.adjustment();
        double open = bars.open(0) - adj;
        double high = Double.NEGATIVE_INFINITY;
        double low = Double.POSITIVE_INFINITY;
        double closeHigh = open;
        double closeLow = open;
        for (int i = 0; i < bars.size(); i++) {
            high = Math.max(high, bars.high(i) - adj);
            low = Math.min(low, bars.low(i) - adj);
            closeHigh = Math.max(closeHigh, bars.close(i) - adj);
            closeLow = Math.min(closeLow, bars.close(i) - adj);
        }
        double lastClose = bars.close(bars.size() - 1) - adj;
        double ref = day.contractPrice(day.refPrice());
        IntradayTouch model = intradayModels.computeIfAbsent(instrument + " " + day.date(), k -> IntradayTouch.fit(pool, size));
        IntradayTouch.State state = new IntradayTouch.State(ref, lastClose, closeHigh, closeLow, size.forecast(day), minutes);
        List<Report.IntradayLevel> levels = new ArrayList<>();
        for (Map.Entry<Double, LevelName> z : IntradayTouch.zones(day.levels(), day.refPrice(), day.adr()).entrySet()) {
            double price = day.contractPrice(z.getKey());
            boolean above = price > ref;
            String reachedAt = null;
            for (int i = 0; i < bars.size() && reachedAt == null; i++) {
                if (above ? bars.high(i) - adj >= price : bars.low(i) - adj <= price) {
                    reachedAt = Session.newYorkTime(newYorkMinute(bars.utcMinute(i)));
                }
            }
            levels.add(new Report.IntradayLevel(z.getValue().name(),
                    reachedAt == null ? Math.round(model.probability(state, price) * 100) / 100.0 : null, reachedAt));
        }
        return new Report.Intraday(asOf.toString(), lastClose, high, low, levels);
    }

    private static int newYorkMinute(long utcMinute) {
        ZonedDateTime t = Instant.ofEpochSecond(utcMinute * 60).atZone(Session.ZONE);
        return Session.newYorkMinute(t.toLocalTime());
    }

    /** 3-hour candles from the start of the CONTEXT_SESSIONS-th session before the day to {@code end} that day. */
    private List<Report.Candle> contextCandles(Instrument instrument, DayRecord day, LocalTime end) {
        List<DayRecord> past = store.days(instrument).stream().filter(d -> d.date().isBefore(day.date())).toList();
        LocalDate first = past.isEmpty() ? day.date() : past.get(Math.max(0, past.size() - CONTEXT_SESSIONS)).date();
        Instant from = first.minusDays(1).atTime(Session.DAY_START).atZone(Session.ZONE).toInstant();
        Instant to = day.date().atTime(end).atZone(Session.ZONE).toInstant();
        return Candles.of(history.bars(instrument, from, to), CONTEXT_CANDLE_MINUTES, day.adjustment());
    }

    private NewsCalendar calendar() {
        try {
            return calendar.calendar();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static DayRecord withNews(DayRecord d, NewsType type) {
        DayRecord.Conditions c = d.conditions();
        DayRecord.Conditions changed = new DayRecord.Conditions(c.gapPct(), c.gapType(), c.beforeNyRange(),
                c.rangePercentile(), c.rangeGroup(), c.openPosition(), c.relativeStrength(), c.strengthGroup(), type);
        return new DayRecord(d.instrument(), d.date(), d.exclusion(), d.adjustment(), d.refPrice(), d.refTime(), d.adr(),
                d.levels(), changed, d.outcome(), d.beforeNyCandles());
    }

    /** A request that cannot be answered; {@code status} is the HTTP status to return. */
    public static class UnavailableException extends RuntimeException {
        private final int status;

        public UnavailableException(int status, String message) {
            super(message);
            this.status = status;
        }

        public int status() {
            return status;
        }
    }
}

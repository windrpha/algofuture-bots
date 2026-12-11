package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.DayRecord.Conditions;
import com.algofuture.premarket.domain.model.DayRecord.Exclusion;
import com.algofuture.premarket.domain.model.DayRecord.GapType;
import com.algofuture.premarket.domain.model.DayRecord.LevelOutcome;
import com.algofuture.premarket.domain.model.DayRecord.OpenPosition;
import com.algofuture.premarket.domain.model.DayRecord.Outcome;
import com.algofuture.premarket.domain.model.DayRecord.RangeGroup;
import com.algofuture.premarket.domain.model.DayRecord.Reaction;
import com.algofuture.premarket.domain.model.DayRecord.Side;
import com.algofuture.premarket.domain.model.DayRecord.StrengthGroup;
import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.Instrument;
import com.algofuture.premarket.domain.model.LevelName;
import com.algofuture.premarket.domain.model.MarketSeries;
import com.algofuture.premarket.domain.model.NewsType;
import com.algofuture.premarket.domain.model.Session;
import com.algofuture.premarket.domain.model.Thresholds;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Turns the 1-minute history into one {@link DayRecord} per trading date. Bars are grouped by New York trading date
 * ({@link Session#tradingDate}); levels and conditions use only bars before 09:30 of that date and earlier dates.
 */
public final class DayBuilder {
    /** Candles before New York for the plan chart: 15 minutes each, 62 from 18:00 to 09:30. */
    static final int BLOCK_MINUTES = 15;
    static final int BLOCKS = Session.BEFORE_NEW_YORK_MINUTES / BLOCK_MINUTES;
    /** Data before New York must start by 20:00 and reach 09:00 to count. */
    static final int LATEST_FIRST_BEFORE_NY = 120;
    static final int EARLIEST_LAST_BEFORE_NY = 900;

    private final Function<LocalDate, NewsType> news;
    private final Set<LocalDate> dataHoles;

    public DayBuilder(Function<LocalDate, NewsType> news, Set<LocalDate> dataHoles) {
        this.news = news;
        this.dataHoles = Set.copyOf(dataHoles);
    }

    public Map<Instrument, List<DayRecord>> build(Map<Instrument, MarketSeries> series) {
        Map<Instrument, TreeMap<LocalDate, DayBars>> bars = new EnumMap<>(Instrument.class);
        series.forEach((instrument, s) -> bars.put(instrument, collect(s)));
        Map<LocalDate, Double> strength = relativeStrength(bars.get(Instrument.NQ), bars.get(Instrument.ES));
        Map<Instrument, List<DayRecord>> out = new EnumMap<>(Instrument.class);
        bars.forEach((instrument, days) -> out.put(instrument, records(instrument, days, strength)));
        return out;
    }

    static TreeMap<LocalDate, DayBars> collect(MarketSeries s) {
        TreeMap<LocalDate, DayBars> days = new TreeMap<>();
        long hour = Long.MIN_VALUE;
        ZoneOffset offset = null;
        for (int i = 0; i < s.size(); i++) {
            long minute = s.utcMinute(i);
            if (minute / 60 != hour) {          // New York offsets only change on whole UTC hours
                hour = minute / 60;
                offset = Session.ZONE.getRules().getOffset(Instant.ofEpochSecond(hour * 3600));
            }
            LocalDateTime ny = LocalDateTime.ofEpochSecond(minute * 60, 0, offset);
            LocalTime t = ny.toLocalTime();
            DayBars d = days.computeIfAbsent(Session.tradingDate(ny), DayBars::new);
            d.anyBar(s.high(i), s.low(i));
            int nyMinute = Session.newYorkMinute(t);
            if (nyMinute >= 0) {
                d.newYork(nyMinute, s.open(i), s.high(i), s.low(i), s.close(i), s.adjustment(i));
                continue;
            }
            int before = Session.beforeNewYorkMinute(t);
            if (before >= 0) {
                d.beforeNewYork(before, Session.of(t).orElseThrow(), s.open(i), s.high(i), s.low(i), s.close(i), s.adjustment(i));
            }
        }
        return days;
    }

    private List<DayRecord> records(Instrument instrument, TreeMap<LocalDate, DayBars> days, Map<LocalDate, Double> strength) {
        Map<LocalDate, double[]> weeks = new HashMap<>();
        Map<YearMonth, double[]> months = new HashMap<>();
        for (DayBars d : days.values()) {
            extend(weeks.computeIfAbsent(weekStart(d.date), k -> emptyRange()), d.anyHigh, d.anyLow);
            extend(months.computeIfAbsent(YearMonth.from(d.date), k -> emptyRange()), d.anyHigh, d.anyLow);
        }
        List<DayRecord> out = new ArrayList<>();
        List<Double> newYorkRanges = new ArrayList<>();
        List<Double> beforeRanges = new ArrayList<>();
        DayBars previous = null;
        LocalDate week = null;
        YearMonth month = null;
        double[] weekSoFar = emptyRange();
        double[] monthSoFar = emptyRange();
        for (DayBars d : days.values()) {
            if (!weekStart(d.date).equals(week)) {
                week = weekStart(d.date);
                weekSoFar = emptyRange();
            }
            if (!YearMonth.from(d.date).equals(month)) {
                month = YearMonth.from(d.date);
                monthSoFar = emptyRange();
            }
            if (previous != null && d.beforeCount > 0) {
                out.add(record(instrument, d, previous, weekSoFar, weeks.get(week.minusWeeks(1)), monthSoFar,
                        months.get(month.minusMonths(1)), newYorkRanges, beforeRanges, strength.get(d.date)));
            }
            extend(weekSoFar, d.anyHigh, d.anyLow);
            extend(monthSoFar, d.anyHigh, d.anyLow);
            if (d.newYorkCount > 0) {
                previous = d;
            }
            if (d.fullNewYork()) {
                newYorkRanges.add(d.newYorkHigh() - d.newYorkLow());
            }
            if (d.beforeNewYorkComplete()) {
                beforeRanges.add(d.beforeHigh() - d.beforeLow());
            }
        }
        return out;
    }

    private DayRecord record(Instrument instrument, DayBars d, DayBars previous, double[] weekSoFar, double[] previousWeek,
                             double[] monthSoFar, double[] previousMonth, List<Double> newYorkRanges,
                             List<Double> beforeRanges, Double strength) {
        boolean previousInData = dataHoles.stream().noneMatch(h -> h.isAfter(previous.date) && h.isBefore(d.date));
        boolean history = newYorkRanges.size() >= Thresholds.ADR_DAYS && beforeRanges.size() >= Thresholds.RANGE_LOOKBACK_DAYS;
        Exclusion exclusion = !d.beforeNewYorkComplete() ? Exclusion.NO_DATA_BEFORE_NEW_YORK
                : !previousInData ? Exclusion.MISSING_PREVIOUS_SESSION
                : !history ? Exclusion.NOT_ENOUGH_HISTORY
                : !d.fullNewYork() ? Exclusion.SHORT_OR_INCOMPLETE_SESSION
                : null;

        double ref = d.lastBeforeClose;
        double beforeHigh = d.beforeHigh();
        double beforeLow = d.beforeLow();
        double pdh = previous.newYorkHigh();
        double pdl = previous.newYorkLow();
        double pdc = previous.newYorkClose();

        Map<LevelName, Double> levels = new EnumMap<>(LevelName.class);
        putIfFinite(levels, LevelName.BEFORE_NY_HIGH, beforeHigh);
        putIfFinite(levels, LevelName.BEFORE_NY_LOW, beforeLow);
        putIfFinite(levels, LevelName.ASIA_HIGH, d.sessionHigh[Session.ASIA.ordinal()]);
        putIfFinite(levels, LevelName.ASIA_LOW, d.sessionLow[Session.ASIA.ordinal()]);
        putIfFinite(levels, LevelName.LONDON_HIGH, d.sessionHigh[Session.LONDON.ordinal()]);
        putIfFinite(levels, LevelName.LONDON_LOW, d.sessionLow[Session.LONDON.ordinal()]);
        putIfFinite(levels, LevelName.PREMARKET_HIGH, d.sessionHigh[Session.PREMARKET.ordinal()]);
        putIfFinite(levels, LevelName.PREMARKET_LOW, d.sessionLow[Session.PREMARKET.ordinal()]);
        levels.put(LevelName.PREVIOUS_DAY_HIGH, pdh);
        levels.put(LevelName.PREVIOUS_DAY_LOW, pdl);
        levels.put(LevelName.PREVIOUS_DAY_CLOSE, pdc);
        putIfFinite(levels, LevelName.WEEK_HIGH, Math.max(weekSoFar[0], beforeHigh));
        putIfFinite(levels, LevelName.WEEK_LOW, Math.min(weekSoFar[1], beforeLow));
        putIfFinite(levels, LevelName.MONTH_HIGH, Math.max(monthSoFar[0], beforeHigh));
        putIfFinite(levels, LevelName.MONTH_LOW, Math.min(monthSoFar[1], beforeLow));
        if (previousWeek != null) {
            putIfFinite(levels, LevelName.PREVIOUS_WEEK_HIGH, previousWeek[0]);
            putIfFinite(levels, LevelName.PREVIOUS_WEEK_LOW, previousWeek[1]);
        }
        if (previousMonth != null) {
            putIfFinite(levels, LevelName.PREVIOUS_MONTH_HIGH, previousMonth[0]);
            putIfFinite(levels, LevelName.PREVIOUS_MONTH_LOW, previousMonth[1]);
        }

        double gapPct = (ref - pdc) / (pdc - previous.lastNewYorkAdjustment) * 100;
        GapType gapType = Math.abs(gapPct) < Thresholds.FLAT_GAP_PCT ? GapType.FLAT : gapPct > 0 ? GapType.UP : GapType.DOWN;
        double beforeRange = beforeHigh - beforeLow;
        Double percentile = beforeRanges.size() >= Thresholds.RANGE_LOOKBACK_DAYS
                ? percentile(beforeRanges.subList(beforeRanges.size() - Thresholds.RANGE_LOOKBACK_DAYS, beforeRanges.size()), beforeRange)
                : null;
        RangeGroup rangeGroup = percentile == null ? null
                : percentile < 100.0 / 3 ? RangeGroup.LOW : percentile < 200.0 / 3 ? RangeGroup.MIDDLE : RangeGroup.HIGH;
        OpenPosition position = ref > pdh ? OpenPosition.ABOVE_PREVIOUS_HIGH
                : ref < pdl ? OpenPosition.BELOW_PREVIOUS_LOW
                : ref >= (pdh + pdl) / 2 ? OpenPosition.UPPER_HALF : OpenPosition.LOWER_HALF;
        StrengthGroup strengthGroup = strength == null ? null
                : strength > Thresholds.EVEN_STRENGTH_PCT ? StrengthGroup.NQ_STRONGER
                : strength < -Thresholds.EVEN_STRENGTH_PCT ? StrengthGroup.ES_STRONGER : StrengthGroup.EVEN;
        Conditions conditions = new Conditions(gapPct, gapType, beforeRange, percentile, rangeGroup, position,
                strength, strengthGroup, news.apply(d.date));

        Double adr = newYorkRanges.size() >= Thresholds.ADR_DAYS
                ? newYorkRanges.subList(newYorkRanges.size() - Thresholds.ADR_DAYS, newYorkRanges.size())
                        .stream().mapToDouble(Double::doubleValue).average().orElseThrow()
                : null;
        Outcome outcome = d.fullNewYork() && adr != null ? outcome(d, ref, levels, Thresholds.REACTION_ADR * adr) : null;

        return new DayRecord(instrument, d.date, exclusion, d.lastBeforeAdjustment, ref,
                Session.beforeNewYorkTime(d.lastBefore), adr, levels, conditions, outcome, d.candles());
    }

    private static Outcome outcome(DayBars d, double ref, Map<LevelName, Double> levels, double reactionDistance) {
        double[] o = d.nyOpen.clone();
        double[] h = d.nyHigh.clone();
        double[] l = d.nyLow.clone();
        double[] c = d.nyClose.clone();
        for (int i = 1; i < Session.NEW_YORK_MINUTES; i++) {   // a minute without trades repeats the last close
            if (Double.isNaN(c[i])) {
                o[i] = h[i] = l[i] = c[i] = c[i - 1];
            }
        }
        int highMinute = 0;
        int lowMinute = 0;
        for (int i = 1; i < Session.NEW_YORK_MINUTES; i++) {
            if (h[i] > h[highMinute]) {
                highMinute = i;
            }
            if (l[i] < l[lowMinute]) {
                lowMinute = i;
            }
        }
        Map<LevelName, LevelOutcome> reactions = new EnumMap<>(LevelName.class);
        levels.forEach((name, level) -> reactions.put(name, levelOutcome(level, ref, h, l, reactionDistance)));
        float[] path = new float[Session.NEW_YORK_MINUTES];
        for (int i = 0; i < path.length; i++) {
            path[i] = (float) (c[i] - o[0]);
        }
        return new Outcome(o[0], h[highMinute], l[lowMinute], c[Session.NEW_YORK_MINUTES - 1], highMinute, lowMinute,
                reactions, path);
    }

    /**
     * First regular-session touch of a level on its side of the reference price, then a race: price going
     * {@code distance} beyond the level is CONTINUED, coming back {@code distance} from it is REVERTED, both in the
     * same minute or neither by the close is UNDECIDED. The touch minute only counts towards CONTINUED, because
     * inside it the order of high and low is unknown.
     */
    static LevelOutcome levelOutcome(double level, double ref, double[] high, double[] low, double distance) {
        if (level == ref) {
            return new LevelOutcome(Side.AT, 0, Reaction.UNDECIDED);
        }
        boolean above = level > ref;
        Side side = above ? Side.ABOVE : Side.BELOW;
        int touch = -1;
        for (int i = 0; i < high.length; i++) {
            if (above ? high[i] >= level : low[i] <= level) {
                touch = i;
                break;
            }
        }
        if (touch < 0) {
            return new LevelOutcome(side, -1, null);
        }
        for (int j = touch; j < high.length; j++) {
            boolean beyond = (above ? high[j] - level : level - low[j]) >= distance;
            boolean back = j > touch && (above ? level - low[j] : high[j] - level) >= distance;
            if (beyond && back) {
                return new LevelOutcome(side, touch, Reaction.UNDECIDED);
            }
            if (beyond) {
                return new LevelOutcome(side, touch, Reaction.CONTINUED);
            }
            if (back) {
                return new LevelOutcome(side, touch, Reaction.REVERTED);
            }
        }
        return new LevelOutcome(side, touch, Reaction.UNDECIDED);
    }

    /**
     * NQ % change minus ES % change before New York, over the window both markets have data for (latest first
     * bar to earliest last bar), each priced at its last close at or before the window edges.
     */
    static Map<LocalDate, Double> relativeStrength(TreeMap<LocalDate, DayBars> nq, TreeMap<LocalDate, DayBars> es) {
        Map<LocalDate, Double> out = new HashMap<>();
        if (nq == null || es == null) {
            return out;
        }
        nq.forEach((date, n) -> {
            DayBars e = es.get(date);
            if (e == null || n.beforeCount == 0 || e.beforeCount == 0) {
                return;
            }
            int from = Math.max(n.firstBefore, e.firstBefore);
            int to = Math.min(n.lastBefore, e.lastBefore);
            if (to > from) {
                out.put(date, n.changePct(from, to) - e.changePct(from, to));
            }
        });
        return out;
    }

    static double percentile(List<Double> window, double value) {
        double below = 0;
        for (double v : window) {
            below += v < value ? 1 : v == value ? 0.5 : 0;
        }
        return below / window.size() * 100;
    }

    static LocalDate weekStart(LocalDate tradingDate) {
        return tradingDate.with(DayOfWeek.MONDAY);
    }

    private static double[] emptyRange() {
        return new double[]{Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY};
    }

    private static void extend(double[] range, double high, double low) {
        range[0] = Math.max(range[0], high);
        range[1] = Math.min(range[1], low);
    }

    private static void putIfFinite(Map<LevelName, Double> levels, LevelName name, double value) {
        if (Double.isFinite(value)) {
            levels.put(name, value);
        }
    }

    /** Bars of one trading date, accumulated in time order. */
    static final class DayBars {
        final LocalDate date;
        double anyHigh = Double.NEGATIVE_INFINITY;
        double anyLow = Double.POSITIVE_INFINITY;
        final double[] sessionHigh = new double[Session.values().length];
        final double[] sessionLow = new double[Session.values().length];

        int beforeCount;
        int firstBefore = -1;
        int lastBefore = -1;
        double lastBeforeClose;
        double lastBeforeAdjustment;
        int[] beforeMinutes = new int[256];
        double[] beforeCloses = new double[256];
        /** open, high, low, close of each 15-minute candle before New York; NaN until a bar arrives */
        final float[] candles = new float[BLOCKS * 4];

        int newYorkCount;
        int firstNewYork = -1;
        int lastNewYork = -1;
        double lastNewYorkAdjustment;
        final double[] nyOpen = nanArray(Session.NEW_YORK_MINUTES);
        final double[] nyHigh = nanArray(Session.NEW_YORK_MINUTES);
        final double[] nyLow = nanArray(Session.NEW_YORK_MINUTES);
        final double[] nyClose = nanArray(Session.NEW_YORK_MINUTES);

        DayBars(LocalDate date) {
            this.date = date;
            Arrays.fill(sessionHigh, Double.NEGATIVE_INFINITY);
            Arrays.fill(sessionLow, Double.POSITIVE_INFINITY);
            Arrays.fill(candles, Float.NaN);
        }

        void anyBar(double high, double low) {
            anyHigh = Math.max(anyHigh, high);
            anyLow = Math.min(anyLow, low);
        }

        void beforeNewYork(int minute, Session session, double open, double high, double low, double close, double adjustment) {
            sessionHigh[session.ordinal()] = Math.max(sessionHigh[session.ordinal()], high);
            sessionLow[session.ordinal()] = Math.min(sessionLow[session.ordinal()], low);
            if (beforeCount == beforeMinutes.length) {
                beforeMinutes = Arrays.copyOf(beforeMinutes, beforeCount * 2);
                beforeCloses = Arrays.copyOf(beforeCloses, beforeCount * 2);
            }
            beforeMinutes[beforeCount] = minute;
            beforeCloses[beforeCount] = close;
            beforeCount++;
            if (firstBefore < 0) {
                firstBefore = minute;
            }
            lastBefore = minute;
            lastBeforeClose = close;
            lastBeforeAdjustment = adjustment;
            int c = minute / BLOCK_MINUTES * 4;
            if (Float.isNaN(candles[c])) {
                candles[c] = (float) open;
                candles[c + 1] = (float) high;
                candles[c + 2] = (float) low;
            } else {
                candles[c + 1] = Math.max(candles[c + 1], (float) high);
                candles[c + 2] = Math.min(candles[c + 2], (float) low);
            }
            candles[c + 3] = (float) close;
        }

        void newYork(int minute, double open, double high, double low, double close, double adjustment) {
            nyOpen[minute] = open;
            nyHigh[minute] = high;
            nyLow[minute] = low;
            nyClose[minute] = close;
            newYorkCount++;
            if (firstNewYork < 0) {
                firstNewYork = minute;
            }
            lastNewYork = minute;
            lastNewYorkAdjustment = adjustment;
        }

        boolean beforeNewYorkComplete() {
            return beforeCount > 0 && firstBefore <= LATEST_FIRST_BEFORE_NY && lastBefore >= EARLIEST_LAST_BEFORE_NY;
        }

        boolean fullNewYork() {
            return newYorkCount >= Thresholds.MIN_NEW_YORK_BARS && firstNewYork == 0
                    && lastNewYork == Session.NEW_YORK_MINUTES - 1;
        }

        double beforeHigh() {
            return Math.max(sessionHigh[Session.ASIA.ordinal()],
                    Math.max(sessionHigh[Session.LONDON.ordinal()], sessionHigh[Session.PREMARKET.ordinal()]));
        }

        double beforeLow() {
            return Math.min(sessionLow[Session.ASIA.ordinal()],
                    Math.min(sessionLow[Session.LONDON.ordinal()], sessionLow[Session.PREMARKET.ordinal()]));
        }

        double newYorkHigh() {
            double h = Double.NEGATIVE_INFINITY;
            for (double v : nyHigh) {
                if (!Double.isNaN(v)) {
                    h = Math.max(h, v);
                }
            }
            return h;
        }

        double newYorkLow() {
            double l = Double.POSITIVE_INFINITY;
            for (double v : nyLow) {
                if (!Double.isNaN(v)) {
                    l = Math.min(l, v);
                }
            }
            return l;
        }

        double newYorkClose() {
            return nyClose[lastNewYork];
        }

        /** Close of the last bar at or before a before-New-York minute. */
        double closeAt(int minute) {
            int i = Arrays.binarySearch(beforeMinutes, 0, beforeCount, minute);
            return beforeCloses[i >= 0 ? i : -i - 2];
        }

        double changePct(int from, int to) {
            double end = closeAt(to);
            return (end - closeAt(from)) / (end - lastBeforeAdjustment) * 100;
        }

        /**
         * The 15-minute candles; a candle without trades is flat at the previous close, and candles before the first
         * bar are flat at its open.
         */
        float[] candles() {
            float[] out = candles.clone();
            float last = Float.NaN;
            for (int c = 0; c < out.length; c += 4) {
                if (!Float.isNaN(out[c])) {
                    last = out[c];
                    break;
                }
            }
            for (int c = 0; c < out.length; c += 4) {
                if (Float.isNaN(out[c])) {
                    out[c] = out[c + 1] = out[c + 2] = out[c + 3] = last;
                }
                last = out[c + 3];
            }
            return out;
        }

        private static double[] nanArray(int n) {
            double[] a = new double[n];
            Arrays.fill(a, Double.NaN);
            return a;
        }
    }
}

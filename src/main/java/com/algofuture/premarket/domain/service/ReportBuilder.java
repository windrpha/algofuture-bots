package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.DayRecord.LevelOutcome;
import com.algofuture.premarket.domain.model.DayRecord.Reaction;
import com.algofuture.premarket.domain.model.DayRecord.Side;
import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.LevelName;
import com.algofuture.premarket.domain.model.Report.Candle;
import com.algofuture.premarket.domain.model.Report.ConditionsView;
import com.algofuture.premarket.domain.model.Report.ExtremesStat;
import com.algofuture.premarket.domain.model.Report.GapStat;
import com.algofuture.premarket.domain.model.Report.LevelStat;
import com.algofuture.premarket.domain.model.Report.PathStat;
import com.algofuture.premarket.domain.model.Report.Probability;
import com.algofuture.premarket.domain.model.Report.Scenario;
import com.algofuture.premarket.domain.model.Report.SimilarDaysView;
import com.algofuture.premarket.domain.model.Report.SkippedCondition;
import com.algofuture.premarket.domain.model.Report;
import com.algofuture.premarket.domain.model.Session;
import com.algofuture.premarket.domain.model.Thresholds;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.ToDoubleFunction;

/**
 * Aggregates the similar days into a {@link Report}. Distances are measured on each past day in units of its own
 * ADR and scaled to today's ADR, anchored at today's reference price (the last price before 09:30), because the
 * 09:30 open is not known yet when the report is made.
 */
public final class ReportBuilder {
    static final int WINDOW_MINUTES = 30;
    static final int CANDLE_MINUTES = 15;

    private final DayRecord today;
    private final SimilarDays.Selection selection;
    private final double ref;
    private final double adr;
    /** Touch probabilities of the zones; null when there is too little history to fit it (the similar days decide). */
    private final SessionSize.Model size;
    private final double forecast;
    private final double[] recentRanges;

    /** @param recentRanges New York ranges of the last sessions before the day, to rank the expected range */
    public ReportBuilder(DayRecord today, SimilarDays.Selection selection, SessionSize.Model size, double[] recentRanges) {
        this.today = today;
        this.selection = selection;
        this.ref = today.contractPrice(today.refPrice());
        this.adr = today.adr();
        this.size = size;
        this.forecast = size == null ? Double.NaN : size.forecast(today);
        this.recentRanges = recentRanges;
    }

    /**
     * @param contextCandles the 3-hour candles of the chart, in contract prices
     * @param trackRecord    how reliable the zone % has been, null without enough history
     */
    public Report build(String newsSource, List<String> notes, List<Candle> contextCandles, Report.TrackRecord trackRecord) {
        List<DayRecord> days = selection.days();
        List<Scenario> scenarios = scenarios(days);
        Scenario likely = scenarios.stream()
                .filter(s -> s.probability().value() != null)
                .max(Comparator.comparingDouble(s -> s.probability().value()))
                .orElse(scenarios.getFirst());
        List<String> allNotes = new ArrayList<>(notes);
        List<String> tied = scenarios.stream()
                .filter(s -> s != likely && s.probability().value() != null && s.probability().value().equals(likely.probability().value()))
                .map(Scenario::name)
                .toList();
        if (!tied.isEmpty()) {
            allNotes.add(0, String.format(Locale.ROOT, "Tie: %s and %s have the same probability (%.0f%%); the chart shows %s.",
                    likely.name(), String.join(" and ", tied), likely.probability().value() * 100, likely.name()));
        }
        return new Report(today.instrument().name(), today.date(), ref, today.refTime(), round(adr), allNotes, conditions(newsSource), dayType(), similarDays(), levels(days), gap(days), extremes(days),
                probability(days.stream().filter(d -> d.outcome().close() > d.outcome().open()).count(), days.size()),
                path(days), scenarios, likely.key(), candles(), contextCandles, sessionRange(), trackRecord, null);
    }

    private ConditionsView conditions(String newsSource) {
        DayRecord.Conditions c = today.conditions();
        return new ConditionsView(round(c.gapPct()), c.gapType().label(),
                today.contractPrice(today.levels().get(LevelName.PREVIOUS_DAY_CLOSE)), c.beforeNyRange(),
                c.rangePercentile() == null ? null : round(c.rangePercentile()),
                c.rangeGroup() == null ? null : c.rangeGroup().label(), c.openPosition().label(),
                c.relativeStrength() == null ? null : round(c.relativeStrength()),
                c.strengthGroup() == null ? null : c.strengthGroup().label(), c.news().label(), newsSource);
    }

    private String dayType() {
        DayRecord.Conditions c = today.conditions();
        List<String> parts = new ArrayList<>();
        parts.add(String.format(Locale.ROOT, "Gap %s (%+.2f%%)", c.gapType().label(), c.gapPct()));
        parts.add("opens " + c.openPosition().label());
        if (c.rangeGroup() != null) {
            parts.add(String.format(Locale.ROOT, "pre-New York range %s (percentile %.0f)", c.rangeGroup().label(), c.rangePercentile()));
        }
        if (c.strengthGroup() != null) {
            parts.add(c.strengthGroup().label());
        }
        parts.add("news: " + (c.news().inCalendar() ? c.news().label() : c.news().label().toLowerCase(Locale.ROOT)));
        return String.join(" · ", parts);
    }

    private SimilarDaysView similarDays() {
        List<DayRecord> days = selection.days();
        return new SimilarDaysView(days.size(), days.size() < Thresholds.MIN_SAMPLE, selection.poolSize(),
                days.isEmpty() ? null : days.getFirst().date(), days.isEmpty() ? null : days.getLast().date(),
                selection.used().stream().map(SimilarDays.Condition::label).toList(),
                selection.skipped().stream().map(s -> new SkippedCondition(s.condition().label(), s.reason())).toList());
    }

    private List<LevelStat> levels(List<DayRecord> days) {
        List<LevelStat> out = new ArrayList<>();
        today.levels().forEach((name, adjusted) -> {
            double price = today.contractPrice(adjusted);
            double distance = adjusted - today.refPrice();
            Side side = distance > 0 ? Side.ABOVE : distance < 0 ? Side.BELOW : Side.AT;
            List<LevelOutcome> same = side == Side.AT ? List.of() : days.stream()
                    .map(d -> d.outcome().levels().get(name))
                    .filter(o -> o != null && o.side() == side)
                    .toList();
            List<LevelOutcome> touched = same.stream().filter(LevelOutcome::touched).toList();
            double[] minutes = touched.stream().mapToDouble(LevelOutcome::touchMinute).sorted().toArray();
            long continued = touched.stream().filter(o -> o.reaction() == Reaction.CONTINUED).count();
            long reverted = touched.stream().filter(o -> o.reaction() == Reaction.REVERTED).count();
            long undecided = touched.size() - continued - reverted;
            out.add(new LevelStat(name.name(), name.label(), price, distance, round(distance / ref * 100),
                    side == Side.ABOVE ? "above" : side == Side.BELOW ? "below" : "at price",
                    side == Side.AT || size == null ? probability(touched.size(), same.size())
                            : modelled(side == Side.ABOVE, Math.abs(distance)),
                    time(minutes, 0.5), time(minutes, 0.25), time(minutes, 0.75),
                    probability(continued, touched.size()),
                    share(reverted, touched.size()), share(undecided, touched.size())));
        });
        out.sort(Comparator.comparingDouble(LevelStat::price).reversed());
        return out;
    }

    private GapStat gap(List<DayRecord> days) {
        double pdc = today.levels().get(LevelName.PREVIOUS_DAY_CLOSE);
        Side side = pdc > today.refPrice() ? Side.ABOVE : pdc < today.refPrice() ? Side.BELOW : Side.AT;
        List<LevelOutcome> same = side == Side.AT ? List.of() : days.stream()
                .map(d -> d.outcome().levels().get(LevelName.PREVIOUS_DAY_CLOSE))
                .filter(o -> o != null && o.side() == side)
                .toList();
        double[] minutes = same.stream().filter(LevelOutcome::touched).mapToDouble(LevelOutcome::touchMinute).sorted().toArray();
        return new GapStat(today.conditions().gapType().label(), round(today.conditions().gapPct()),
                today.contractPrice(pdc), side == Side.AT || size == null ? probability(minutes.length, same.size())
                : modelled(side == Side.ABOVE, Math.abs(pdc - today.refPrice())), time(minutes, 0.5));
    }

    /** The touch probability of a zone from the session-size model, over all its earlier days. */
    private Probability modelled(boolean above, double distance) {
        return new Probability(size.days(), round(size.touch(above, distance, forecast)), false);
    }

    /** Forecast New York range and the range that held the whole session on 80% of the earlier days. */
    private Report.SessionRange sessionRange() {
        if (size == null) {
            return null;
        }
        return new Report.SessionRange(round(forecast), tick(ref + size.range(true, forecast)),
                tick(ref - size.range(false, forecast)), size.days(),
                recentRanges.length == 0 ? Double.NaN : round(java.util.Arrays.stream(recentRanges).filter(v -> v < forecast).count()
                        / (double) recentRanges.length));
    }

    private ExtremesStat extremes(List<DayRecord> days) {
        int windows = Session.NEW_YORK_MINUTES / WINDOW_MINUTES;
        double[] high = new double[windows];
        double[] low = new double[windows];
        for (DayRecord d : days) {
            high[d.outcome().highMinute() / WINDOW_MINUTES]++;
            low[d.outcome().lowMinute() / WINDOW_MINUTES]++;
        }
        List<String> labels = new ArrayList<>();
        List<Double> highShare = new ArrayList<>();
        List<Double> lowShare = new ArrayList<>();
        int topHigh = 0;
        int topLow = 0;
        for (int w = 0; w < windows; w++) {
            labels.add(window(w));
            highShare.add(share(high[w], days.size()));
            lowShare.add(share(low[w], days.size()));
            topHigh = high[w] > high[topHigh] ? w : topHigh;
            topLow = low[w] > low[topLow] ? w : topLow;
        }
        return new ExtremesStat(days.size(), days.size() < Thresholds.MIN_SAMPLE, labels, highShare, lowShare,
                days.isEmpty() ? null : window(topHigh), days.isEmpty() ? null : window(topLow));
    }

    private PathStat path(List<DayRecord> days) {
        List<String> times = new ArrayList<>();
        List<Double> median = new ArrayList<>();
        List<Double> p25 = new ArrayList<>();
        List<Double> p75 = new ArrayList<>();
        double[] values = new double[days.size()];
        for (int m = 0; m < Session.NEW_YORK_MINUTES && !days.isEmpty(); m++) {
            for (int i = 0; i < days.size(); i++) {
                DayRecord d = days.get(i);
                values[i] = d.outcome().path()[m] / d.adr() * adr;
            }
            double[] sorted = values.clone();
            java.util.Arrays.sort(sorted);
            times.add(Session.newYorkTime(m));
            median.add(round(ref + quantile(sorted, 0.5)));
            p25.add(round(ref + quantile(sorted, 0.25)));
            p75.add(round(ref + quantile(sorted, 0.75)));
        }
        return new PathStat(days.size(), times, median, p25, p75);
    }

    /**
     * Each similar day is an up day (close - open above {@link Thresholds#TREND_DAY_ADR} ADR), a down day (below
     * minus that) or a range day. Target: the median move in the scenario's direction on those days; invalidation:
     * the move against it that 75% of those days did not exceed.
     */
    private List<Scenario> scenarios(List<DayRecord> days) {
        double k = Thresholds.TREND_DAY_ADR;
        List<DayRecord> up = days.stream().filter(d -> move(d) > k).toList();
        List<DayRecord> down = days.stream().filter(d -> move(d) < -k).toList();
        List<DayRecord> range = days.stream().filter(d -> Math.abs(move(d)) <= k).toList();
        ToDoubleFunction<DayRecord> rise = d -> (d.outcome().high() - d.outcome().open()) / d.adr();
        ToDoubleFunction<DayRecord> fall = d -> (d.outcome().open() - d.outcome().low()) / d.adr();
        int n = days.size();
        String pct = String.format(Locale.ROOT, "%.2f", k);
        return List.of(
                new Scenario("UP", "Up", probability(up.size(), n),
                        up.isEmpty() ? List.of() : List.of(tick(ref + quantile(up, rise, 0.5) * adr)),
                        up.isEmpty() ? List.of() : List.of(tick(ref - quantile(up, fall, 0.75) * adr)),
                        "Closes more than " + pct + " ADR above the open." + near(up, rise, 1)),
                new Scenario("RANGE", "Range", probability(range.size(), n),
                        range.isEmpty() ? List.of() : List.of(tick(ref - quantile(range, fall, 0.5) * adr), tick(ref + quantile(range, rise, 0.5) * adr)),
                        range.isEmpty() ? List.of() : List.of(tick(ref - quantile(range, fall, 0.75) * adr), tick(ref + quantile(range, rise, 0.75) * adr)),
                        "Closes within " + pct + " ADR of the open; targets are the typical range extremes."),
                new Scenario("DOWN", "Down", probability(down.size(), n),
                        down.isEmpty() ? List.of() : List.of(tick(ref - quantile(down, fall, 0.5) * adr)),
                        down.isEmpty() ? List.of() : List.of(tick(ref + quantile(down, rise, 0.75) * adr)),
                        "Closes more than " + pct + " ADR below the open." + near(down, fall, -1)));
    }

    /** Names the level nearest to a scenario's target when it lies within the reaction distance of it. */
    private String near(List<DayRecord> days, ToDoubleFunction<DayRecord> excursion, int direction) {
        if (days.isEmpty()) {
            return "";
        }
        double target = today.refPrice() + direction * quantile(days, excursion, 0.5) * adr;
        return today.levels().entrySet().stream()
                .filter(e -> Math.abs(e.getValue() - target) <= Thresholds.REACTION_ADR * adr)
                .min(Comparator.comparingDouble(e -> Math.abs(e.getValue() - target)))
                .map(e -> " The target is near: " + e.getKey().label() + ".")
                .orElse("");
    }

    /** The 15-minute candles from 18:00 up to the one holding the last bar before 09:30, in contract prices. */
    private List<Candle> candles() {
        float[] c = today.beforeNyCandles();
        int last = Session.beforeNewYorkMinute(java.time.LocalTime.parse(today.refTime())) / CANDLE_MINUTES;
        List<Candle> out = new ArrayList<>();
        for (int i = 0; i <= last && i * 4 < c.length; i++) {
            out.add(new Candle(Session.beforeNewYorkTime(i * CANDLE_MINUTES), today.contractPrice(c[i * 4]),
                    today.contractPrice(c[i * 4 + 1]), today.contractPrice(c[i * 4 + 2]), today.contractPrice(c[i * 4 + 3])));
        }
        return out;
    }

    private static double move(DayRecord d) {
        return (d.outcome().close() - d.outcome().open()) / d.adr();
    }

    static Probability probability(long hits, long n) {
        return new Probability((int) n, share(hits, n), n < Thresholds.MIN_SAMPLE);
    }

    static Double share(double hits, long n) {
        return n == 0 ? null : round(hits / n);
    }

    /** Linear interpolation between the closest ranks of sorted values. */
    static double quantile(double[] sorted, double q) {
        if (sorted.length == 0) {
            return Double.NaN;
        }
        double pos = q * (sorted.length - 1);
        int lo = (int) Math.floor(pos);
        int hi = (int) Math.ceil(pos);
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo);
    }

    private static double quantile(List<DayRecord> days, ToDoubleFunction<DayRecord> f, double q) {
        return quantile(days.stream().mapToDouble(f).sorted().toArray(), q);
    }

    private static String time(double[] sortedMinutes, double q) {
        return sortedMinutes.length == 0 ? null : Session.newYorkTime((int) Math.round(quantile(sortedMinutes, q)));
    }

    private static String window(int w) {
        return Session.newYorkTime(w * WINDOW_MINUTES) + "-" + Session.newYorkTime((w + 1) * WINDOW_MINUTES);
    }

    static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static double tick(double price) {
        return Math.round(price * 4) / 4.0;
    }
}

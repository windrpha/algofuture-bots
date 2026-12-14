package com.algofuture.premarket.domain.model;

import java.time.LocalDate;
import java.util.List;

/**
 * The premarket figures of one instrument; {@link PremarketReport} puts NQ and ES together. Prices are contract
 * prices of the requested day.
 */
public record Report(
        String instrument,
        LocalDate date,
        double referencePrice,
        String referenceTime,
        double adr,
        List<String> notes,
        ConditionsView conditions,
        String dayType,
        SimilarDaysView similarDays,
        List<LevelStat> levels,
        GapStat gap,
        ExtremesStat extremes,
        Probability closeAboveOpen,
        PathStat path,
        List<Scenario> scenarios,
        String mostLikelyScenario,
        List<Candle> candles,
        List<Candle> contextCandles,
        SessionRange sessionRange,
        TrackRecord trackRecord,
        Intraday intraday) {

    /** The same report updated to a minute of the New York session ({@code intraday} set). */
    public Report withIntraday(Intraday value) {
        return new Report(instrument, date, referencePrice, referenceTime, adr, notes, conditions, dayType, similarDays,
                levels, gap, extremes, closeAboveOpen, path, scenarios, mostLikelyScenario, candles, contextCandles,
                sessionRange, trackRecord, value);
    }

    /**
     * The zones updated during the session ({@code asOf}, New York time HH:mm): the last price, the session's high and
     * low so far, and per candidate zone either when it was reached or its updated chance of being reached by 16:00.
     */
    public record Intraday(String asOf, double lastPrice, double high, double low, List<IntradayLevel> levels) {
    }

    /** {@code key}: the {@link LevelName}; {@code probability} null once reached; {@code reachedAt} HH:mm or null. */
    public record IntradayLevel(String key, Double probability, String reachedAt) {
    }

    /**
     * The session-size forecast: expected New York range (points), and the range from the 09:29 price that held the
     * whole New York session (high and low) on 80% of the {@code days} earlier days, scaled to today's forecast. {@code percentile}: share of the
     * last 250 sessions whose New York range was smaller than the expected one (0-1). Null without enough history.
     */
    public record SessionRange(double expected, double rangeHigh, double rangeLow, int days, double percentile) {
    }

    /**
     * The zone % replayed on the days {@code from}-{@code to}: per band of predicted chance, how many zones were shown,
     * their average predicted chance and the share New York actually reached. Null without enough history.
     */
    public record TrackRecord(LocalDate from, LocalDate to, int days, List<TrackBand> bands) {
    }

    /** {@code predicted} and {@code touched} are null when no zone fell in the band. */
    public record TrackBand(double low, double high, int n, Double predicted, Double touched) {
    }

    /** A share of {@code n} cases; {@code value} is null when n is 0. */
    public record Probability(int n, Double value, boolean smallSample) {
    }

    public record ConditionsView(
            double gapPct,
            String gapType,
            double previousClose,
            double beforeNyRange,
            Double rangePercentile,
            String rangeGroup,
            String openPosition,
            Double relativeStrength,
            String strengthGroup,
            String news,
            String newsSource) {
    }

    public record SimilarDaysView(
            int days,
            boolean smallSample,
            int candidates,
            LocalDate from,
            LocalDate to,
            List<String> conditionsUsed,
            List<SkippedCondition> conditionsSkipped) {
    }

    public record SkippedCondition(String condition, String reason) {
    }

    /**
     * Touch statistics of one level over the similar days that had it on the same side of their reference price.
     * Reaction shares are of the days that touched it.
     */
    public record LevelStat(
            String key,
            String label,
            double price,
            double distancePoints,
            double distancePct,
            String side,
            Probability touch,
            String typicalTime,
            String earlyTime,
            String lateTime,
            Probability continued,
            Double reverted,
            Double undecided) {
    }

    public record GapStat(String type, double gapPct, double previousClose, Probability fill, String typicalTime) {
    }

    public record ExtremesStat(
            int n,
            boolean smallSample,
            List<String> windows,
            List<Double> highShare,
            List<Double> lowShare,
            String likelyHighWindow,
            String likelyLowWindow) {
    }

    /** Median and 25th/75th percentile price of each regular-session minute, scaled to today's ADR. */
    public record PathStat(int n, List<String> times, List<Double> median, List<Double> p25, List<Double> p75) {
    }

    public record Scenario(
            String key,
            String name,
            Probability probability,
            List<Double> targets,
            List<Double> invalidations,
            String description) {
    }

    /**
     * A candle in contract prices of the requested day. {@code candles}: 15 minutes from 18:00 to 09:30, {@code time}
     * is the start. {@code contextCandles}: 3 hours each, aligned on the 18:00 session start, over the last sessions
     * and the requested day up to the last bar before 09:30; {@code time} is "yyyy-MM-dd HH:mm".
     */
    public record Candle(String time, double open, double high, double low, double close) {
    }
}

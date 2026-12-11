package com.algofuture.premarket.domain.model;

import java.time.LocalDate;
import java.util.Map;

/**
 * One trading day, computed once from the history. Everything in {@link Conditions} and {@code levels} uses only
 * data before 09:30; {@link Outcome} is what the regular session did afterwards (null when that session is
 * incomplete). Prices are roll-adjusted: the contract price of the day is {@code adjusted - adjustment}.
 *
 * @param exclusion    why the day stays out of the statistics, null when it counts
 * @param adjustment   back-adjustment of the last bar before 09:30
 * @param refPrice     close of the last bar before 09:30 (the premarket reference price)
 * @param refTime      start time of that bar, normally 09:29
 * @param adr          average regular-session range of the previous 20 days that count, null without history
 * @param beforeNyCandles 15-minute candles from 18:00 to 09:30: 62 x (open, high, low, close); a candle without
 *                        trades is flat at the previous close
 */
public record DayRecord(
        Instrument instrument,
        LocalDate date,
        Exclusion exclusion,
        double adjustment,
        double refPrice,
        String refTime,
        Double adr,
        Map<LevelName, Double> levels,
        Conditions conditions,
        Outcome outcome,
        float[] beforeNyCandles) {

    public boolean counts() {
        return exclusion == null && outcome != null && adr != null;
    }

    public double contractPrice(double adjusted) {
        return adjusted - adjustment;
    }

    public enum Exclusion {
        NO_DATA_BEFORE_NEW_YORK("no data before New York"),
        MISSING_PREVIOUS_SESSION("the previous session is missing from the data"),
        NOT_ENOUGH_HISTORY("less than 60 days of prior history"),
        SHORT_OR_INCOMPLETE_SESSION("short or incomplete New York session");

        private final String label;

        Exclusion(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum GapType {
        UP("up"), DOWN("down"), FLAT("flat");

        private final String label;

        GapType(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum RangeGroup {
        LOW("low"), MIDDLE("middle"), HIGH("high");

        private final String label;

        RangeGroup(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum OpenPosition {
        ABOVE_PREVIOUS_HIGH("above yesterday's high"),
        UPPER_HALF("in the upper half of yesterday's range"),
        LOWER_HALF("in the lower half of yesterday's range"),
        BELOW_PREVIOUS_LOW("below yesterday's low");

        private final String label;

        OpenPosition(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum StrengthGroup {
        NQ_STRONGER("NQ stronger than ES"), EVEN("NQ and ES even"), ES_STRONGER("ES stronger than NQ");

        private final String label;

        StrengthGroup(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** Side of a level against the reference price. */
    public enum Side { ABOVE, BELOW, AT }

    /** What price did after first touching a level. */
    public enum Reaction { CONTINUED, REVERTED, UNDECIDED }

    /**
     * @param gapPct              (reference price - previous close) / previous close, in %
     * @param beforeNyRange       high - low from 18:00 to 09:30, points
     * @param rangePercentile     that range against the previous 60 days, 0-100; null without history
     * @param relativeStrength    NQ % change minus ES % change before New York; null when a market has no data
     */
    public record Conditions(
            double gapPct,
            GapType gapType,
            double beforeNyRange,
            Double rangePercentile,
            RangeGroup rangeGroup,
            OpenPosition openPosition,
            Double relativeStrength,
            StrengthGroup strengthGroup,
            NewsType news) {
    }

    /**
     * @param highMinute regular-session minute (0 = 09:30) of the day's high; first one when repeated
     * @param path       close minus open of each regular-session minute (390 values)
     */
    public record Outcome(
            double open,
            double high,
            double low,
            double close,
            int highMinute,
            int lowMinute,
            Map<LevelName, LevelOutcome> levels,
            float[] path) {
    }

    /** @param touchMinute first regular-session minute that reached the level, -1 when never */
    public record LevelOutcome(Side side, int touchMinute, Reaction reaction) {
        public boolean touched() {
            return touchMinute >= 0;
        }
    }
}

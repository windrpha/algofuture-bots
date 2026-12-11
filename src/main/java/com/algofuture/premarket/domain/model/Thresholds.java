package com.algofuture.premarket.domain.model;

/**
 * Fixed definitions behind the conditions and statistics. Changing any of them changes the stored statistics, so
 * they are part of the stats file fingerprint.
 */
public final class Thresholds {
    /** |gap| below this % is a flat gap. */
    public static final double FLAT_GAP_PCT = 0.10;
    /** |NQ % - ES %| below this is "even". */
    public static final double EVEN_STRENGTH_PCT = 0.10;
    /** Days behind the before-New-York range percentile. */
    public static final int RANGE_LOOKBACK_DAYS = 60;
    /** Days behind the average regular-session range (ADR). */
    public static final int ADR_DAYS = 20;
    /** After a touch, going this share of the ADR beyond the level is "continues", back from it is "reverts". */
    public static final double REACTION_ADR = 0.10;
    /** Regular-session move (close - open) beyond this share of the ADR is a trend day in the scenarios. */
    public static final double TREND_DAY_ADR = 0.25;
    /** Fewer similar days than this is a small sample; a condition is only added if it keeps at least this many. */
    public static final int MIN_SAMPLE = 30;
    /** At most this many conditions are combined. */
    public static final int MAX_CONDITIONS = 3;
    /** A regular session counts when it runs from 09:30 to 15:59 with at least this many 1-minute bars. */
    public static final int MIN_NEW_YORK_BARS = 380;

    private Thresholds() {
    }

    public static String fingerprint() {
        return FLAT_GAP_PCT + "|" + EVEN_STRENGTH_PCT + "|" + RANGE_LOOKBACK_DAYS + "|" + ADR_DAYS + "|"
                + REACTION_ADR + "|" + TREND_DAY_ADR + "|" + MIN_SAMPLE + "|" + MAX_CONDITIONS + "|" + MIN_NEW_YORK_BARS;
    }
}

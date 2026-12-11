package com.algofuture.strategychat.domain.model;

/**
 * The closed lists every rule field draws from. Each enum stays on one line: {@code chat-evals/run.py} reads them from
 * this file to build the same output schema the server sends to Claude.
 */
public final class RuleValues {

    private RuleValues() {
    }

    public enum Market { NQ, ES, MNQ, MES }
    public enum Zone { CHICAGO, NEW_YORK, MEXICO_CITY }
    public enum Timeframe { M1, M5, M15, M30, H1, H2, H3, H4, D1 }
    public enum Level { PREVIOUS_CANDLE, PREVIOUS_DAY, PREVIOUS_WEEK, OVERNIGHT, TIME_RANGE, N_DAY_HIGH_LOW, NONE }
    public enum Signal { SWEEP_CLOSE_INSIDE, BREAKOUT_CLOSE_OUTSIDE, FVG, CANDLE_PATTERN, MA_CROSS, RSI }
    public enum Sides { ONE, EITHER }
    public enum Direction { AGAINST_MOVE, WITH_MOVE, LONG_ONLY, SHORT_ONLY }
    public enum Pattern { MARUBOZU, ENGULFING, HAMMER, SHOOTING_STAR, DOJI, PIN_BAR }
    public enum MaType { EMA, SMA }
    public enum Entry { SIGNAL_CLOSE, NEXT_OPEN, LIMIT_AT_LEVEL }
    public enum StopType { WICK, RANGE, TICKS, POINTS, ATR, NONE }
    public enum TargetType { FIXED_R, OPPOSITE_EXTREME, OPPOSITE_SIGNAL, TICKS, POINTS }
    public enum MessageKind { STRATEGY, OPINION, UNSUPPORTED, NONSENSE }
}

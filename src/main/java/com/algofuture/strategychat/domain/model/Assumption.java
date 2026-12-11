package com.algofuture.strategychat.domain.model;

import java.time.LocalTime;

/**
 * A default the server filled in, kept as data so each language words it its own way.
 *
 * @param from the time the default refers to (candle start, window start, exit), when it has one
 * @param to   the window end, for {@code WINDOW}
 */
public record Assumption(Kind kind, LocalTime from, LocalTime to) {

    public enum Kind { NEW_YORK, WEEKDAYS, ONE_POSITION, ONE_TRADE, EITHER_SIDE, SIGNAL_CLOSE, ONE_TICK, CANDLE_START, WINDOW, EXIT, SAME_CANDLE, SAME_CANDLE_TOO }

    public static Assumption of(Kind kind) {
        return new Assumption(kind, null, null);
    }
}

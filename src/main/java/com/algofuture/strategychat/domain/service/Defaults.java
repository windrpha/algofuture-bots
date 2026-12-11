package com.algofuture.strategychat.domain.service;

import com.algofuture.strategychat.domain.model.Assumption;
import com.algofuture.strategychat.domain.model.Assumption.Kind;
import com.algofuture.strategychat.domain.model.Field;
import com.algofuture.strategychat.domain.model.RuleValues.Entry;
import com.algofuture.strategychat.domain.model.RuleValues.Level;
import com.algofuture.strategychat.domain.model.RuleValues.Sides;
import com.algofuture.strategychat.domain.model.RuleValues.Signal;
import com.algofuture.strategychat.domain.model.RuleValues.StopType;
import com.algofuture.strategychat.domain.model.RuleValues.Timeframe;
import com.algofuture.strategychat.domain.model.RuleValues.Zone;
import com.algofuture.strategychat.domain.model.Rules;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The defaults the server fills in (never Claude), each shown to the trader as an editable assumption (worded by
 * {@link ChatText} in the session's language). They are
 * applied on top of what the trader said every time the rules are shown, never stored, so a later change (say, a
 * daily chart) drops a default that no longer applies.
 */
public final class Defaults {

    private static final Set<Signal> NO_LEVEL = EnumSet.of(Signal.FVG, Signal.CANDLE_PATTERN, Signal.MA_CROSS, Signal.RSI);
    private static final Set<Timeframe> HOUR_CANDLES = EnumSet.of(Timeframe.H2, Timeframe.H3, Timeframe.H4);

    private Defaults() {
    }

    public record Result(Rules rules, List<Assumption> assumptions) {
    }

    public static Result apply(Rules stated) {
        Rules r = stated;
        List<Assumption> assumptions = new ArrayList<>();
        if (!r.has(Field.ZONE)) {
            r = r.with(Field.ZONE, Zone.NEW_YORK);
            assumptions.add(Assumption.of(Kind.NEW_YORK));
        }
        Zone zone = r.get(Field.ZONE, Zone.class);
        assumptions.add(Assumption.of(Kind.WEEKDAYS));
        assumptions.add(Assumption.of(Kind.ONE_POSITION));
        if (!r.has(Field.MAX_TRADES_PER_DAY)) {
            r = r.with(Field.MAX_TRADES_PER_DAY, 1);
            assumptions.add(Assumption.of(Kind.ONE_TRADE));
        }
        if (!r.has(Field.LEVEL) && r.has(Field.SIGNAL) && NO_LEVEL.contains(r.get(Field.SIGNAL, Signal.class))) {
            r = r.with(Field.LEVEL, List.of(Level.NONE));
        }
        if (!r.has(Field.SIDES) && r.is(Field.SIGNAL, Signal.SWEEP_CLOSE_INSIDE)) {
            r = r.with(Field.SIDES, Sides.EITHER);
            assumptions.add(Assumption.of(Kind.EITHER_SIDE));
        }
        if (r.is(Field.SIGNAL, Signal.SWEEP_CLOSE_INSIDE)) {
            r = sweepCandles(r, assumptions);
        }
        if (!r.has(Field.ENTRY)) {
            r = r.with(Field.ENTRY, Entry.SIGNAL_CLOSE);
            assumptions.add(Assumption.of(Kind.SIGNAL_CLOSE));
        }
        if (!r.has(Field.STOP_EXTRA_TICKS) && (r.is(Field.STOP, StopType.WICK) || r.is(Field.STOP, StopType.RANGE))) {
            r = r.with(Field.STOP_EXTRA_TICKS, 1);
            assumptions.add(Assumption.of(Kind.ONE_TICK));
        }
        if (!r.has(Field.CANDLE_START) && r.has(Field.TIMEFRAME) && HOUR_CANDLES.contains(r.get(Field.TIMEFRAME, Timeframe.class))) {
            LocalTime start = inZone(LocalTime.of(18, 0), zone);
            r = r.with(Field.CANDLE_START, start);
            assumptions.add(new Assumption(Kind.CANDLE_START, start, null));
        }
        if (!r.has(Field.WINDOW_FROM) && r.includes(Field.LEVEL, Level.TIME_RANGE) && r.has(Field.LEVEL_TO)) {
            r = r.with(Field.WINDOW_FROM, r.get(Field.LEVEL_TO));
        }
        if (!r.has(Field.WINDOW_TO) && r.has(Field.WINDOW_FROM)) {
            LocalTime from = r.get(Field.WINDOW_FROM, LocalTime.class), to = from.plusHours(3);
            r = r.with(Field.WINDOW_TO, to);
            assumptions.add(new Assumption(Kind.WINDOW, from, to));
        }
        if (!r.has(Field.EXIT_TIME) && !r.has(Field.EXIT_BARS) && !r.is(Field.TIMEFRAME, Timeframe.D1)) {
            LocalTime exit = inZone(LocalTime.of(16, 0), zone);
            r = r.with(Field.EXIT_TIME, exit);
            assumptions.add(new Assumption(Kind.EXIT, exit, null));
        }
        return new Result(r, List.copyOf(assumptions));
    }

    /**
     * How many candles a sweep may take to close back inside. Said nothing: the sweeping candle itself closes back
     * inside (1 to 1). Gave only the most: it may also close back on the same candle. Gave only the fewest (say "the
     * candle that breaks closes outside"): no default, {@link MissingFields} asks for the most.
     */
    private static Rules sweepCandles(Rules r, List<Assumption> assumptions) {
        boolean min = r.has(Field.SWEEP_MIN_BARS), max = r.has(Field.SWEEP_MAX_BARS);
        if (!min && !max) {
            assumptions.add(Assumption.of(Kind.SAME_CANDLE));
            return r.with(Field.SWEEP_MIN_BARS, 1).with(Field.SWEEP_MAX_BARS, 1);
        }
        if (!min) {
            if (r.get(Field.SWEEP_MAX_BARS, Integer.class) > 1) {
                assumptions.add(Assumption.of(Kind.SAME_CANDLE_TOO));
            }
            return r.with(Field.SWEEP_MIN_BARS, 1);
        }
        return r;
    }

    /**
     * A New York time in the strategy's zone. Chicago is always one hour behind. Mexico City no longer changes clocks,
     * so it matches Chicago in winter and is two hours behind New York in summer: the winter time is used.
     */
    static LocalTime inZone(LocalTime newYork, Zone zone) {
        return zone == Zone.NEW_YORK ? newYork : newYork.minusHours(1);
    }
}

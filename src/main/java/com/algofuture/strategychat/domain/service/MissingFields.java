package com.algofuture.strategychat.domain.service;

import com.algofuture.strategychat.domain.model.Field;
import com.algofuture.strategychat.domain.model.RuleValues.Level;
import com.algofuture.strategychat.domain.model.RuleValues.Signal;
import com.algofuture.strategychat.domain.model.RuleValues.StopType;
import com.algofuture.strategychat.domain.model.RuleValues.TargetType;
import com.algofuture.strategychat.domain.model.Rules;

import java.util.ArrayList;
import java.util.List;

/**
 * The only judge of "complete": what the engine still needs before the rules can be frozen. Claude never decides it.
 * The order is the order the chat asks in.
 */
public final class MissingFields {

    private MissingFields() {
    }

    public static List<Field> of(Rules r) {
        List<Field> missing = new ArrayList<>();
        Signal signal = r.get(Field.SIGNAL, Signal.class);
        addIfMissing(missing, r, Field.LEVEL);
        if (signal == null) {
            missing.add(Field.SIGNAL);
        }
        if (r.includes(Field.LEVEL, Level.TIME_RANGE)) {
            addIfMissing(missing, r, Field.LEVEL_FROM);
            addIfMissing(missing, r, Field.LEVEL_TO);
        }
        if (r.includes(Field.LEVEL, Level.N_DAY_HIGH_LOW)) {
            addIfMissing(missing, r, Field.LEVEL_DAYS);
        }
        if (signal == Signal.SWEEP_CLOSE_INSIDE) {
            addIfMissing(missing, r, Field.SWEEP_MAX_BARS);   // only when the trader gave the minimum and no maximum
        }
        if (signal == Signal.CANDLE_PATTERN) {
            addIfMissing(missing, r, Field.PATTERNS);
        }
        if (signal == Signal.MA_CROSS) {
            addIfMissing(missing, r, Field.FAST_MA);
            addIfMissing(missing, r, Field.SLOW_MA);
            addIfMissing(missing, r, Field.MA_TYPE);
        }
        if (signal == Signal.RSI) {
            addIfMissing(missing, r, Field.RSI_PERIOD);
            if (!r.has(Field.RSI_BUY_BELOW) && !r.has(Field.RSI_SELL_ABOVE)) {
                missing.add(Field.RSI_BUY_BELOW);
            }
        }
        addIfMissing(missing, r, Field.STOP);
        if (r.is(Field.STOP, StopType.TICKS) || r.is(Field.STOP, StopType.POINTS) || r.is(Field.STOP, StopType.ATR)) {
            addIfMissing(missing, r, Field.STOP_VALUE);
        }
        addIfMissing(missing, r, Field.TARGET);
        if (r.is(Field.TARGET, TargetType.FIXED_R)) {
            addIfMissing(missing, r, Field.TARGET_R);
        }
        if (r.is(Field.TARGET, TargetType.TICKS) || r.is(Field.TARGET, TargetType.POINTS)) {
            addIfMissing(missing, r, Field.TARGET_VALUE);
        }
        addIfMissing(missing, r, Field.MARKET);
        addIfMissing(missing, r, Field.TIMEFRAME);
        if (signal == Signal.SWEEP_CLOSE_INSIDE || signal == Signal.BREAKOUT_CLOSE_OUTSIDE) {
            addIfMissing(missing, r, Field.DIRECTION);
        }
        return missing;
    }

    private static void addIfMissing(List<Field> missing, Rules r, Field field) {
        if (!r.has(field)) {
            missing.add(field);
        }
    }
}

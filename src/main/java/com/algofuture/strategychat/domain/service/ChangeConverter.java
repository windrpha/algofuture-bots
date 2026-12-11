package com.algofuture.strategychat.domain.service;

import com.algofuture.strategychat.domain.model.Extraction.Change;
import com.algofuture.strategychat.domain.model.Field;
import com.algofuture.strategychat.domain.model.RuleValues;
import com.algofuture.strategychat.domain.model.RuleValues.Level;
import com.algofuture.strategychat.domain.model.RuleValues.StopType;
import com.algofuture.strategychat.domain.model.RuleValues.TargetType;
import com.algofuture.strategychat.domain.model.RuleValues.Timeframe;
import com.algofuture.strategychat.domain.model.Rules;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Turns the text pairs Claude returns into typed rules, and applies the rules the schema cannot express. Claude's
 * output is never trusted: an unknown field or a value that does not fit is dropped and reported, and the chat asks
 * for it again.
 */
public final class ChangeConverter {

    /** NQ, ES, MNQ and MES all move in ticks of 0.25 points. */
    static final int TICKS_PER_POINT = 4;

    private ChangeConverter() {
    }

    public record Result(Rules rules, List<String> invalid) {
    }

    public static Result convert(List<Change> changes) {
        Rules rules = Rules.empty();
        List<String> invalid = new ArrayList<>();
        for (Change change : changes) {
            Optional<Field> field = Field.byJsonName(change.field());
            Optional<Object> value = field.flatMap(f -> f.parse(change.value())).filter(v -> isValid(field.get(), v));
            if (value.isEmpty()) {
                invalid.add(change.field() + "=" + change.value());
            } else if (field.get().isList()) {
                rules = rules.add(field.get(), value.get());
            } else {
                rules = rules.with(field.get(), value.get());
            }
        }
        return new Result(rules, invalid);
    }

    /**
     * A market the message never names is dropped: Claude sometimes fills one in when it answers in a hurry (seen with
     * unsupported strategies). "ES" counts only in capitals, since "es" is also a Spanish word.
     */
    private static final Pattern NAMES_A_MARKET = Pattern.compile(
            "\\b(ES|MES)\\b|(?i)\\b(nq|mnq|nasdaq|s&p|sp ?500|spx|e-?mini|mini|micro)\\b|(?i)s&p");

    public static Rules withoutInventedMarket(Rules changes, String text) {
        return changes.has(Field.MARKET) && (text == null || !NAMES_A_MARKET.matcher(text).find())
                ? changes.without(Field.MARKET) : changes;
    }

    /** Range checks for one value on its own. */
    public static boolean isValid(Field field, Object value) {
        return switch (field) {
            case TARGET_R -> (double) value >= 0.5 && (double) value <= 10;
            case STOP_VALUE, TARGET_VALUE -> (double) value > 0;
            case RSI_BUY_BELOW, RSI_SELL_ABOVE -> (double) value > 0 && (double) value < 100;
            case LEVEL_DAYS, FAST_MA, SLOW_MA, RSI_PERIOD, EXIT_BARS, MAX_TRADES_PER_DAY, SWEEP_MIN_BARS, SWEEP_MAX_BARS ->
                    (int) value > 0;
            case STOP_EXTRA_TICKS -> (int) value >= 0;
            default -> true;
        };
    }

    /**
     * Rules that depend on several fields, applied to the merged rules after every change:
     * <ul>
     *   <li>{@code PREVIOUS_DAY} on a daily chart is the previous candle: stored as {@code PREVIOUS_CANDLE}.</li>
     *   <li>{@code NONE} next to real levels is dropped. List fields are kept in enum order, so the same levels or
     *   patterns always freeze to the same hash whatever order the trader named them in.</li>
     *   <li>Points become ticks (×4) once the distance is known, in the stop and in the target.</li>
     *   <li>Moving averages and sweep candle counts given in the wrong order are swapped; a range that starts and ends at the same time loses
     *   its end (a range may cross midnight, e.g. 19:00 to 00:00, so the end may be earlier than the start).</li>
     * </ul>
     */
    public static Rules normalize(Rules r) {
        if (r.get(Field.LEVEL) instanceof List<?> levels) {
            boolean daily = r.is(Field.TIMEFRAME, Timeframe.D1);
            List<Level> fixed = levels.stream().map(l -> (Level) l)
                    .map(l -> daily && l == Level.PREVIOUS_DAY ? Level.PREVIOUS_CANDLE : l)
                    .filter(l -> l != Level.NONE || levels.size() == 1)
                    .distinct().sorted().toList();
            r = r.with(Field.LEVEL, fixed);
        }
        if (r.get(Field.PATTERNS) instanceof List<?> patterns) {
            r = r.with(Field.PATTERNS, patterns.stream().map(p -> (RuleValues.Pattern) p).sorted().toList());
        }
        if (r.is(Field.STOP, StopType.POINTS) && r.has(Field.STOP_VALUE)) {
            r = r.with(Field.STOP, StopType.TICKS).with(Field.STOP_VALUE, r.get(Field.STOP_VALUE, Double.class) * TICKS_PER_POINT);
        }
        if (r.is(Field.TARGET, TargetType.POINTS) && r.has(Field.TARGET_VALUE)) {
            r = r.with(Field.TARGET, TargetType.TICKS)
                    .with(Field.TARGET_VALUE, r.get(Field.TARGET_VALUE, Double.class) * TICKS_PER_POINT);
        }
        Integer fast = r.get(Field.FAST_MA, Integer.class), slow = r.get(Field.SLOW_MA, Integer.class);
        if (fast != null && slow != null && fast > slow) {
            r = r.with(Field.FAST_MA, slow).with(Field.SLOW_MA, fast);
        }
        Integer min = r.get(Field.SWEEP_MIN_BARS, Integer.class), max = r.get(Field.SWEEP_MAX_BARS, Integer.class);
        if (min != null && max != null && min > max) {
            r = r.with(Field.SWEEP_MIN_BARS, max).with(Field.SWEEP_MAX_BARS, min);
        }
        LocalTime from = r.get(Field.LEVEL_FROM, LocalTime.class);
        if (from != null && from.equals(r.get(Field.LEVEL_TO, LocalTime.class))) {
            r = r.without(Field.LEVEL_TO);
        }
        return r;
    }
}

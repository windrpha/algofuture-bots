package com.algofuture.strategychat.domain.service;

import com.algofuture.strategychat.domain.model.Extraction.Doubt;
import com.algofuture.strategychat.domain.model.Field;
import com.algofuture.strategychat.domain.model.Question;
import com.algofuture.strategychat.domain.model.Question.Option;
import com.algofuture.strategychat.domain.model.Question.Type;
import com.algofuture.strategychat.domain.model.RuleValues.Direction;
import com.algofuture.strategychat.domain.model.RuleValues.MaType;
import com.algofuture.strategychat.domain.model.RuleValues.Market;
import com.algofuture.strategychat.domain.model.RuleValues.StopType;
import com.algofuture.strategychat.domain.model.RuleValues.TargetType;
import com.algofuture.strategychat.domain.model.RuleValues.Timeframe;
import com.algofuture.strategychat.domain.model.Rules;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The fixed questions for missing fields. Each button has a language-free id mapped to the fields it writes, so a
 * click never goes through Claude and never depends on the label's wording. Fields that cannot be picked from buttons
 * (the level, the signal, the patterns, the RSI levels) ask the trader to write them.
 */
public final class QuestionCatalog {

    public static final int MAX_QUESTIONS = 3;

    /** Button id → the fields it writes, per field, in display order. */
    private static final Map<Field, Map<String, Rules>> BUTTONS = new EnumMap<>(Field.class);
    /** Suggested values shown for number questions; the id is the value. */
    private static final Map<Field, List<String>> SUGGESTIONS = new EnumMap<>(Field.class);

    static {
        BUTTONS.put(Field.MARKET, ids("NQ", one(Field.MARKET, Market.NQ), "ES", one(Field.MARKET, Market.ES),
                "MNQ", one(Field.MARKET, Market.MNQ), "MES", one(Field.MARKET, Market.MES)));
        BUTTONS.put(Field.STOP, ids("WICK", one(Field.STOP, StopType.WICK), "RANGE", one(Field.STOP, StopType.RANGE),
                "TICKS", one(Field.STOP, StopType.TICKS), "POINTS", one(Field.STOP, StopType.POINTS)));
        BUTTONS.put(Field.TARGET, ids("R1", fixedR(1), "R2", fixedR(2), "R3", fixedR(3),
                "OPPOSITE_EXTREME", one(Field.TARGET, TargetType.OPPOSITE_EXTREME),
                "TICKS", one(Field.TARGET, TargetType.TICKS), "POINTS", one(Field.TARGET, TargetType.POINTS)));
        BUTTONS.put(Field.DIRECTION, ids("AGAINST_MOVE", one(Field.DIRECTION, Direction.AGAINST_MOVE),
                "WITH_MOVE", one(Field.DIRECTION, Direction.WITH_MOVE),
                "LONG_ONLY", one(Field.DIRECTION, Direction.LONG_ONLY),
                "SHORT_ONLY", one(Field.DIRECTION, Direction.SHORT_ONLY)));
        BUTTONS.put(Field.TIMEFRAME, ids("M1", one(Field.TIMEFRAME, Timeframe.M1), "M5", one(Field.TIMEFRAME, Timeframe.M5),
                "M15", one(Field.TIMEFRAME, Timeframe.M15), "H1", one(Field.TIMEFRAME, Timeframe.H1),
                "H4", one(Field.TIMEFRAME, Timeframe.H4), "D1", one(Field.TIMEFRAME, Timeframe.D1)));
        BUTTONS.put(Field.MA_TYPE, ids("EMA", one(Field.MA_TYPE, MaType.EMA), "SMA", one(Field.MA_TYPE, MaType.SMA)));
        SUGGESTIONS.put(Field.TARGET_R, List.of("1", "1.5", "2", "3"));
        SUGGESTIONS.put(Field.LEVEL_DAYS, List.of("5", "10", "20"));
        SUGGESTIONS.put(Field.RSI_PERIOD, List.of("2", "7", "14"));
        SUGGESTIONS.put(Field.SWEEP_MAX_BARS, List.of("2", "3", "4"));
        for (Field f : List.of(Field.STOP_VALUE, Field.TARGET_VALUE, Field.FAST_MA, Field.SLOW_MA)) {
            SUGGESTIONS.put(f, List.of());
        }
    }

    private QuestionCatalog() {
    }

    /**
     * Claude's doubts first, then the missing fields in order; at most {@link #MAX_QUESTIONS} at a time. While a doubt
     * is open there is no "write it" request: the doubt is already a written answer (often about the same level), and
     * the request comes back on the next turn if the field is still missing.
     */
    public static List<Question> questions(List<Doubt> doubts, List<Field> missing, ChatText text) {
        List<Question> out = new ArrayList<>();
        for (Doubt d : doubts) {
            out.add(new Question(null, d.text(), Type.DOUBT, d.options().stream().map(o -> new Option(o, o)).toList()));
        }
        boolean askedToWrite = !doubts.isEmpty();
        for (Field field : missing) {
            Question q = question(field, text);
            if (q.type() == Type.TEXT) {
                if (askedToWrite) {
                    continue;   // one written question covers the level, the signal and their details
                }
                askedToWrite = true;
            }
            out.add(q);
        }
        return List.copyOf(out.subList(0, Math.min(MAX_QUESTIONS, out.size())));
    }

    static Question question(Field field, ChatText text) {
        return new Question(field.jsonName(), text.question(field), type(field), options(field, text));
    }

    static Type type(Field field) {
        if (BUTTONS.containsKey(field)) return Type.CHOICE;
        if (SUGGESTIONS.containsKey(field)) return Type.NUMBER;
        if (field == Field.LEVEL_FROM || field == Field.LEVEL_TO) return Type.TIME;
        return Type.TEXT;
    }

    private static List<Option> options(Field field, ChatText text) {
        if (BUTTONS.containsKey(field)) {
            return BUTTONS.get(field).keySet().stream().map(id -> new Option(id, text.label(field, id))).toList();
        }
        return SUGGESTIONS.getOrDefault(field, List.of()).stream().map(v -> new Option(v, v)).toList();
    }

    /** The fields a button id or a typed number/time writes; empty when the answer is not valid for that field. */
    public static Optional<Rules> apply(Field field, String answer) {
        if (BUTTONS.containsKey(field)) {
            return Optional.ofNullable(answer == null ? null : BUTTONS.get(field).get(answer.strip()));
        }
        Type type = type(field);
        if (type != Type.NUMBER && type != Type.TIME) {
            return Optional.empty();
        }
        return field.parse(answer == null ? null : answer.replace(',', '.'))
                .filter(v -> ChangeConverter.isValid(field, v))
                .map(v -> Rules.empty().with(field, v));
    }

    private static Rules one(Field field, Object value) {
        return Rules.empty().with(field, value);
    }

    private static Rules fixedR(double r) {
        return Rules.empty().with(Field.TARGET, TargetType.FIXED_R).with(Field.TARGET_R, r);
    }

    private static Map<String, Rules> ids(Object... idsAndRules) {
        Map<String, Rules> m = new LinkedHashMap<>();
        for (int i = 0; i < idsAndRules.length; i += 2) {
            m.put((String) idsAndRules[i], (Rules) idsAndRules[i + 1]);
        }
        return m;
    }
}

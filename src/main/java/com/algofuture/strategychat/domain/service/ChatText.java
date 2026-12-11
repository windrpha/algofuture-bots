package com.algofuture.strategychat.domain.service;

import com.algofuture.strategychat.domain.model.Assumption;
import com.algofuture.strategychat.domain.model.Field;
import com.algofuture.strategychat.domain.model.Language;
import com.algofuture.strategychat.domain.model.RuleValues.Level;
import com.algofuture.strategychat.domain.model.Rules;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Every line the trader reads, in one language. Built from the rules and never written by Claude, so the chat cannot
 * claim it understood something it did not, or soften a result. Each language writes its own full sentences (word
 * order differs), so adding a language means one more subclass, not a word-for-word translation table.
 */
public abstract class ChatText {

    public static ChatText of(Language language) {
        return language == Language.EN ? EnglishText.INSTANCE : SpanishText.INSTANCE;
    }

    public abstract String greeting();

    public abstract String nonsense();

    public abstract String opinion();

    public abstract String tooLong();

    public abstract String callLimit();

    public abstract String claudeFailed();

    public abstract String chatOff();

    public abstract String ready();

    public abstract String frozen();

    public abstract String alreadyFrozen();

    public abstract String invalidAnswer();

    /** Asks the trader to write the level or signal, which cannot be picked from buttons. */
    public abstract String writeIt();

    public abstract String unsupported(String part);

    /** The question shown for a missing field. */
    public abstract String question(Field field);

    /** The label of a button; {@code optionId} is the id from {@link QuestionCatalog}. */
    public abstract String label(Field field, String optionId);

    public abstract String assumption(Assumption assumption);

    /** The rules in plain sentences, one per block: what the trader confirms before freezing. */
    public abstract List<String> summary(Rules rules);

    /** The names of the blocks already understood ("the level", "the signal"...) and the count still missing. */
    protected abstract String progressLine(List<String> understood, int missing);

    protected abstract String blockName(Field field);

    /** "I got the level, the signal and the target. 2 items missing." */
    public String progress(Rules stated, int missing, String unsupported) {
        List<String> parts = new ArrayList<>();
        for (Field f : List.of(Field.MARKET, Field.LEVEL, Field.SIGNAL, Field.STOP, Field.TARGET)) {
            if (stated.has(f) && !(f == Field.LEVEL && stated.is(Field.LEVEL, List.of(Level.NONE)))) {
                parts.add(blockName(f));
            }
        }
        String line = progressLine(parts, missing);
        return unsupported == null ? line : unsupported(unsupported) + " " + line;
    }

    /** The levels in enum order; empty when there are none yet. */
    protected static List<Level> levels(Rules r) {
        return r.get(Field.LEVEL) instanceof List<?> list ? list.stream().map(l -> (Level) l).toList() : List.of();
    }

    /** "8:00", "8:30". */
    protected static String time(LocalTime t) {
        return t == null ? "?" : t.getHour() + ":" + String.format("%02d", t.getMinute());
    }

    protected static String time(Rules r, Field field) {
        return time(r.get(field, LocalTime.class));
    }

    protected static String number(Object v) {
        Object j = Field.toJson(v);
        return j == null ? "?" : j.toString();
    }

    /** "a", "a and b", "a, b and c" with the language's "and". */
    protected static String join(List<String> parts, String and) {
        if (parts.size() == 1) {
            return parts.get(0);
        }
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " " + and + " " + parts.get(parts.size() - 1);
    }
}

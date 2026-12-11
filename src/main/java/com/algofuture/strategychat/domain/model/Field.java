package com.algofuture.strategychat.domain.model;

import com.algofuture.strategychat.domain.model.RuleValues.Direction;
import com.algofuture.strategychat.domain.model.RuleValues.Entry;
import com.algofuture.strategychat.domain.model.RuleValues.Level;
import com.algofuture.strategychat.domain.model.RuleValues.MaType;
import com.algofuture.strategychat.domain.model.RuleValues.Market;
import com.algofuture.strategychat.domain.model.RuleValues.Pattern;
import com.algofuture.strategychat.domain.model.RuleValues.Sides;
import com.algofuture.strategychat.domain.model.RuleValues.Signal;
import com.algofuture.strategychat.domain.model.RuleValues.StopType;
import com.algofuture.strategychat.domain.model.RuleValues.TargetType;
import com.algofuture.strategychat.domain.model.RuleValues.Timeframe;
import com.algofuture.strategychat.domain.model.RuleValues.Zone;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Every field of a strategy's rules, with the JSON name Claude and the UI use and the type its value converts to.
 * One constant per line in the form {@code NAME("json", Type.class)}: {@code chat-evals/run.py} parses them.
 */
public enum Field {
    MARKET("market", Market.class),
    ZONE("zone", Zone.class),
    TIMEFRAME("timeframe", Timeframe.class),
    CANDLE_START("candleStart", LocalTime.class),
    LEVEL("level", Level.class),
    LEVEL_FROM("levelFrom", LocalTime.class),
    LEVEL_TO("levelTo", LocalTime.class),
    LEVEL_DAYS("levelDays", Integer.class),
    SIGNAL("signal", Signal.class),
    SWEEP_MIN_BARS("sweepMinBars", Integer.class),
    SWEEP_MAX_BARS("sweepMaxBars", Integer.class),
    SIDES("sides", Sides.class),
    DIRECTION("direction", Direction.class),
    WINDOW_FROM("windowFrom", LocalTime.class),
    WINDOW_TO("windowTo", LocalTime.class),
    PATTERNS("patterns", Pattern.class),
    FAST_MA("fastMa", Integer.class),
    SLOW_MA("slowMa", Integer.class),
    MA_TYPE("maType", MaType.class),
    RSI_PERIOD("rsiPeriod", Integer.class),
    RSI_BUY_BELOW("rsiBuyBelow", Double.class),
    RSI_SELL_ABOVE("rsiSellAbove", Double.class),
    ENTRY("entry", Entry.class),
    STOP("stop", StopType.class),
    STOP_VALUE("stopValue", Double.class),
    STOP_EXTRA_TICKS("stopExtraTicks", Integer.class),
    TARGET("target", TargetType.class),
    TARGET_R("targetR", Double.class),
    TARGET_VALUE("targetValue", Double.class),
    EXIT_TIME("exitTime", LocalTime.class),
    EXIT_BARS("exitBars", Integer.class),
    MAX_TRADES_PER_DAY("maxTradesPerDay", Integer.class);

    static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private final String jsonName;
    private final Class<?> type;

    Field(String jsonName, Class<?> type) {
        this.jsonName = jsonName;
        this.type = type;
    }

    public String jsonName() {
        return jsonName;
    }

    public Class<?> type() {
        return type;
    }

    /** {@code level} and {@code patterns} hold several values; each pair Claude sends adds one. */
    public boolean isList() {
        return this == LEVEL || this == PATTERNS;
    }

    public static Optional<Field> byJsonName(String name) {
        return Arrays.stream(values()).filter(f -> f.jsonName.equals(name)).findFirst();
    }

    /**
     * Converts one text value to this field's type: an enum constant, an "HH:MM" time or a number. Empty when the text
     * does not fit (the caller logs it and asks again). For a list field it converts a single value.
     */
    public Optional<Object> parse(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String t = text.strip();
        try {
            if (type.isEnum()) {
                for (Object constant : type.getEnumConstants()) {
                    if (((Enum<?>) constant).name().equals(t)) {
                        return Optional.of(constant);
                    }
                }
                return Optional.empty();
            }
            if (type == LocalTime.class) {
                return Optional.of(LocalTime.parse(t.length() == 4 ? "0" + t : t, HHMM));
            }
            double number = Double.parseDouble(t);
            if (!Double.isFinite(number)) {
                return Optional.empty();
            }
            if (type == Integer.class) {
                return number == Math.rint(number) ? Optional.of((int) number) : Optional.empty();
            }
            return Optional.of(number);
        } catch (NumberFormatException | DateTimeParseException e) {
            return Optional.empty();
        }
    }

    /** The value as the UI and Claude see it: enum name, "HH:MM", or the number (whole numbers without decimals). */
    public static Object toJson(Object value) {
        if (value instanceof Enum<?> e) {
            return e.name();
        }
        if (value instanceof LocalTime t) {
            return t.format(HHMM);
        }
        if (value instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1e15) {
            return d.longValue();
        }
        if (value instanceof List<?> list) {
            return list.stream().map(Field::toJson).toList();
        }
        return value;
    }
}

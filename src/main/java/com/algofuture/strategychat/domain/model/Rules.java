package com.algofuture.strategychat.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A strategy's rules: the fields known so far, each with a value of its {@link Field#type()}. Immutable; every change
 * returns a copy. A missing field means "not known yet".
 */
public final class Rules {

    private static final Rules EMPTY = new Rules(new EnumMap<>(Field.class));

    private final EnumMap<Field, Object> values;

    private Rules(EnumMap<Field, Object> values) {
        this.values = values;
    }

    public static Rules empty() {
        return EMPTY;
    }

    public boolean has(Field field) {
        return values.containsKey(field);
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    public int size() {
        return values.size();
    }

    public Object get(Field field) {
        return values.get(field);
    }

    public <T> T get(Field field, Class<T> type) {
        Object v = values.get(field);
        return type.isInstance(v) ? type.cast(v) : null;
    }

    /** True when the field holds exactly this value (for enums: {@code is(Field.STOP, StopType.WICK)}). */
    public boolean is(Field field, Object value) {
        return Objects.equals(values.get(field), value);
    }

    /** True when the field holds this value, or, for a list field, when its list contains it. */
    public boolean includes(Field field, Object value) {
        return values.get(field) instanceof List<?> list ? list.contains(value) : is(field, value);
    }

    public Rules with(Field field, Object value) {
        if (value == null) {
            return without(field);
        }
        EnumMap<Field, Object> copy = new EnumMap<>(values);
        copy.put(field, value instanceof List<?> l ? List.copyOf(l) : value);
        return new Rules(copy);
    }

    public Rules without(Field field) {
        if (!values.containsKey(field)) {
            return this;
        }
        EnumMap<Field, Object> copy = new EnumMap<>(values);
        copy.remove(field);
        return new Rules(copy);
    }

    /** Adds one value to a list field ({@code level}, {@code patterns}), skipping repeats. */
    public Rules add(Field field, Object value) {
        List<Object> list = new ArrayList<>();
        if (values.get(field) instanceof List<?> current) {
            list.addAll(current);
        }
        if (!list.contains(value)) {
            list.add(value);
        }
        return with(field, list);
    }

    /** Fields in {@code changes} overwrite these; the rest stay. */
    public Rules merge(Rules changes) {
        if (changes.values.isEmpty()) {
            return this;
        }
        EnumMap<Field, Object> copy = new EnumMap<>(values);
        copy.putAll(changes.values);
        return new Rules(copy);
    }

    public List<Field> fields() {
        return List.copyOf(values.keySet());
    }

    /** JSON names to JSON values, in field order: what the UI shows and what goes to Claude as {@code current_rules}. */
    public Map<String, Object> toJson() {
        Map<String, Object> out = new LinkedHashMap<>();
        values.forEach((field, value) -> out.put(field.jsonName(), Field.toJson(value)));
        return Collections.unmodifiableMap(out);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Rules r && r.values.equals(values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return toJson().toString();
    }
}

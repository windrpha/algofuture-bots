package com.algofuture.strategychat.domain.model;

import java.util.List;

/**
 * One question the chat shows. How the UI answers depends on {@code type}:
 * <ul>
 *   <li>{@code CHOICE}: the UI posts {@code field} and the chosen option's {@code id} to {@code /answers}; the server
 *   writes the field without calling Claude. The {@code label} is only for display, in the session's language.</li>
 *   <li>{@code NUMBER}, {@code TIME}: the UI posts {@code field} and the typed value (options are suggestions whose id
 *   is the value itself) to {@code /answers}.</li>
 *   <li>{@code TEXT}: the field cannot be picked from buttons (the level, the signal); the trader writes it and the
 *   UI posts it to {@code /messages}.</li>
 *   <li>{@code DOUBT}: Claude's question about something ambiguous; {@code field} is null and the chosen option's
 *   label goes to {@code /messages} as text.</li>
 * </ul>
 */
public record Question(String field, String text, Type type, List<Option> options) {

    public enum Type { CHOICE, NUMBER, TIME, TEXT, DOUBT }

    /** {@code id} is what the UI sends back; {@code label} is what it shows. */
    public record Option(String id, String label) {
    }

    public Question {
        options = options == null ? List.of() : List.copyOf(options);
    }
}

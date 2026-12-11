package com.algofuture.strategychat.domain.model;

import com.algofuture.strategychat.domain.model.RuleValues.MessageKind;

import java.util.List;

/**
 * What Claude returns for one message: its kind, the fields the message mentions (as name/value text pairs, converted
 * and validated by the server), up to two questions about something ambiguous it did say, and the part that does not
 * exist yet.
 */
public record Extraction(MessageKind kind, List<Change> changes, List<Doubt> doubts, String unsupported) {

    public Extraction {
        changes = changes == null ? List.of() : List.copyOf(changes);
        doubts = doubts == null ? List.of() : List.copyOf(doubts);
        unsupported = unsupported == null || unsupported.isBlank() ? null : unsupported.strip();
    }

    /** One field the message mentions: {@code field} is a {@link Field#jsonName()}, {@code value} its value as text. */
    public record Change(String field, String value) {
    }

    /** A question about something the trader said that has two readings. */
    public record Doubt(String text, List<String> options) {

        public Doubt {
            options = options == null ? List.of() : List.copyOf(options);
        }
    }
}

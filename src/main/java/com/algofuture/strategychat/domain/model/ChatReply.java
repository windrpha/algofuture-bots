package com.algofuture.strategychat.domain.model;

import java.util.List;
import java.util.Map;

/**
 * Everything the UI needs after each step: the chat line, the questions to show, and the rules panel. All text is in
 * {@code language}; rule names and values are language-free.
 *
 * @param language    "es" or "en"
 * @param rules       the rules with defaults applied (JSON names to values)
 * @param assumptions defaults in use, in plain words, editable in the panel
 * @param missing     JSON names of the fields still missing; empty means the rules can be frozen
 * @param summary     the rules in plain sentences, only when complete
 * @param hash        SHA-256 of the frozen rules, only once frozen
 */
public record ChatReply(String sessionId, String language, State state, String message, List<Question> questions,
                        Map<String, Object> rules, List<String> assumptions, List<String> missing,
                        List<String> summary, String hash) {

    public enum State { ASKING, READY, FROZEN }
}

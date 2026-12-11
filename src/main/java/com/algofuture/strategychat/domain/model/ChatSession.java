package com.algofuture.strategychat.domain.model;

import com.algofuture.strategychat.domain.model.Extraction.Doubt;

import java.time.Instant;
import java.util.List;

/**
 * One trader describing one strategy. {@code stated} holds only what the trader said or picked; defaults are added
 * each time the rules are shown (see {@code Defaults}). Once frozen, nothing changes.
 *
 * @param language the language the trader reads, fixed when the session starts
 * @param calls    calls to Claude so far (capped per strategy)
 * @param doubts   Claude's open questions, shown until the next message
 * @param frozen   canonical JSON and hash once frozen, else null
 */
public record ChatSession(String id, Language language, Rules stated, List<Doubt> doubts, int calls, FrozenRules frozen,
                          Instant updatedAt) {

    public record FrozenRules(String json, String hash) {
    }

    public ChatSession {
        doubts = doubts == null ? List.of() : List.copyOf(doubts);
        language = language == null ? Language.ES : language;
    }

    public static ChatSession start(String id, Language language, Instant now) {
        return new ChatSession(id, language, Rules.empty(), List.of(), 0, null, now);
    }

    public boolean isFrozen() {
        return frozen != null;
    }

    public ChatSession withRules(Rules rules, List<Doubt> openDoubts, Instant now) {
        return new ChatSession(id, language, rules, openDoubts, calls, frozen, now);
    }

    public ChatSession withCall(Instant now) {
        return new ChatSession(id, language, stated, doubts, calls + 1, frozen, now);
    }

    public ChatSession freeze(FrozenRules rules, Instant now) {
        return new ChatSession(id, language, stated, List.of(), calls, rules, now);
    }
}

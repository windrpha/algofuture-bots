package com.algofuture.strategychat.infrastructure.adapter;

import com.algofuture.strategychat.domain.model.Extraction;
import com.algofuture.strategychat.domain.model.Extraction.Change;
import com.algofuture.strategychat.domain.model.Language;
import com.algofuture.strategychat.domain.model.RuleValues.MessageKind;
import com.algofuture.strategychat.domain.model.Rules;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaudeRuleExtractorAdapterTest {

    @Test
    void withoutAKeyTheChatIsOff_andNothingIsCalled() {
        for (Optional<String> key : List.of(Optional.<String>empty(), Optional.of(""), Optional.of("  "))) {
            ClaudeRuleExtractorAdapter adapter = new ClaudeRuleExtractorAdapter(key, "claude-haiku-5-5", new ObjectMapper());
            assertFalse(adapter.available());
            assertTrue(adapter.extract(Rules.empty(), "CRT de 4 horas en NQ", Language.ES).isEmpty());
        }
    }

    @Test
    void promptAndSchemaLoad() {
        assertTrue(ClaudeRuleExtractorAdapter.SYSTEM_PROMPT.startsWith("You are the rule extractor"));
        assertTrue(ClaudeRuleExtractorAdapter.SCHEMA._additionalProperties().containsKey("properties"));
    }

    /** One real call (about USD 0.0003). Runs only when ANTHROPIC_API_KEY is set, so CI skips it. */
    @Test
    @EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
    void realCall_readsTheEightAmSweep() {
        ClaudeRuleExtractorAdapter adapter = new ClaudeRuleExtractorAdapter(Optional.of(System.getenv("ANTHROPIC_API_KEY")),
                "claude-haiku-5-5", new ObjectMapper());
        Extraction e = adapter.extract(Rules.empty(), "La vela de 3H de 5 a 8 marca el rango. A partir de las 8, si barre "
                + "un lado y la de 1H cierra adentro, entro en contra. RR 1:2.", Language.ES).orElseThrow();
        assertEquals(MessageKind.STRATEGY, e.kind());
        assertTrue(e.changes().contains(new Change("signal", "SWEEP_CLOSE_INSIDE")), e.changes().toString());
        assertTrue(e.changes().contains(new Change("levelFrom", "05:00")), e.changes().toString());
        adapter.close();
    }
}

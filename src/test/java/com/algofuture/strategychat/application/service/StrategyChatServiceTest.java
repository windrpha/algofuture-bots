package com.algofuture.strategychat.application.service;

import com.algofuture.strategychat.application.port.out.ChatSessionPort;
import com.algofuture.strategychat.application.port.out.RuleExtractorPort;
import com.algofuture.strategychat.domain.model.ChatReply;
import com.algofuture.strategychat.domain.model.ChatReply.State;
import com.algofuture.strategychat.domain.model.ChatSession;
import com.algofuture.strategychat.domain.model.Extraction;
import com.algofuture.strategychat.domain.model.Extraction.Change;
import com.algofuture.strategychat.domain.model.Language;
import com.algofuture.strategychat.domain.model.Question;
import com.algofuture.strategychat.domain.model.RuleValues.MessageKind;
import com.algofuture.strategychat.domain.model.Rules;
import com.algofuture.strategychat.domain.service.ChatText;
import com.algofuture.strategychat.domain.service.ChatRulesTest;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StrategyChatServiceTest {

    private static final String EIGHT_AM_SWEEP = "La vela de 3H de 5 a 8 marca el rango. A partir de las 8, si barre un "
            + "lado y la de 1H cierra adentro, entro en contra. RR 1:2.";

    /** Stands in for Claude: returns a fixed extraction and records what it was sent. */
    static class FakeExtractor implements RuleExtractorPort {
        boolean available = true;
        Extraction next;
        final List<String> texts = new ArrayList<>();
        final List<Rules> currents = new ArrayList<>();

        @Override
        public boolean available() {
            return available;
        }

        Language language;

        @Override
        public Optional<Extraction> extract(Rules current, String text, Language language) {
            this.language = language;
            currents.add(current);
            texts.add(text);
            return Optional.ofNullable(next);
        }
    }

    static class FakeSessions implements ChatSessionPort {
        final Map<String, ChatSession> m = new HashMap<>();

        @Override
        public Optional<ChatSession> find(String id) {
            return Optional.ofNullable(m.get(id));
        }

        @Override
        public void save(ChatSession session) {
            m.put(session.id(), session);
        }
    }

    private static final ChatText ES = ChatText.of(Language.ES), EN = ChatText.of(Language.EN);

    private final FakeExtractor claude = new FakeExtractor();
    private final StrategyChatService chat = new StrategyChatService(claude, new FakeSessions(),
            Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC));

    private static Extraction strategy(List<Change> changes) {
        return new Extraction(MessageKind.STRATEGY, changes, List.of(), null);
    }

    @Test
    void eightAmSweep_oneCallTwoClicks_thenFrozen() {
        String id = chat.start(Language.ES).sessionId();
        claude.next = strategy(ChatRulesTest.EIGHT_AM_SWEEP);

        ChatReply r = chat.text(id, EIGHT_AM_SWEEP).orElseThrow();
        assertEquals(State.ASKING, r.state());
        assertEquals("Entendí el nivel, la señal y el objetivo. Me faltan 2 datos.", r.message());
        assertEquals(List.of("stop", "market"), r.questions().stream().map(Question::field).toList());
        assertEquals(List.of("stop", "market"), r.missing());

        chat.answer(id, "market", "NQ");
        r = chat.answer(id, "stop", "WICK").orElseThrow();
        assertEquals(State.READY, r.state());
        assertEquals(ES.ready(), r.message());
        assertTrue(r.summary().contains("Mercado: NQ."));
        assertEquals(1, claude.texts.size(), "clicks never call Claude");

        r = chat.freeze(id).orElseThrow();
        assertEquals(State.FROZEN, r.state());
        assertEquals(ES.frozen(), r.message());
        assertNotNull(r.hash());
        assertEquals(ES.alreadyFrozen(), chat.text(id, "mejor el stop al otro lado").orElseThrow().message());
        assertEquals(1, claude.texts.size());
    }

    @Test
    void englishSession_sameRulesAndHash_englishText() {
        String es = chat.start(Language.ES).sessionId();
        ChatReply start = chat.start(Language.EN);
        String en = start.sessionId();
        assertEquals("en", start.language());
        assertEquals(EN.greeting(), start.message());
        claude.next = strategy(ChatRulesTest.EIGHT_AM_SWEEP);
        chat.text(es, EIGHT_AM_SWEEP);
        ChatReply r = chat.text(en, "The 3H candle from 5 to 8 sets the range; after 8, if the 1H candle sweeps one side and closes back inside, I fade it. 1:2 RR.").orElseThrow();
        assertEquals(Language.EN, claude.language);
        assertEquals("I got the level, the signal and the target. 2 items missing.", r.message());
        assertEquals("Where does the stop go?", r.questions().get(0).text());
        for (String id : List.of(es, en)) {
            chat.answer(id, "market", "NQ");
            chat.answer(id, "stop", "WICK");
        }
        ChatReply frozenEs = chat.freeze(es).orElseThrow(), frozenEn = chat.freeze(en).orElseThrow();
        assertEquals(frozenEs.hash(), frozenEn.hash(), "the rules do not depend on the language");
        assertEquals(EN.frozen(), frozenEn.message());
        assertTrue(frozenEn.summary().contains("Market: NQ."), frozenEn.summary().toString());
        assertTrue(frozenEn.assumptions().contains("Monday to Friday"), frozenEn.assumptions().toString());
    }

    @Test
    void startShowsOnlyTheGreeting_questionsComeAfterTheFirstMessage() {
        ChatReply start = chat.start(Language.EN);
        assertEquals(State.ASKING, start.state());
        assertEquals(EN.greeting(), start.message());
        assertTrue(start.questions().isEmpty());
        assertTrue(start.rules().isEmpty());
        assertTrue(start.assumptions().isEmpty());
        assertTrue(start.missing().isEmpty());
        assertEquals(start, chat.view(start.sessionId()).orElseThrow());

        claude.next = strategy(ChatRulesTest.EIGHT_AM_SWEEP);
        ChatReply r = chat.text(start.sessionId(), EIGHT_AM_SWEEP).orElseThrow();
        assertFalse(r.questions().isEmpty());
        assertFalse(r.assumptions().isEmpty());
        assertEquals("NEW_YORK", r.rules().get("zone"));
    }

    @Test
    void garbageShorterThanThreeWords_neverReachesClaude() {
        String id = chat.start(Language.ES).sessionId();
        ChatReply r = chat.text(id, "ADFASDFASDFASD").orElseThrow();
        assertEquals(ES.nonsense(), r.message());
        assertNull(r.rules().get("signal"));
        assertTrue(claude.texts.isEmpty());
    }

    @Test
    void opinionAndNonsense_leaveTheRulesUntouched() {
        String id = chat.start(Language.ES).sessionId();
        claude.next = new Extraction(MessageKind.OPINION, List.of(), List.of(), null);
        assertEquals(ES.opinion(), chat.text(id, "¿esta estrategia es buena?").orElseThrow().message());
        claude.next = strategy(List.of());
        ChatReply r = chat.text(id, "compro barato vendo caro").orElseThrow();
        assertEquals(ES.nonsense(), r.message());
        assertEquals(State.ASKING, r.state());
        assertTrue(chat.view(id).orElseThrow().missing().contains("signal"));
    }

    @Test
    void unsupportedPartIsNamed_andWhatWasUnderstoodIsKept() {
        String id = chat.start(Language.ES).sessionId();
        claude.next = new Extraction(MessageKind.UNSUPPORTED, List.of(new Change("market", "ES")), List.of(), "filtro de VWAP");
        ChatReply r = chat.text(id, "ORB con VWAP como filtro en ES").orElseThrow();
        assertTrue(r.message().startsWith("Todavía no puedo probar: filtro de VWAP."), r.message());
        assertEquals("ES", r.rules().get("market"));
    }

    @Test
    void invalidValuesFromClaudeAreDropped_andAskedAgain() {
        String id = chat.start(Language.ES).sessionId();
        claude.next = strategy(List.of(new Change("market", "BITCOIN"), new Change("stop", "WICK")));
        ChatReply r = chat.text(id, "bitcoin con stop en la mecha").orElseThrow();
        assertNull(r.rules().get("market"));
        assertTrue(r.missing().contains("market"));
    }

    @Test
    void anInventedMarketIsDropped_theRestIsKept() {
        String id = chat.start(Language.EN).sessionId();
        claude.next = new Extraction(MessageKind.UNSUPPORTED, List.of(new Change("market", "NQ"), new Change("stop", "ATR"),
                new Change("stopValue", "2")), List.of(), "trailing stop");
        ChatReply r = chat.text(id, "stop 2 ATR, then trail the stop at the 10-day low").orElseThrow();
        assertNull(r.rules().get("market"));
        assertEquals("ATR", r.rules().get("stop"));
        assertTrue(r.message().startsWith("I can't test this yet: trailing stop."), r.message());
    }

    @Test
    void knownFieldsGoToClaude_withoutDefaults() {
        String id = chat.start(Language.ES).sessionId();
        chat.answer(id, "market", "NQ");
        claude.next = strategy(List.of(new Change("stop", "RANGE")));
        chat.text(id, "mejor el stop al otro lado");
        assertEquals(Map.of("market", "NQ"), claude.currents.get(0).toJson());
    }

    @Test
    void chatOff_tooManyCalls_andTooLong() {
        String id = chat.start(Language.ES).sessionId();
        claude.available = false;
        assertEquals(ES.chatOff(), chat.text(id, "CRT de 4 horas en NQ").orElseThrow().message());
        claude.available = true;
        claude.next = strategy(List.of(new Change("market", "NQ")));
        for (int i = 0; i < StrategyChatService.MAX_CALLS; i++) {
            chat.text(id, "CRT de 4 horas en NQ");
        }
        assertEquals(ES.callLimit(), chat.text(id, "CRT de 4 horas en NQ").orElseThrow().message());
        assertEquals(ES.tooLong(), chat.text(id, "a ".repeat(1500)).orElseThrow().message());
        assertEquals(StrategyChatService.MAX_CALLS, claude.texts.size());
    }

    @Test
    void panelEdits_andClearingBringsTheDefaultBack() {
        String id = chat.start(Language.ES).sessionId();
        ChatReply r = chat.edit(id, Map.of("exitTime", "14:00", "targetR", "abc", "patterns", "HAMMER,DOJI")).orElseThrow();
        assertEquals("14:00", r.rules().get("exitTime"));
        assertNull(r.rules().get("targetR"));
        assertEquals(List.of("HAMMER", "DOJI"), r.rules().get("patterns"));
        Map<String, String> clear = new HashMap<>();
        clear.put("exitTime", "");
        assertEquals("16:00", chat.edit(id, clear).orElseThrow().rules().get("exitTime"));
    }

    @Test
    void cannotFreezeWhileSomethingIsMissing() {
        ChatReply r = chat.freeze(chat.start(Language.ES).sessionId()).orElseThrow();
        assertEquals(State.ASKING, r.state());
        assertNull(r.hash());
    }

    @Test
    void unknownSession() {
        assertTrue(chat.text("no-such-id", "hola que tal").isEmpty());
    }
}

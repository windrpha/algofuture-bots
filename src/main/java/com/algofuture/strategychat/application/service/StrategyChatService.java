package com.algofuture.strategychat.application.service;

import com.algofuture.strategychat.application.port.out.ChatSessionPort;
import com.algofuture.strategychat.application.port.out.RuleExtractorPort;
import com.algofuture.strategychat.domain.model.ChatReply;
import com.algofuture.strategychat.domain.model.ChatReply.State;
import com.algofuture.strategychat.domain.model.ChatSession;
import com.algofuture.strategychat.domain.model.Extraction;
import com.algofuture.strategychat.domain.model.Extraction.Doubt;
import com.algofuture.strategychat.domain.model.Field;
import com.algofuture.strategychat.domain.model.Language;
import com.algofuture.strategychat.domain.model.Question;
import com.algofuture.strategychat.domain.model.Rules;
import com.algofuture.strategychat.domain.service.ChangeConverter;
import com.algofuture.strategychat.domain.service.ChatText;
import com.algofuture.strategychat.domain.service.Defaults;
import com.algofuture.strategychat.domain.service.MissingFields;
import com.algofuture.strategychat.domain.service.QuestionCatalog;
import com.algofuture.strategychat.domain.service.RuleFreezer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The strategy chat: Claude only reads free text into fields; everything else (defaults, what is missing, the
 * questions, button clicks, panel edits, the messages and when the rules are complete) is decided here, without
 * calling Claude. A typical strategy costs one call: the trader writes once and answers the rest with clicks. Every
 * line is in the session's language ({@link ChatText}); the rules themselves are language-free.
 */
@ApplicationScoped
public class StrategyChatService {

    private static final Logger LOG = Logger.getLogger(StrategyChatService.class);

    static final int MAX_CHARS = 2000, MIN_WORDS = 3, MAX_CALLS = 4;

    private final RuleExtractorPort extractor;
    private final ChatSessionPort sessions;
    private final Clock clock;

    @Inject
    public StrategyChatService(RuleExtractorPort extractor, ChatSessionPort sessions) {
        this(extractor, sessions, Clock.systemUTC());
    }

    StrategyChatService(RuleExtractorPort extractor, ChatSessionPort sessions, Clock clock) {
        this.extractor = extractor;
        this.sessions = sessions;
        this.clock = clock;
    }

    public ChatReply start(Language language) {
        ChatSession s = ChatSession.start(UUID.randomUUID().toString(), language, clock.instant());
        sessions.save(s);
        return greeting(s);
    }

    public Optional<ChatReply> view(String id) {
        return sessions.find(id).map(s -> isUntouched(s) ? greeting(s) : reply(s, null, s.doubts(), null));
    }

    /** Free text from the trader: the only step that may call Claude. */
    public Optional<ChatReply> text(String id, String text) {
        return sessions.find(id).map(s -> {
            String t = text == null ? "" : text.strip();
            if (s.isFrozen()) return reply(s, text(s).alreadyFrozen(), List.of(), null);
            if (t.length() > MAX_CHARS) return reply(s, text(s).tooLong(), s.doubts(), null);
            if (t.split("\\s+").length < MIN_WORDS) return reply(s, text(s).nonsense(), s.doubts(), null);
            if (s.calls() >= MAX_CALLS) return reply(s, text(s).callLimit(), s.doubts(), null);
            if (!extractor.available()) return reply(s, text(s).chatOff(), s.doubts(), null);

            Optional<Extraction> read = extractor.extract(s.stated(), t, s.language());
            ChatSession counted = s.withCall(clock.instant());
            sessions.save(counted);
            if (read.isEmpty()) return reply(counted, text(s).claudeFailed(), counted.doubts(), null);
            return apply(counted, read.get(), t);
        });
    }

    /** A button id, or a number/time typed into one of its questions: no call to Claude. */
    public Optional<ChatReply> answer(String id, String field, String value) {
        return sessions.find(id).map(s -> {
            if (s.isFrozen()) return reply(s, text(s).alreadyFrozen(), List.of(), null);
            Optional<Rules> change = Field.byJsonName(field).flatMap(f -> QuestionCatalog.apply(f, value));
            if (change.isEmpty()) return reply(s, text(s).invalidAnswer(), s.doubts(), null);
            return saveAndReply(s, s.stated().merge(change.get()), s.doubts(), null);
        });
    }

    /**
     * Edits from the rules panel: each JSON name maps to its new value as text, or to null/blank to clear it (which
     * brings the default back, if the field has one). No call to Claude. Invalid values are ignored.
     */
    public Optional<ChatReply> edit(String id, Map<String, String> edits) {
        return sessions.find(id).map(s -> {
            if (s.isFrozen()) return reply(s, text(s).alreadyFrozen(), List.of(), null);
            Rules r = s.stated();
            for (Map.Entry<String, String> e : edits.entrySet()) {
                Optional<Field> field = Field.byJsonName(e.getKey());
                if (field.isEmpty()) continue;
                Field f = field.get();
                if (e.getValue() == null || e.getValue().isBlank()) {
                    r = r.without(f);
                } else if (f.isList()) {
                    Rules list = Rules.empty();
                    for (String part : e.getValue().split(",")) {
                        Optional<Object> v = f.parse(part);
                        if (v.isPresent()) list = list.add(f, v.get());
                    }
                    if (list.has(f)) r = r.with(f, list.get(f));
                } else {
                    Optional<Object> v = f.parse(e.getValue()).filter(x -> ChangeConverter.isValid(f, x));
                    if (v.isPresent()) r = r.with(f, v.get());
                }
            }
            return saveAndReply(s, r, s.doubts(), null);
        });
    }

    /** Freezes the rules (with their defaults) once nothing is missing; otherwise returns the state unchanged. */
    public Optional<ChatReply> freeze(String id) {
        return sessions.find(id).map(s -> {
            if (s.isFrozen()) return reply(s, text(s).alreadyFrozen(), List.of(), null);
            Rules effective = Defaults.apply(s.stated()).rules();
            if (!MissingFields.of(effective).isEmpty()) return reply(s, null, s.doubts(), null);
            ChatSession frozen = s.freeze(RuleFreezer.freeze(effective), clock.instant());
            sessions.save(frozen);
            LOG.infof("Strategy chat: rules frozen, session %s, hash %s", frozen.id(), frozen.frozen().hash());
            return reply(frozen, text(s).frozen(), List.of(), null);
        });
    }

    private ChatReply apply(ChatSession s, Extraction e, String text) {
        return switch (e.kind()) {
            case OPINION -> reply(s, text(s).opinion(), s.doubts(), null);
            case NONSENSE -> reply(s, text(s).nonsense(), s.doubts(), null);
            case STRATEGY, UNSUPPORTED -> {
                ChangeConverter.Result converted = ChangeConverter.convert(e.changes());
                if (!converted.invalid().isEmpty()) {
                    LOG.infof("Strategy chat: dropped invalid fields from Claude %s", converted.invalid());
                }
                Rules changes = ChangeConverter.withoutInventedMarket(converted.rules(), text);
                if (changes.size() < converted.rules().size()) {
                    LOG.infof("Strategy chat: dropped a market the message does not name (%s)", converted.rules().get(Field.MARKET));
                }
                if (changes.isEmpty() && e.doubts().isEmpty()) {
                    String message = e.unsupported() != null ? text(s).unsupported(e.unsupported()) : text(s).nonsense();
                    yield reply(s, message, s.doubts(), null);
                }
                yield saveAndReply(s, s.stated().merge(changes), e.doubts(), e.unsupported());
            }
        };
    }

    private ChatReply saveAndReply(ChatSession s, Rules stated, List<Doubt> doubts, String unsupported) {
        ChatSession updated = s.withRules(ChangeConverter.normalize(stated), doubts, clock.instant());
        sessions.save(updated);
        return reply(updated, null, doubts, unsupported);
    }

    /** Nothing said, picked or sent to Claude yet. */
    private static boolean isUntouched(ChatSession s) {
        return s.stated().isEmpty() && s.doubts().isEmpty() && s.calls() == 0;
    }

    /**
     * The reply before the trader writes anything: only the greeting. Questions, defaults and assumptions show up once
     * there is a strategy to ask about.
     */
    private static ChatReply greeting(ChatSession s) {
        return new ChatReply(s.id(), s.language().code(), State.ASKING, text(s).greeting(), List.of(), Map.of(),
                List.of(), List.of(), List.of(), null);
    }

    /**
     * Builds the reply from the session. {@code fixedMessage} is a line to show as is; when null, the line is the
     * progress or "ready" line, naming {@code unsupported} if Claude reported a part that does not exist yet.
     */
    private ChatReply reply(ChatSession s, String fixedMessage, List<Doubt> doubts, String unsupported) {
        ChatText text = text(s);
        Defaults.Result withDefaults = Defaults.apply(s.stated());
        Rules effective = withDefaults.rules();
        List<String> assumptions = withDefaults.assumptions().stream().map(text::assumption).toList();
        String language = s.language().code();
        if (s.isFrozen()) {
            return new ChatReply(s.id(), language, State.FROZEN, fixedMessage, List.of(), effective.toJson(),
                    assumptions, List.of(), text.summary(effective), s.frozen().hash());
        }
        List<Field> missing = MissingFields.of(effective);
        List<Question> questions = QuestionCatalog.questions(doubts, missing, text);
        boolean complete = missing.isEmpty() && doubts.isEmpty();
        String message;
        if (fixedMessage != null) {
            message = fixedMessage;
        } else if (complete) {
            message = (unsupported != null ? text.unsupported(unsupported) + " " : "") + text.ready();
        } else if (s.stated().isEmpty() && unsupported == null) {
            message = text.greeting();
        } else {
            message = text.progress(s.stated(), Math.max(missing.size(), questions.size()), unsupported);
        }
        return new ChatReply(s.id(), language, complete ? State.READY : State.ASKING, message, questions,
                effective.toJson(), assumptions, missing.stream().map(Field::jsonName).toList(),
                complete ? text.summary(effective) : List.of(), null);
    }

    private static ChatText text(ChatSession s) {
        return ChatText.of(s.language());
    }
}

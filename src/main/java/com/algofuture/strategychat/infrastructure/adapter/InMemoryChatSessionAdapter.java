package com.algofuture.strategychat.infrastructure.adapter;

import com.algofuture.strategychat.application.port.out.ChatSessionPort;
import com.algofuture.strategychat.domain.model.ChatSession;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sessions in memory: enough for one instance and for trying the chat. They are lost on restart and expire after a
 * day without activity. Frozen rules that must outlive the session belong in the database (next step).
 */
@ApplicationScoped
public class InMemoryChatSessionAdapter implements ChatSessionPort {

    static final Duration EXPIRY = Duration.ofHours(24);
    static final int MAX_SESSIONS = 10_000;

    private final Map<String, ChatSession> sessions = new ConcurrentHashMap<>();

    @Override
    public Optional<ChatSession> find(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(sessions.get(id));
    }

    @Override
    public void save(ChatSession session) {
        if (sessions.size() >= MAX_SESSIONS && !sessions.containsKey(session.id())) {
            evictExpired();
        }
        sessions.put(session.id(), session);
    }

    @Scheduled(every = "1h")
    void evictExpired() {
        Instant cutoff = Instant.now().minus(EXPIRY);
        sessions.values().removeIf(s -> s.updatedAt().isBefore(cutoff));
    }
}

package com.algofuture.strategychat.application.port.out;

import com.algofuture.strategychat.domain.model.ChatSession;

import java.util.Optional;

/** Where chat sessions live between requests. The server owns the state; the browser only holds the id. */
public interface ChatSessionPort {

    Optional<ChatSession> find(String id);

    void save(ChatSession session);
}

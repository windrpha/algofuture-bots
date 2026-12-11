package com.algofuture.strategychat.infrastructure.nativeimage;

import com.algofuture.strategychat.domain.model.ChatReply;
import com.algofuture.strategychat.domain.model.Extraction;
import com.algofuture.strategychat.domain.model.Question;
import com.algofuture.strategychat.domain.model.RuleValues;
import com.algofuture.strategychat.infrastructure.rest.StrategyChatResource;
import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * Native image: Jackson writes {@link ChatReply} (returned inside a {@code Response}), reads the request bodies, and
 * reads Claude's answer into {@link Extraction}; none of that is visible to Quarkus at build time.
 */
@RegisterForReflection(targets = {
        ChatReply.class, ChatReply.State.class, Question.class, Question.Type.class, Question.Option.class,
        Extraction.class, Extraction.Change.class, Extraction.Doubt.class, RuleValues.MessageKind.class,
        StrategyChatResource.StartBody.class, StrategyChatResource.MessageBody.class,
        StrategyChatResource.AnswerBody.class})
public class StrategyChatReflectionConfig {
}

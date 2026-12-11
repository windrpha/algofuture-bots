package com.algofuture.strategychat.infrastructure.adapter;

import com.algofuture.strategychat.application.port.out.RuleExtractorPort;
import com.algofuture.strategychat.domain.model.Extraction;
import com.algofuture.strategychat.domain.model.Field;
import com.algofuture.strategychat.domain.model.Language;
import com.algofuture.strategychat.domain.model.RuleValues.MessageKind;
import com.algofuture.strategychat.domain.model.Rules;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads a trader's message with Claude. The system prompt (resource {@code strategychat/system-prompt.txt}) and the
 * output schema never change between calls, so they are served from the prompt cache; only the small envelope with
 * the language, the known fields and the new text is paid at full price. Structured output forces the {@link Extraction} shape.
 */
@ApplicationScoped
public class ClaudeRuleExtractorAdapter implements RuleExtractorPort {

    private static final Logger LOG = Logger.getLogger(ClaudeRuleExtractorAdapter.class);
    static final String SYSTEM_PROMPT = resource("/strategychat/system-prompt.txt");
    /** Haiku also thinks before answering and that counts here; the longest test answer used ~1,700 tokens. */
    private static final long MAX_TOKENS = 4000;

    private final AnthropicClient client;
    private final String model;
    private final ObjectMapper json;

    /** @param apiKey empty when ANTHROPIC_API_KEY is not set: an empty value counts as missing, hence Optional */
    public ClaudeRuleExtractorAdapter(@ConfigProperty(name = "strategychat.anthropic.api-key") Optional<String> apiKey,
                                      @ConfigProperty(name = "strategychat.model", defaultValue = "claude-haiku-5-5") String model,
                                      ObjectMapper json) {
        this.client = apiKey.filter(k -> !k.isBlank())
                .map(k -> AnthropicOkHttpClient.builder().apiKey(k).build())
                .orElse(null);
        this.model = model;
        this.json = json;
    }

    @Override
    public boolean available() {
        return client != null;
    }

    @Override
    public Optional<Extraction> extract(Rules current, String text, Language language) {
        if (client == null) {
            return Optional.empty();
        }
        try {
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("language", language.code());
            envelope.put("current_rules", current.toJson());
            envelope.put("text", text);
            MessageCreateParams params = MessageCreateParams.builder()
                    .model(model)
                    .maxTokens(MAX_TOKENS)
                    .systemOfTextBlockParams(List.of(TextBlockParam.builder()
                            .text(SYSTEM_PROMPT)
                            .cacheControl(CacheControlEphemeral.builder().build())
                            .build()))
                    .addUserMessage(json.writeValueAsString(envelope))
                    .outputConfig(OutputConfig.builder()
                            .effort(OutputConfig.Effort.LOW)
                            .format(JsonOutputFormat.builder().schema(SCHEMA).build())
                            .build())
                    .build();
            Message response = client.messages().create(params);
            var usage = response.usage();
            LOG.infof("Strategy chat: Claude %s, in %d, cache read %d, out %d, stop %s", model, usage.inputTokens(),
                    usage.cacheReadInputTokens().orElse(0L), usage.outputTokens(), response.stopReason().orElse(null));
            if (!response.stopReason().map(StopReason.END_TURN::equals).orElse(false)) {
                return Optional.empty();
            }
            Optional<String> out = response.content().stream().flatMap(b -> b.text().stream()).map(t -> t.text()).findFirst();
            return out.isEmpty() ? Optional.empty() : Optional.of(json.readValue(out.get(), Extraction.class));
        } catch (Exception e) {
            LOG.warnf("Strategy chat: Claude call failed: %s", e.toString());
            return Optional.empty();
        }
    }

    /**
     * The output schema. {@code changes} is a list of name/value pairs rather than an object with every field:
     * structured output allows at most 16 nullable and 24 optional properties, and the rules have 32 fields.
     */
    static final JsonOutputFormat.Schema SCHEMA = schema();

    private static JsonOutputFormat.Schema schema() {
        Map<String, Object> change = object(
                "field", Map.of("type", "string", "enum", Arrays.stream(Field.values()).map(Field::jsonName).toList()),
                "value", Map.of("type", "string"));
        Map<String, Object> doubt = object(
                "text", Map.of("type", "string"),
                "options", Map.of("type", "array", "items", Map.of("type", "string")));
        Map<String, Object> root = object(
                "kind", Map.of("type", "string", "enum", Arrays.stream(MessageKind.values()).map(Enum::name).toList()),
                "changes", Map.of("type", "array", "items", change),
                "doubts", Map.of("type", "array", "items", doubt),
                "unsupported", Map.of("anyOf", List.of(Map.of("type", "string"), Map.of("type", "null"))));
        JsonOutputFormat.Schema.Builder b = JsonOutputFormat.Schema.builder();
        root.forEach((k, v) -> b.putAdditionalProperty(k, JsonValue.from(v)));
        return b.build();
    }

    /** An object schema with every property required, in the order given (stable bytes keep the cache warm). */
    private static Map<String, Object> object(Object... namesAndSchemas) {
        Map<String, Object> properties = new LinkedHashMap<>();
        for (int i = 0; i < namesAndSchemas.length; i += 2) {
            properties.put((String) namesAndSchemas[i], namesAndSchemas[i + 1]);
        }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("type", "object");
        o.put("additionalProperties", false);
        o.put("required", List.copyOf(properties.keySet()));
        o.put("properties", properties);
        return o;
    }

    private static String resource(String path) {
        try (InputStream in = ClaudeRuleExtractorAdapter.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @PreDestroy
    void close() {
        if (client != null) {
            client.close();
        }
    }
}

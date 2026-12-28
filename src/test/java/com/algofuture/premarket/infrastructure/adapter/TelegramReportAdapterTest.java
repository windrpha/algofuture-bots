package com.algofuture.premarket.infrastructure.adapter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelegramReportAdapterTest {
    static final byte[] PDF = "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Test
    void withoutTokenOrChatNothingIsDelivered() {
        assertFalse(new TelegramReportAdapter(Optional.empty(), Optional.of("1")).sendDocument("r.pdf", PDF, "x"));
        assertFalse(new TelegramReportAdapter(Optional.of("t"), Optional.of(" ")).sendNotice("x"));
    }

    @Test
    void theBodyCarriesChatCaptionAndThePdf() {
        String body = new String(TelegramReportAdapter.multipart("B", "42", "hello", "r.pdf", PDF), StandardCharsets.UTF_8);
        assertTrue(body.startsWith("--B\r\nContent-Disposition: form-data; name=\"chat_id\"\r\n\r\n42\r\n"));
        assertTrue(body.contains("name=\"caption\"\r\n\r\nhello\r\n"));
        assertTrue(body.contains("name=\"document\"; filename=\"r.pdf\"\r\nContent-Type: application/pdf\r\n\r\n%PDF-1.4"));
        assertTrue(body.endsWith("\r\n--B--\r\n"));
    }

    @Test
    void longCaptionsAreCutToTelegramsLimit() {
        String cut = TelegramReportAdapter.truncate("x".repeat(2000));
        assertEquals(TelegramReportAdapter.MAX_CAPTION, cut.length());
        assertEquals("short", TelegramReportAdapter.truncate("short"));
    }

    /**
     * Sends a REAL document to the configured chat, so it only runs with the credentials in the environment:
     * {@code TELEGRAM_BOT_TOKEN=... TELEGRAM_CHAT_ID=... ./gradlew test --tests '*TelegramReportAdapterTest*'}
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "TELEGRAM_BOT_TOKEN", matches = ".+")
    @EnabledIfEnvironmentVariable(named = "TELEGRAM_CHAT_ID", matches = ".+")
    void realDocumentReachesTheChat() {
        var adapter = new TelegramReportAdapter(Optional.of(System.getenv("TELEGRAM_BOT_TOKEN")),
                Optional.of(System.getenv("TELEGRAM_CHAT_ID")));
        String now = ZonedDateTime.now(ZoneId.of("America/New_York")).toLocalTime().withNano(0) + " NY";
        assertTrue(adapter.sendDocument("delivery-test.pdf", PDF, "Premarket report delivery test (" + now + ")"),
                "Telegram did not accept the document: see the log above for the HTTP status and reason");
    }
}

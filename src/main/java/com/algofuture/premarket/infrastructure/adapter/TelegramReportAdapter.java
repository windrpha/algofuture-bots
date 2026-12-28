package com.algofuture.premarket.infrastructure.adapter;

import com.algofuture.premarket.application.port.out.ReportDeliveryPort;
import com.algofuture.premarket.domain.model.PremarketReport;
import com.algofuture.premarket.infrastructure.pdf.PdfReportRenderer;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Sends the premarket report through the Telegram Bot API: the PDF with {@code sendDocument}, notices with
 * {@code sendMessage}. Token and chat come from the environment (TELEGRAM_BOT_TOKEN / TELEGRAM_CHAT_ID), the same as
 * the signal bot's alerts, and the token is never logged. Without them nothing is sent, only logged.
 */
@ApplicationScoped
public class TelegramReportAdapter implements ReportDeliveryPort {

    private static final Logger LOG = Logger.getLogger(TelegramReportAdapter.class);
    /** Telegram's limit for a document caption. */
    static final int MAX_CAPTION = 1024;

    private final Optional<String> token;
    private final Optional<String> chatId;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public TelegramReportAdapter(@ConfigProperty(name = "telegram.bot-token") Optional<String> token,
                                 @ConfigProperty(name = "telegram.chat-id") Optional<String> chatId) {
        this.token = token.filter(t -> !t.isBlank());
        this.chatId = chatId.filter(c -> !c.isBlank());
    }

    @Override
    public boolean configured() {
        return token.isPresent() && chatId.isPresent();
    }

    @Override
    public boolean sendReport(PremarketReport report, String caption) {
        return sendDocument(PdfReportRenderer.fileName(report), PdfReportRenderer.render(report), caption);
    }

    @Override
    public boolean sendNotice(String text) {
        if (!configured()) {
            LOG.warnf("Telegram not configured, notice not sent:%n%s", text);
            return false;
        }
        String body = "chat_id=" + URLEncoder.encode(chatId.get(), StandardCharsets.UTF_8)
                + "&text=" + URLEncoder.encode(text, StandardCharsets.UTF_8);
        return post("sendMessage", "application/x-www-form-urlencoded", body.getBytes(StandardCharsets.UTF_8), text);
    }

    /** Sends {@code pdf} as a document; package-visible for the delivery test. */
    boolean sendDocument(String fileName, byte[] pdf, String caption) {
        if (!configured()) {
            LOG.warnf("Telegram not configured, report %s not sent", fileName);
            return false;
        }
        String boundary = "----premarket" + UUID.randomUUID().toString().replace("-", "");
        return post("sendDocument", "multipart/form-data; boundary=" + boundary,
                multipart(boundary, chatId.get(), truncate(caption), fileName, pdf), fileName);
    }

    static byte[] multipart(String boundary, String chatId, String caption, String fileName, byte[] pdf) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(pdf.length + 1024);
        String fields = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"chat_id\"\r\n\r\n" + chatId + "\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"caption\"\r\n\r\n" + caption + "\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"document\"; filename=\"" + fileName + "\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n";
        out.writeBytes(fields.getBytes(StandardCharsets.UTF_8));
        out.writeBytes(pdf);
        out.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    static String truncate(String caption) {
        return caption.length() <= MAX_CAPTION ? caption : caption.substring(0, MAX_CAPTION - 1) + "…";
    }

    private boolean post(String method, String contentType, byte[] body, String what) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot" + token.get() + "/" + method))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                LOG.errorf("Telegram rejected %s (HTTP %d): %s", what, response.statusCode(), response.body());
                return false;
            }
            LOG.infof("Telegram %s sent: %s", method, what);
            return true;
        } catch (java.io.IOException e) {
            LOG.errorf("Telegram unreachable, %s not sent: %s", what, e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return false;
    }
}

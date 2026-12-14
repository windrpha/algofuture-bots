package com.algofuture.premarket.infrastructure.rest;

import com.algofuture.premarket.application.service.PremarketReportService;
import com.algofuture.premarket.application.service.PremarketStatsService;
import com.algofuture.premarket.domain.model.NewsType;
import com.algofuture.premarket.domain.model.PremarketReport;
import com.algofuture.premarket.domain.model.PremarketReport.NewsEvent;
import com.algofuture.premarket.infrastructure.pdf.PdfReportRenderer;
import com.algofuture.shared.infrastructure.rest.CorsHelper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/**
 * The premarket report for NQ and ES: statistical context for the New York session (not a signal, never places
 * orders).
 * <pre>
 * POST /bots/premarket-report
 *   {"date": "2025-10-24",
 *    "news": [{"type": "CPI", "time": "08:30", "description": "September CPI"}],    news is optional
 *    "asOf": "10:30"}                                                                 optional, New York time
 *   → 200 application/pdf
 * </pre>
 * With {@code asOf} (09:31-16:00) the zones are updated to that time of the New York session: reached ones show when,
 * the others the chance of being reached between then and 16:00.
 * <pre>
 * </pre>
 * The body is read as JSON whatever Content-Type the client sends (curl without -H, Postman "Text"), so a missing
 * header never ends in 415. Errors: {"error": "..."} with 400 (bad input), 404 (no data that day), 422 (day cannot be
 * reported), 503 (statistics off or loading).
 */
@Path("/premarket-report")
public class PremarketReportResource {
    static final MediaType PDF = MediaType.valueOf("application/pdf");

    /** One news item: type (CPI, NFP, FOMC, OTHER), optional time (HH:mm) and description. */
    public record NewsBody(String type, String time, String description) {
    }

    public record ReportBody(String date, List<NewsBody> news, String asOf) {
    }

    private final PremarketReportService reports;
    private final ObjectMapper json;

    public PremarketReportResource(PremarketReportService reports, ObjectMapper json) {
        this.reports = reports;
        this.json = json;
    }

    @POST
    @Consumes(MediaType.WILDCARD)
    public Response report(String raw) {
        try {
            ReportBody body = body(raw);
            LocalDate date = date(body.date());
            PremarketReport report = reports.report(date, news(date, body.news()), asOf(body.asOf()));
            return CorsHelper.apply(Response.ok(PdfReportRenderer.render(report), PDF)
                    .header("Content-Disposition", "inline; filename=\"" + PdfReportRenderer.fileName(report) + "\"")).build();
        } catch (IllegalArgumentException e) {
            return error(400, e.getMessage());
        } catch (PremarketReportService.UnavailableException e) {
            return error(e.status(), e.getMessage());
        } catch (PremarketStatsService.NotReadyException e) {
            return error(503, switch (e.state()) {
                case LOADING -> "The statistics are still loading after 30 seconds; try again shortly.";
                case FAILED -> "The statistics could not be loaded; see the log.";
                default -> "The premarket report is off: no history files on this machine (premarket.data-dir) "
                        + "or premarket.enabled=false.";
            });
        }
    }

    /** Browser preflight for the JSON POST. */
    @OPTIONS
    public Response preflight() {
        return CorsHelper.apply(Response.ok()).build();
    }

    private ReportBody body(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Missing JSON body, for example {\"date\": \"2025-10-24\"}");
        }
        try {
            return json.readValue(raw, ReportBody.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("The body is not valid JSON: " + e.getOriginalMessage());
        }
    }

    static LocalDate date(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Missing date (yyyy-MM-dd)");
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid date: " + value + " (use yyyy-MM-dd)");
        }
    }

    /** "HH:mm" New York time inside the session, after its first minute; null when not sent. */
    static LocalTime asOf(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        LocalTime t;
        try {
            t = LocalTime.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid asOf: " + value + " (use HH:mm, New York time)");
        }
        if (!t.isAfter(LocalTime.of(9, 30)) || t.isAfter(LocalTime.of(16, 0)) || t.getSecond() != 0) {
            throw new IllegalArgumentException("asOf must be a New York time from 09:31 to 16:00, got " + value);
        }
        return t;
    }

    static List<NewsEvent> news(LocalDate date, List<NewsBody> news) {
        if (news == null) {
            return List.of();
        }
        news.forEach(n -> NewsType.parse(n.type()));   // rejects unknown types before any work
        return news.stream().map(n -> new NewsEvent(date, n.type(), n.time(), n.description())).toList();
    }

    private static Response error(int status, String message) {
        return CorsHelper.apply(Response.status(status).type(MediaType.APPLICATION_JSON_TYPE)
                .entity(Map.of("error", message))).build();
    }
}

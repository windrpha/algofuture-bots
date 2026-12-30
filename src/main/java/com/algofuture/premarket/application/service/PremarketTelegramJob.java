package com.algofuture.premarket.application.service;

import com.algofuture.premarket.application.port.out.ReportDeliveryPort;
import com.algofuture.premarket.domain.model.PremarketReport;
import com.algofuture.premarket.domain.model.Session;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sends the premarket report to Telegram on its own: the report with the bars so far before the open
 * ({@code premarket.telegram.report-cron}, 09:01 and 09:29 by default; it cannot be built before the pre-New York data
 * reaches 09:00) and the report updated to the time of the session during New York
 * ({@code premarket.telegram.update-cron}, the minute the job wakes up in becomes {@code asOf}). Both crons are New York
 * time; "off" disables a job.
 * <p>
 * Days without data (weekends, holidays) are skipped quietly. A report that cannot be built is retried a few times,
 * because the feed writes each minute a few seconds after it closes; if it still fails, one notice per day and kind
 * says why, so a short session does not send the same notice every hour.
 */
@ApplicationScoped
public class PremarketTelegramJob {

    private static final Logger LOG = Logger.getLogger(PremarketTelegramJob.class);
    static final int ATTEMPTS = 3;
    static final Duration RETRY_DELAY = Duration.ofSeconds(20);
    static final String DISCLAIMER = "Statistical context, not a trading signal or investment advice.";
    /** The trader reads the times in Central time as well. */
    static final ZoneId CENTRAL = ZoneId.of("America/Chicago");

    /** The report of a date, as of 09:29 ({@code asOf} null) or updated to a time of the session. */
    interface ReportSource {
        PremarketReport report(LocalDate date, LocalTime asOf);
    }

    enum Result { SENT, NOT_SENT, SKIPPED, NOT_CONFIGURED }

    private final ReportSource reports;
    private final ReportDeliveryPort delivery;
    private final Clock clock;
    private final Duration retryDelay;
    /** "date kind" of the notices already sent, so each failure is announced once a day. */
    private final Set<String> noticesSent = new HashSet<>();

    @Inject
    public PremarketTelegramJob(PremarketReportService reports, ReportDeliveryPort delivery) {
        this((date, asOf) -> reports.report(date, List.of(), asOf), delivery, Clock.systemUTC(), RETRY_DELAY);
    }

    PremarketTelegramJob(ReportSource reports, ReportDeliveryPort delivery, Clock clock, Duration retryDelay) {
        this.reports = reports;
        this.delivery = delivery;
        this.clock = clock;
        this.retryDelay = retryDelay;
    }

    @Scheduled(identity = "premarket-telegram-report", cron = "${premarket.telegram.report-cron:off}",
            timeZone = "America/New_York", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void beforeTheOpen() {
        send(now().toLocalDate(), null);
    }

    @Scheduled(identity = "premarket-telegram-update", cron = "${premarket.telegram.update-cron:off}",
            timeZone = "America/New_York", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void duringTheSession() {
        ZonedDateTime now = now();
        LocalTime asOf = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        if (!asOf.isAfter(Session.NEW_YORK.start()) || asOf.isAfter(LocalTime.of(16, 0))) {
            LOG.warnf("Premarket update skipped: %s is outside 09:31-16:00 New York (check premarket.telegram.update-cron)", asOf);
            return;
        }
        send(now.toLocalDate(), asOf);
    }

    /** Builds and sends one report; package-visible so tests can drive it. */
    synchronized Result send(LocalDate date, LocalTime asOf) {
        if (!delivery.configured()) {
            LOG.warnf("Premarket report %s %s not sent: Telegram is not configured", date, when(asOf));
            return Result.NOT_CONFIGURED;
        }
        String reason = null;
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                PremarketReport report = reports.report(date, asOf);
                return delivery.sendReport(report, caption(report, date, asOf)) ? Result.SENT : Result.NOT_SENT;
            } catch (PremarketReportService.UnavailableException e) {
                if (e.status() == 404) {
                    LOG.infof("Premarket report %s %s skipped: %s", date, when(asOf), e.getMessage());
                    return Result.SKIPPED;
                }
                reason = e.getMessage();
            } catch (PremarketStatsService.NotReadyException e) {
                reason = "the statistics are " + e.state().name().toLowerCase(java.util.Locale.ROOT) + ".";
            } catch (RuntimeException e) {
                LOG.errorf(e, "Premarket report %s %s failed", date, when(asOf));
                reason = "unexpected error (" + e.getClass().getSimpleName() + "), see the log.";
            }
            if (attempt < ATTEMPTS && !pause()) {
                break;
            }
        }
        LOG.warnf("Premarket report %s %s not sent: %s", date, when(asOf), reason);
        if (noticesSent.add(date + " " + (asOf == null ? "report" : "update"))) {
            delivery.sendNotice("Premarket report " + date + " " + when(asOf) + " could not be built: " + reason);
        }
        return Result.NOT_SENT;
    }

    /** Before the open the time is the report's own (its last price), which depends on when the job ran. */
    static String caption(PremarketReport report, LocalDate date, LocalTime asOf) {
        LocalTime at = asOf;
        String what = "zones updated to";
        if (asOf == null) {
            what = "premarket as of";
            at = report.instruments().isEmpty() ? null : LocalTime.parse(report.instruments().get(0).referenceTime());
        }
        String time = at == null ? "" : " · " + what + " " + at + " New York ("
                + date.atTime(at).atZone(Session.ZONE).withZoneSameInstant(CENTRAL).toLocalTime() + " CT)";
        return "Premarket report " + date + time + "\n" + DISCLAIMER;
    }

    private static String when(LocalTime asOf) {
        return asOf == null ? "before the open" : "updated to " + asOf + " New York";
    }

    private boolean pause() {
        try {
            Thread.sleep(retryDelay.toMillis());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private ZonedDateTime now() {
        return ZonedDateTime.now(clock.withZone(Session.ZONE));
    }
}

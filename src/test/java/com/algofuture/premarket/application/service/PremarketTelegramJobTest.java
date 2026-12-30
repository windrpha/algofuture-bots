package com.algofuture.premarket.application.service;

import com.algofuture.premarket.application.port.out.ReportDeliveryPort;
import com.algofuture.premarket.application.service.PremarketTelegramJob.Result;
import com.algofuture.premarket.domain.model.PremarketReport;
import com.algofuture.premarket.domain.model.Report;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PremarketTelegramJobTest {
    static final LocalDate DAY = LocalDate.of(2026, 12, 28);
    static final ZoneId NY = ZoneId.of("America/New_York");

    /** Records what would go to Telegram. */
    static class FakeDelivery implements ReportDeliveryPort {
        boolean configured = true;
        final List<String> captions = new ArrayList<>();
        final List<String> notices = new ArrayList<>();

        @Override
        public boolean configured() {
            return configured;
        }

        @Override
        public boolean sendReport(PremarketReport report, String caption) {
            captions.add(caption);
            return true;
        }

        @Override
        public boolean sendNotice(String text) {
            notices.add(text);
            return true;
        }
    }

    static PremarketReport report(LocalDate date) {
        return report(date, "09:28");
    }

    /** A report whose last price before New York is at {@code referenceTime}; nothing else is filled in. */
    static PremarketReport report(LocalDate date, String referenceTime) {
        Report nq = new Report("NQ", date, 0, referenceTime, 0, List.of(), null, null, null, List.of(), null, null, null,
                null, List.of(), null, List.of(), List.of(), null, null, null);
        return new PremarketReport(date, null, null, List.of(nq), null, null, List.of(), List.of(), null, List.of());
    }

    static PremarketTelegramJob job(PremarketTelegramJob.ReportSource source, FakeDelivery delivery, String nyTime) {
        Clock clock = Clock.fixed(ZonedDateTime.of(DAY, LocalTime.parse(nyTime), NY).toInstant(), NY);
        return new PremarketTelegramJob(source, delivery, clock, Duration.ZERO);
    }

    @Test
    void beforeTheOpenSendsTodaysReportAsOf0929() {
        FakeDelivery delivery = new FakeDelivery();
        List<LocalTime> asked = new ArrayList<>();
        job((date, asOf) -> {
            asked.add(asOf);
            return report(date);
        }, delivery, "09:29:30").beforeTheOpen();
        assertEquals(java.util.Collections.singletonList(null), asked);
        assertEquals(List.of("Premarket report 2026-12-28 · premarket as of 09:28 New York (08:28 CT)\n"
                + PremarketTelegramJob.DISCLAIMER), delivery.captions);
    }

    @Test
    void theFirstPremarketReportShowsItsOwnTime() {
        assertEquals("Premarket report 2026-12-28 · premarket as of 09:00 New York (08:00 CT)\n" + PremarketTelegramJob.DISCLAIMER,
                PremarketTelegramJob.caption(report(DAY, "09:00"), DAY, null));
    }

    @Test
    void duringTheSessionUpdatesToTheMinuteItWakesUpIn() {
        FakeDelivery delivery = new FakeDelivery();
        List<LocalTime> asked = new ArrayList<>();
        job((date, asOf) -> {
            asked.add(asOf);
            return report(date);
        }, delivery, "10:00:45").duringTheSession();
        assertEquals(List.of(LocalTime.of(10, 0)), asked);
        assertTrue(delivery.captions.get(0).contains("zones updated to 10:00 New York (09:00 CT)"));
    }

    @Test
    void outsideTheSessionNothingIsAsked() {
        FakeDelivery delivery = new FakeDelivery();
        job((date, asOf) -> {
            throw new AssertionError("should not build a report");
        }, delivery, "16:01:00").duringTheSession();
        assertTrue(delivery.captions.isEmpty() && delivery.notices.isEmpty());
    }

    @Test
    void holidaysAreSkippedQuietly() {
        FakeDelivery delivery = new FakeDelivery();
        Result result = job((date, asOf) -> {
            throw new PremarketReportService.UnavailableException(404, "No data");
        }, delivery, "09:29:30").send(DAY, null);
        assertEquals(Result.SKIPPED, result);
        assertTrue(delivery.captions.isEmpty() && delivery.notices.isEmpty());
    }

    @Test
    void aLateMinuteIsRetriedBeforeGivingUp() {
        FakeDelivery delivery = new FakeDelivery();
        int[] calls = {0};
        Result result = job((date, asOf) -> {
            if (++calls[0] < PremarketTelegramJob.ATTEMPTS) {
                throw new PremarketReportService.UnavailableException(422, "the data has bars up to 09:58");
            }
            return report(date);
        }, delivery, "10:00:45").send(DAY, LocalTime.of(10, 0));
        assertEquals(Result.SENT, result);
        assertEquals(PremarketTelegramJob.ATTEMPTS, calls[0]);
        assertTrue(delivery.notices.isEmpty());
    }

    @Test
    void aFailureIsAnnouncedOnceADayPerKind() {
        FakeDelivery delivery = new FakeDelivery();
        PremarketTelegramJob job = job((date, asOf) -> {
            throw new PremarketReportService.UnavailableException(422, "the data has bars up to 12:59");
        }, delivery, "14:00:45");
        assertEquals(Result.NOT_SENT, job.send(DAY, LocalTime.of(14, 0)));
        assertEquals(Result.NOT_SENT, job.send(DAY, LocalTime.of(15, 0)));
        assertEquals(Result.NOT_SENT, job.send(DAY, null));
        assertEquals(2, delivery.notices.size());
        assertEquals("Premarket report 2026-12-28 updated to 14:00 New York could not be built: the data has bars up to 12:59",
                delivery.notices.get(0));
    }

    @Test
    void withoutTelegramNothingIsBuilt() {
        FakeDelivery delivery = new FakeDelivery();
        delivery.configured = false;
        Result result = job((date, asOf) -> {
            throw new AssertionError("should not build a report");
        }, delivery, "09:29:30").send(DAY, null);
        assertEquals(Result.NOT_CONFIGURED, result);
    }
}

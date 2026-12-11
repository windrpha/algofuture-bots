package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.MarketSeries;
import com.algofuture.premarket.domain.model.Session;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionTest {

    @Test
    void sessionBoundariesAreStartInclusiveEndExclusive() {
        assertEquals(Optional.of(Session.ASIA), Session.of(LocalTime.of(18, 0)));
        assertEquals(Optional.of(Session.ASIA), Session.of(LocalTime.of(0, 0)));
        assertEquals(Optional.of(Session.ASIA), Session.of(LocalTime.of(2, 59)));
        assertEquals(Optional.of(Session.LONDON), Session.of(LocalTime.of(3, 0)));
        assertEquals(Optional.of(Session.LONDON), Session.of(LocalTime.of(7, 59)));
        assertEquals(Optional.of(Session.PREMARKET), Session.of(LocalTime.of(8, 0)));
        assertEquals(Optional.of(Session.PREMARKET), Session.of(LocalTime.of(9, 29)));
        assertEquals(Optional.of(Session.NEW_YORK), Session.of(LocalTime.of(9, 30)));
        assertEquals(Optional.of(Session.NEW_YORK), Session.of(LocalTime.of(15, 59)));
        assertEquals(Optional.empty(), Session.of(LocalTime.of(16, 0)));
        assertEquals(Optional.empty(), Session.of(LocalTime.of(17, 59)));
    }

    @Test
    void beforeNewYorkIsAsiaLondonAndPremarket() {
        assertTrue(Session.isBeforeNewYork(LocalTime.of(18, 0)));
        assertTrue(Session.isBeforeNewYork(LocalTime.of(9, 29)));
        assertFalse(Session.isBeforeNewYork(LocalTime.of(9, 30)));
        assertFalse(Session.isBeforeNewYork(LocalTime.of(16, 30)));
    }

    @Test
    void barsFromSixPmBelongToTheNextTradingDate() {
        assertEquals(LocalDate.of(2025, 11, 12), Session.tradingDate(LocalDateTime.of(2025, 11, 12, 17, 59)));
        assertEquals(LocalDate.of(2025, 11, 13), Session.tradingDate(LocalDateTime.of(2025, 11, 12, 18, 0)));
        // Sunday evening opens Monday
        assertEquals(LocalDate.of(2025, 11, 10), Session.tradingDate(LocalDateTime.of(2025, 11, 9, 18, 0)));
    }

    @Test
    void minuteIndexes() {
        assertEquals(0, Session.newYorkMinute(LocalTime.of(9, 30)));
        assertEquals(389, Session.newYorkMinute(LocalTime.of(15, 59)));
        assertEquals(-1, Session.newYorkMinute(LocalTime.of(16, 0)));
        assertEquals(0, Session.beforeNewYorkMinute(LocalTime.of(18, 0)));
        assertEquals(360, Session.beforeNewYorkMinute(LocalTime.of(0, 0)));
        assertEquals(929, Session.beforeNewYorkMinute(LocalTime.of(9, 29)));
        assertEquals(-1, Session.beforeNewYorkMinute(LocalTime.of(9, 30)));
        assertEquals("09:30", Session.newYorkTime(0));
        assertEquals("09:29", Session.beforeNewYorkTime(929));
    }

    @Test
    void utcBarsAreConvertedWithDaylightSavingTime() {
        // 2024-03-10 is the first day of daylight saving time: 18:00 New York is 22:00 UTC that Sunday,
        // while in winter (2024-01-07) it is 23:00 UTC
        long summerOpen = Instant.parse("2024-03-10T22:00:00Z").getEpochSecond() / 60;
        long summerNewYork = Instant.parse("2024-03-11T13:30:00Z").getEpochSecond() / 60;
        long winterOpen = Instant.parse("2024-01-07T23:00:00Z").getEpochSecond() / 60;
        long winterNewYork = Instant.parse("2024-01-08T14:30:00Z").getEpochSecond() / 60;
        MarketSeries series = MarketSeries.builder()
                .add(winterOpen, 100, 101, 99, 100, 0)
                .add(winterNewYork, 100, 101, 99, 100, 0)
                .add(summerOpen, 200, 201, 199, 200, 0)
                .add(summerNewYork, 200, 201, 199, 200, 0)
                .build();

        TreeMap<LocalDate, DayBuilder.DayBars> days = DayBuilder.collect(series);

        DayBuilder.DayBars winter = days.get(LocalDate.of(2024, 1, 8));
        assertEquals(0, winter.firstBefore);
        assertEquals(0, winter.firstNewYork);
        DayBuilder.DayBars summer = days.get(LocalDate.of(2024, 3, 11));
        assertEquals(0, summer.firstBefore);
        assertEquals(0, summer.firstNewYork);
        assertEquals(2, days.size());
    }
}

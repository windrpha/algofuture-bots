package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.DayRecord.Exclusion;
import com.algofuture.premarket.domain.model.DayRecord.LevelOutcome;
import com.algofuture.premarket.domain.model.DayRecord.OpenPosition;
import com.algofuture.premarket.domain.model.DayRecord.Reaction;
import com.algofuture.premarket.domain.model.DayRecord.Side;
import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.Instrument;
import com.algofuture.premarket.domain.model.LevelName;
import com.algofuture.premarket.domain.model.MarketSeries;
import com.algofuture.premarket.domain.model.NewsType;
import com.algofuture.premarket.domain.model.Session;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Synthetic days at a flat price of 100 with a few spikes placed at known times, so every level has one right
 * answer. Bars are stored roll-adjusted (placed price + 2, adjustment 2), so the contract prices read back through
 * {@link DayRecord#contractPrice} must equal the prices placed below.
 */
class LevelsTest {
    static final double ADJUSTMENT = 2;
    static final LocalDate REPORT_DAY = LocalDate.of(2024, 1, 10);   // Wednesday

    private final TreeMap<LocalDateTime, double[]> bars = new TreeMap<>();

    @Test
    void levelsBeforeNewYork() {
        Map<LevelName, Double> levels = contractLevels(buildReportDay(Set.of()));

        assertEquals(106, levels.get(LevelName.BEFORE_NY_HIGH));
        assertEquals(97, levels.get(LevelName.BEFORE_NY_LOW));
        assertEquals(105, levels.get(LevelName.ASIA_HIGH));
        assertEquals(100, levels.get(LevelName.ASIA_LOW));
        assertEquals(100, levels.get(LevelName.LONDON_HIGH));
        assertEquals(97, levels.get(LevelName.LONDON_LOW));
        assertEquals(106, levels.get(LevelName.PREMARKET_HIGH));
        assertEquals(100, levels.get(LevelName.PREMARKET_LOW));
    }

    @Test
    void previousDayWeekAndMonthLevels() {
        Map<LevelName, Double> levels = contractLevels(buildReportDay(Set.of()));

        assertEquals(110, levels.get(LevelName.PREVIOUS_DAY_HIGH));
        assertEquals(90, levels.get(LevelName.PREVIOUS_DAY_LOW));
        assertEquals(101, levels.get(LevelName.PREVIOUS_DAY_CLOSE));
        assertEquals(120, levels.get(LevelName.WEEK_HIGH));          // Monday's spike
        assertEquals(90, levels.get(LevelName.WEEK_LOW));            // Tuesday's low
        assertEquals(130, levels.get(LevelName.PREVIOUS_WEEK_HIGH));
        assertEquals(70, levels.get(LevelName.PREVIOUS_WEEK_LOW));
        assertEquals(130, levels.get(LevelName.MONTH_HIGH));
        assertEquals(70, levels.get(LevelName.MONTH_LOW));
        assertEquals(140, levels.get(LevelName.PREVIOUS_MONTH_HIGH));
        assertEquals(60, levels.get(LevelName.PREVIOUS_MONTH_LOW));
    }

    @Test
    void referencePriceConditionsAndContractPrices() {
        DayRecord day = buildReportDay(Set.of());

        assertEquals(104 + ADJUSTMENT, day.refPrice());
        assertEquals(104, day.contractPrice(day.refPrice()));
        assertEquals("09:29", day.refTime());
        // gap: (104 - 101) / previous close 101
        assertEquals(3.0 / 101 * 100, day.conditions().gapPct(), 1e-9);
        assertEquals(DayRecord.GapType.UP, day.conditions().gapType());
        assertEquals(OpenPosition.UPPER_HALF, day.conditions().openPosition());
        assertEquals(9, day.conditions().beforeNyRange());
        assertEquals(NewsType.CPI, day.conditions().news());
        // a week of history is not enough for the ADR and the 60-day range percentile
        assertEquals(Exclusion.NOT_ENOUGH_HISTORY, day.exclusion());
        assertNull(day.adr());
    }

    @Test
    void aDataHoleBeforeTheDayMeansNoReliablePreviousSession() {
        // Tuesday missing from the data: the last session found (Monday) is not really the previous one
        DayRecord day = buildReportDay(Set.of(LocalDate.of(2024, 1, 9)), true);
        assertEquals(Exclusion.MISSING_PREVIOUS_SESSION, day.exclusion());
    }

    @Test
    void touchThenContinue() {
        double[] high = {101, 102, 110, 111, 113, 113};
        double[] low = {100, 101, 108, 109, 111, 111};
        LevelOutcome o = DayBuilder.levelOutcome(110, 100, high, low, 2);
        assertEquals(new LevelOutcome(Side.ABOVE, 2, Reaction.CONTINUED), o);
    }

    @Test
    void touchThenRevert() {
        double[] high = {101, 110, 109, 108};
        double[] low = {100, 105, 107, 107};
        // the touch minute's own low (105) does not count: inside it the order is unknown
        LevelOutcome o = DayBuilder.levelOutcome(110, 100, high, low, 2);
        assertEquals(new LevelOutcome(Side.ABOVE, 1, Reaction.REVERTED), o);
    }

    @Test
    void levelBelowNeverTouched() {
        double[] high = {101, 102};
        double[] low = {99, 98};
        LevelOutcome o = DayBuilder.levelOutcome(95, 100, high, low, 2);
        assertEquals(new LevelOutcome(Side.BELOW, -1, null), o);
    }

    private DayRecord buildReportDay(Set<LocalDate> holes) {
        return buildReportDay(holes, false);
    }

    private DayRecord buildReportDay(Set<LocalDate> holes, boolean skipTuesday) {
        // previous month: Friday 2023-12-29
        flatDay(LocalDate.of(2023, 12, 29));
        spike(LocalDateTime.of(2023, 12, 29, 10, 0), 140, 100);
        spike(LocalDateTime.of(2023, 12, 29, 11, 0), 100, 60);
        // previous week: 2024-01-02 to 2024-01-05
        for (int d = 2; d <= 5; d++) {
            flatDay(LocalDate.of(2024, 1, d));
        }
        spike(LocalDateTime.of(2024, 1, 4, 11, 0), 130, 100);
        spike(LocalDateTime.of(2024, 1, 5, 12, 0), 100, 70);
        // this week: Monday spike 120; Tuesday high 110, low 90, close 101
        flatDay(LocalDate.of(2024, 1, 8));
        spike(LocalDateTime.of(2024, 1, 8, 10, 0), 120, 100);
        if (!skipTuesday) {
            flatDay(LocalDate.of(2024, 1, 9));
            spike(LocalDateTime.of(2024, 1, 9, 10, 0), 110, 100);
            spike(LocalDateTime.of(2024, 1, 9, 14, 0), 100, 90);
            bars.put(LocalDateTime.of(2024, 1, 9, 15, 59), new double[]{101, 101, 101, 101});
        }
        // report day: Asia high 105, London low 97, premarket high 106, last price 104
        flatDay(REPORT_DAY);
        spike(LocalDateTime.of(2024, 1, 9, 20, 0), 105, 100);
        spike(LocalDateTime.of(2024, 1, 10, 4, 0), 100, 97);
        spike(LocalDateTime.of(2024, 1, 10, 8, 30), 106, 100);
        bars.put(LocalDateTime.of(2024, 1, 10, 9, 29), new double[]{104, 104, 104, 104});

        MarketSeries.Builder series = MarketSeries.builder();
        bars.forEach((ny, p) -> series.add(ny.atZone(Session.ZONE).toEpochSecond() / 60,
                p[0] + ADJUSTMENT, p[1] + ADJUSTMENT, p[2] + ADJUSTMENT, p[3] + ADJUSTMENT, ADJUSTMENT));
        DayBuilder builder = new DayBuilder(date -> date.equals(REPORT_DAY) ? NewsType.CPI : NewsType.NONE, holes);
        List<DayRecord> days = builder.build(Map.of(Instrument.NQ, series.build())).get(Instrument.NQ);
        DayRecord day = days.stream().filter(d -> d.date().equals(REPORT_DAY)).findFirst().orElseThrow();
        return day;
    }

    /** Every minute from 18:00 the evening before to 15:59, flat at 100 (Monday's evening is Sunday). */
    private void flatDay(LocalDate date) {
        for (LocalDateTime t = date.minusDays(1).atTime(18, 0); t.isBefore(date.atTime(16, 0)); t = t.plusMinutes(1)) {
            if (Session.of(t.toLocalTime()).isPresent()) {
                bars.put(t, new double[]{100, 100, 100, 100});
            }
        }
    }

    private void spike(LocalDateTime t, double high, double low) {
        bars.put(t, new double[]{100, high, low, 100});
    }

    private static Map<LevelName, Double> contractLevels(DayRecord d) {
        Map<LevelName, Double> levels = new TreeMap<>();
        d.levels().forEach((k, v) -> levels.put(k, d.contractPrice(v)));
        return levels;
    }
}

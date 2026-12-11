package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.Instrument;
import com.algofuture.premarket.domain.model.LevelName;
import com.algofuture.premarket.domain.model.NewsType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionSizeTest {

    @Test
    void shareCountsValuesAtOrAboveTheThreshold() {
        double[] sorted = {0.1, 0.2, 0.2, 0.5, 0.9};
        assertEquals(1.0, SessionSize.share(sorted, 0.0));
        assertEquals(0.8, SessionSize.share(sorted, 0.2));
        assertEquals(0.4, SessionSize.share(sorted, 0.3));
        assertEquals(0.0, SessionSize.share(sorted, 1.0));
    }

    @Test
    void solvesALinearSystem() {
        double[][] a = {{2, 1}, {1, 3}};
        double[] b = {5, 10};
        assertArrayEquals(new double[]{1, 3}, SessionSize.solve(a, b), 1e-9);
    }

    @Test
    void aFartherZoneIsNeverLikelier() {
        SessionSize.Model model = new SessionSize.Model(new double[12], new double[]{0.1, 0.2, 0.3, 0.4, 0.5},
                new double[]{0.1, 0.2, 0.3, 0.4, 0.5}, 0.9);
        double previous = 1;
        for (double d = 0; d <= 100; d += 5) {
            double p = model.touch(true, d, 200);
            assertTrue(p <= previous);
            previous = p;
        }
        assertEquals(0.6, model.touch(true, 60, 200));      // 60 / 200 = 0.3: three of five reached it
    }

    @Test
    void theFitFindsASessionRangeThatFollowsTheAverageRange() {
        // synthetic days whose New York range is exactly 1.5 x their 20-day average range: the forecast must follow
        List<DayRecord> days = new ArrayList<>();
        LocalDate date = LocalDate.of(2015, 1, 5);
        for (int i = 0; i < 600; i++) {
            double adr = 50 + (i % 37) * 3;
            double preRange = 20 + (i % 11) * 4;
            days.add(day(date.plusDays(i), adr, preRange, 1.5 * adr));
        }
        SessionSize.Model model = SessionSize.fit(days);
        DayRecord probe = day(LocalDate.of(2017, 6, 1), 120, 40, 0);
        assertEquals(180, model.forecast(probe), 0.5);
    }

    @Test
    void theRangeQuantileHoldsBothSidesOnEightyPercentOfTheDays() {
        // ten days; up and down excursions independent-looking: the range must hold at least 8 whole days
        double[] up = {0.1, 0.5, 0.2, 0.9, 0.3, 0.4, 0.6, 0.7, 0.8, 1.0};
        double[] down = {0.9, 0.1, 0.8, 0.2, 0.7, 0.3, 0.6, 0.4, 0.5, 1.0};
        double[] su = up.clone();
        double[] sd = down.clone();
        java.util.Arrays.sort(su);
        java.util.Arrays.sort(sd);
        double q = SessionSize.rangeQ(up, down, su, sd);
        double u = su[(int) Math.min(9, Math.floor(q * 10))];
        double d = sd[(int) Math.min(9, Math.floor(q * 10))];
        int inside = 0;
        for (int k = 0; k < 10; k++) {
            inside += up[k] <= u && down[k] <= d ? 1 : 0;
        }
        assertTrue(inside >= 8);
        assertTrue(q > 0.8, "each side alone must be wider than 80%");
    }

    private static DayRecord day(LocalDate date, double adr, double beforeNyRange, double nyRange) {
        double ref = 1000;
        Map<LevelName, Double> levels = new EnumMap<>(LevelName.class);
        levels.put(LevelName.PREVIOUS_DAY_HIGH, ref + adr / 2);
        levels.put(LevelName.PREVIOUS_DAY_LOW, ref - adr / 2);
        levels.put(LevelName.PREVIOUS_DAY_CLOSE, ref);
        DayRecord.Conditions c = new DayRecord.Conditions(0, DayRecord.GapType.FLAT, beforeNyRange, 50.0,
                DayRecord.RangeGroup.MIDDLE, DayRecord.OpenPosition.UPPER_HALF, 0.0, DayRecord.StrengthGroup.EVEN, NewsType.NONE);
        DayRecord.Outcome o = new DayRecord.Outcome(ref, ref + nyRange * 0.6, ref - nyRange * 0.4, ref, 0, 0, Map.of(), new float[0]);
        return new DayRecord(Instrument.NQ, date, null, 0, ref, "09:29", adr, levels, c, o, new float[0]);
    }
}

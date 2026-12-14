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
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntradayTouchTest {

    @Test
    void theLogisticRegressionFindsKnownWeights() {
        // y = 1 with probability 1 / (1 + exp(-(0.5 - 2 x))): the fit must come back near (0.5, -2)
        Random random = new Random(3);
        List<double[]> xs = new ArrayList<>();
        List<Boolean> ys = new ArrayList<>();
        for (int i = 0; i < 40000; i++) {
            double x = random.nextGaussian();
            double[] row = new double[IntradayTouch.FEATURES];
            row[0] = 1;
            row[1] = x;
            xs.add(row);
            ys.add(random.nextDouble() < 1 / (1 + Math.exp(-(0.5 - 2 * x))));
        }
        double[] beta = IntradayTouch.logistic(xs, ys);
        assertEquals(0.5, beta[0], 0.06);
        assertEquals(-2, beta[1], 0.08);
    }

    @Test
    void zonesFollowTheReportRule() {
        Map<LevelName, Double> levels = new EnumMap<>(LevelName.class);
        levels.put(LevelName.BEFORE_NY_HIGH, 1050.0);
        levels.put(LevelName.WEEK_HIGH, 1050.0);              // same price: one zone, the first name
        levels.put(LevelName.ASIA_HIGH, 1020.0);              // hidden
        levels.put(LevelName.PREVIOUS_DAY_CLOSE, 990.0);      // hidden
        levels.put(LevelName.PREVIOUS_DAY_LOW, 900.0);
        levels.put(LevelName.MONTH_LOW, 700.0);               // beyond 1.2 average ranges
        Map<Double, LevelName> zones = IntradayTouch.zones(levels, 1000, 200);
        assertEquals(Map.of(1050.0, LevelName.BEFORE_NY_HIGH, 900.0, LevelName.PREVIOUS_DAY_LOW), zones);
    }

    @Test
    void aZoneFartherFromThePriceIsLessLikelyAndLessTimeLeftMakesItLessLikely() {
        IntradayTouch model = IntradayTouch.fit(days(), SessionSize.fit(days()));
        IntradayTouch.State tenAm = new IntradayTouch.State(1000, 1000, 1010, 990, 100, 30);
        IntradayTouch.State twoPm = new IntradayTouch.State(1000, 1000, 1010, 990, 100, 270);
        assertTrue(model.probability(tenAm, 1020) > model.probability(tenAm, 1080));
        assertTrue(model.probability(tenAm, 1040) > model.probability(twoPm, 1040));
        double p = model.probability(tenAm, 1030);
        assertTrue(p > 0 && p < 1);
    }

    /** 600 sessions of a random walk around 1000 with levels 30 and 60 points away, their touch minutes from the walk. */
    private static List<DayRecord> days() {
        Random random = new Random(11);
        List<DayRecord> out = new ArrayList<>();
        LocalDate date = LocalDate.of(2015, 1, 5);
        for (int k = 0; k < 600; k++) {
            double ref = 1000;
            float[] path = new float[390];
            double price = 0;
            double high = 0;
            double low = 0;
            Map<LevelName, Double> levels = new EnumMap<>(LevelName.class);
            levels.put(LevelName.PREVIOUS_DAY_HIGH, ref + 30);
            levels.put(LevelName.PREVIOUS_DAY_LOW, ref - 30);
            levels.put(LevelName.WEEK_HIGH, ref + 60);
            levels.put(LevelName.WEEK_LOW, ref - 60);
            levels.put(LevelName.PREVIOUS_DAY_CLOSE, ref);
            Map<LevelName, DayRecord.LevelOutcome> outcomes = new EnumMap<>(LevelName.class);
            int[] touch = {-1, -1, -1, -1};
            double[] at = {30, -30, 60, -60};
            for (int m = 0; m < 390; m++) {
                price += random.nextGaussian() * 2.5;
                path[m] = (float) price;
                high = Math.max(high, price);
                low = Math.min(low, price);
                for (int z = 0; z < 4; z++) {
                    if (touch[z] < 0 && (at[z] > 0 ? price >= at[z] : price <= at[z])) {
                        touch[z] = m;
                    }
                }
            }
            LevelName[] names = {LevelName.PREVIOUS_DAY_HIGH, LevelName.PREVIOUS_DAY_LOW, LevelName.WEEK_HIGH, LevelName.WEEK_LOW};
            for (int z = 0; z < 4; z++) {
                outcomes.put(names[z], new DayRecord.LevelOutcome(at[z] > 0 ? DayRecord.Side.ABOVE : DayRecord.Side.BELOW,
                        touch[z], null));
            }
            DayRecord.Conditions c = new DayRecord.Conditions(0, DayRecord.GapType.FLAT, 20 + k % 7, 50.0,
                    DayRecord.RangeGroup.MIDDLE, DayRecord.OpenPosition.UPPER_HALF, 0.0, DayRecord.StrengthGroup.EVEN, NewsType.NONE);
            DayRecord.Outcome o = new DayRecord.Outcome(ref, ref + high, ref + low, ref + price, 0, 0, outcomes, path);
            out.add(new DayRecord(Instrument.NQ, date.plusDays(k), null, 0, ref, "09:29", 80.0 + k % 5, levels, c, o, new float[0]));
        }
        return out;
    }
}

package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.LevelName;
import com.algofuture.premarket.domain.model.Session;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Touch probabilities updated during the New York session: the chance that a zone not reached yet is reached between
 * the requested minute and 16:00, from what the session has done so far.
 * <p>
 * A logistic regression fitted on the earlier days at every half hour from 10:00 to 15:30, each zone of those days not
 * reached by then being one case. What it sees, scaled by the day's forecast range F ({@link SessionSize}): log of the
 * distance from the last close to the zone, the range of the closes so far (09:30 open included), how far the closes
 * went toward and away from the zone from the 09:29 price, the zone's distance at 09:29, its side, and the share of the
 * session left. Whether a case was reached comes from the level's first touch minute (highs and lows).
 * Measured on 2016-2026 against the 09:29 probability, each year with only earlier years (Brier score): +16% to +23%
 * better at 10:00, +60% to +70% at 14:00, NQ and ES, both halves; said 50-60% → reached 56%, said 80-90% → 80-82%.
 */
public final class IntradayTouch {
    static final int FEATURES = 8;
    /** Training minutes: every half hour from 10:00 (minute 30) to 15:30. */
    static final int STEP = 30;
    static final int LAST = 360;
    private static final int ITERATIONS = 25;
    private static final double RIDGE = 1e-6;

    private final double[] beta;

    IntradayTouch(double[] beta) {
        this.beta = beta;
    }

    /** What a zone looks like from a minute of the session: prices on one scale (adjusted or contract, not mixed). */
    public record State(double ref, double lastClose, double closeHigh, double closeLow, double forecast, int minute) {
    }

    /** Fits on the days that count before the requested one, with the session-size model fitted on the same days. */
    public static IntradayTouch fit(List<DayRecord> pool, SessionSize.Model size) {
        List<double[]> xs = new ArrayList<>();
        List<Boolean> ys = new ArrayList<>();
        for (DayRecord d : pool) {
            float[] path = d.outcome().path();
            if (path == null || path.length < Session.NEW_YORK_MINUTES) {
                continue;
            }
            double forecast = size.forecast(d);
            double open = d.outcome().open();
            Map<Double, LevelName> zones = zones(d.levels(), d.refPrice(), d.adr());
            double high = open;
            double low = open;
            int next = STEP;
            for (int m = 0; m < LAST; m++) {
                double close = open + path[m];
                high = Math.max(high, close);
                low = Math.min(low, close);
                if (m + 1 != next) {
                    continue;
                }
                next += STEP;
                State state = new State(d.refPrice(), close, high, low, forecast, m + 1);
                for (Map.Entry<Double, LevelName> z : zones.entrySet()) {
                    DayRecord.LevelOutcome o = d.outcome().levels().get(z.getValue());
                    int touch = o == null ? -1 : o.touchMinute();
                    boolean above = z.getKey() > d.refPrice();
                    if (touch >= 0 && touch <= m || (above ? close >= z.getKey() : close <= z.getKey())) {
                        continue;
                    }
                    xs.add(features(state, z.getKey(), above));
                    ys.add(touch > m);
                }
            }
        }
        return new IntradayTouch(logistic(xs, ys));
    }

    /** Chance that {@code zone} is reached between {@code state.minute()} and 16:00 (it has not been reached yet). */
    public double probability(State state, double zone) {
        double[] x = features(state, zone, zone > state.ref());
        double z = 0;
        for (int i = 0; i < FEATURES; i++) {
            z += beta[i] * x[i];
        }
        return 1 / (1 + Math.exp(-z));
    }

    /** The candidate zones of a day: price → level, report rule (not hidden, within reach, one name per price). */
    public static Map<Double, LevelName> zones(Map<LevelName, Double> levels, double ref, double adr) {
        Map<Double, LevelName> out = new LinkedHashMap<>();
        for (LevelName name : LevelName.values()) {
            Double price = levels.get(name);
            if (price == null || Zones.HIDDEN.contains(name) || price == ref
                    || Math.abs(price - ref) > Zones.MAX_DISTANCE_ADR * adr) {
                continue;
            }
            out.putIfAbsent(price, name);
        }
        return out;
    }

    static double[] features(State s, double zone, boolean above) {
        double f = s.forecast();
        double distance = Math.max(above ? zone - s.lastClose() : s.lastClose() - zone, 0.25);
        double toward = above ? s.closeHigh() - s.ref() : s.ref() - s.closeLow();
        double away = above ? s.ref() - s.closeLow() : s.closeHigh() - s.ref();
        return new double[]{1, Math.log(distance / f), (s.closeHigh() - s.closeLow()) / f, Math.max(toward, 0) / f,
                Math.max(away, 0) / f, Math.abs(zone - s.ref()) / f, above ? 1 : 0,
                (Session.NEW_YORK_MINUTES - s.minute()) / (double) Session.NEW_YORK_MINUTES};
    }

    /** Logistic regression by Newton's method (a tiny ridge keeps a feature that never varies from breaking it). */
    static double[] logistic(List<double[]> xs, List<Boolean> ys) {
        double[] beta = new double[FEATURES];
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            double[][] hessian = new double[FEATURES][FEATURES];
            double[] gradient = new double[FEATURES];
            for (int k = 0; k < xs.size(); k++) {
                double[] x = xs.get(k);
                double z = 0;
                for (int i = 0; i < FEATURES; i++) {
                    z += beta[i] * x[i];
                }
                double p = 1 / (1 + Math.exp(-z));
                double w = Math.max(p * (1 - p), 1e-9);
                double error = (ys.get(k) ? 1 : 0) - p;
                for (int i = 0; i < FEATURES; i++) {
                    gradient[i] += error * x[i];
                    for (int j = 0; j < FEATURES; j++) {
                        hessian[i][j] += w * x[i] * x[j];
                    }
                }
            }
            for (int i = 0; i < FEATURES; i++) {
                hessian[i][i] += RIDGE * xs.size();
                gradient[i] -= RIDGE * xs.size() * beta[i];
            }
            double[] step = SessionSize.solve(hessian, gradient);
            double change = 0;
            for (int i = 0; i < FEATURES; i++) {
                beta[i] += step[i];
                change = Math.max(change, Math.abs(step[i]));
            }
            if (change < 1e-8) {
                break;
            }
        }
        return beta;
    }
}

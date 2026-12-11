package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.LevelName;

import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.List;

/**
 * Touch probabilities from a forecast of the New York session's size. A zone above the 09:29 price is touched exactly
 * when the session high reaches it (below: the session low), so P(touch) = P(excursion on that side >= distance).
 * <p>
 * The session range is forecast from what is known at 09:29 (log range regressed on log ADR, log pre-New York range,
 * log yesterday's range, gap size / ADR, CPI / NFP / FOMC and weekday dummies), fitted on the earlier days. Each earlier
 * day's excursion up and down from its 09:29 price is divided by its own forecast range, which puts thousands of days
 * on one scale; today's probability for a zone is the share of those scaled excursions that reach the zone's distance
 * divided by today's forecast range. Measured on 2018-2026 against plain distance and the similar days (Brier score,
 * days not seen by the fit): better in NQ and ES and in both halves.
 */
public final class SessionSize {
    static final int FEATURES = 12;
    /** A fit needs this many earlier days. */
    public static final int MIN_DAYS = 500;
    /** Share of the earlier days whose whole New York session stayed inside the range from {@link Model#range}. */
    public static final double RANGE_COVERAGE = 0.8;

    private SessionSize() {
    }

    /**
     * A fitted model.
     *
     * @param beta      regression coefficients of log(range) on {@link #features}
     * @param up        earlier days' up excursions / their forecast range, sorted
     * @param down      earlier days' down excursions / their forecast range, sorted
     * @param rangeQ    the share q such that {@link #RANGE_COVERAGE} of the earlier days had both excursions within the
     *                  q-quantile of their side (the range that held the whole session that often)
     */
    public record Model(double[] beta, double[] up, double[] down, double rangeQ) {

        /** Forecast New York range (points) of a day, from what is known at 09:29. */
        public double forecast(DayRecord day) {
            double[] x = features(day);
            double log = 0;
            for (int i = 0; i < x.length; i++) {
                log += beta[i] * x[i];
            }
            return Math.exp(log);
        }

        /** Share of the earlier days whose excursion on that side reached {@code distance}, scaled to the forecast. */
        public double touch(boolean above, double distance, double forecast) {
            double[] sorted = above ? up : down;
            return share(sorted, distance / forecast);
        }

        /** The excursion on a side that a share {@code q} of the earlier days did not exceed, in points. */
        public double excursion(boolean above, double q, double forecast) {
            double[] sorted = above ? up : down;
            return sorted[(int) Math.min(sorted.length - 1, Math.floor(q * sorted.length))] * forecast;
        }

        /** Distance up (or down) from the 09:29 price of the range that held the whole session on 80% of the days. */
        public double range(boolean above, double forecast) {
            return excursion(above, rangeQ, forecast);
        }

        public int days() {
            return up.length;
        }
    }

    /** Fits the model on days that count in the statistics (all before the day it will be used for). */
    public static Model fit(List<DayRecord> days) {
        if (days.size() < MIN_DAYS) {
            throw new IllegalArgumentException("SessionSize needs at least " + MIN_DAYS + " days, got " + days.size());
        }
        double[][] xtx = new double[FEATURES][FEATURES];
        double[] xty = new double[FEATURES];
        for (DayRecord d : days) {
            double[] x = features(d);
            double y = Math.log(Math.max(d.outcome().high() - d.outcome().low(), 0.25));
            for (int i = 0; i < FEATURES; i++) {
                xty[i] += x[i] * y;
                for (int j = 0; j < FEATURES; j++) {
                    xtx[i][j] += x[i] * x[j];
                }
            }
        }
        double[] beta = solve(xtx, xty);
        double[] up = new double[days.size()];
        double[] down = new double[days.size()];
        Model draft = new Model(beta, up, down, 0.5);
        for (int k = 0; k < days.size(); k++) {
            DayRecord d = days.get(k);
            double f = draft.forecast(d);
            up[k] = Math.max(0, d.outcome().high() - d.refPrice()) / f;
            down[k] = Math.max(0, d.refPrice() - d.outcome().low()) / f;
        }
        double[] pairedUp = up.clone();
        double[] pairedDown = down.clone();
        Arrays.sort(up);
        Arrays.sort(down);
        return new Model(beta, up, down, rangeQ(pairedUp, pairedDown, up, down));
    }

    /** The smallest per-side quantile q whose range held both excursions on {@link #RANGE_COVERAGE} of the days. */
    static double rangeQ(double[] pairedUp, double[] pairedDown, double[] sortedUp, double[] sortedDown) {
        double lo = 0.5;
        double hi = 1.0;
        for (int iteration = 0; iteration < 30; iteration++) {
            double q = (lo + hi) / 2;
            double u = sortedUp[(int) Math.min(sortedUp.length - 1, Math.floor(q * sortedUp.length))];
            double d = sortedDown[(int) Math.min(sortedDown.length - 1, Math.floor(q * sortedDown.length))];
            int inside = 0;
            for (int k = 0; k < pairedUp.length; k++) {
                if (pairedUp[k] <= u && pairedDown[k] <= d) {
                    inside++;
                }
            }
            if (inside >= RANGE_COVERAGE * pairedUp.length) {
                hi = q;
            } else {
                lo = q;
            }
        }
        return hi;
    }

    /** What the regression sees of a day: all of it known at 09:29. */
    static double[] features(DayRecord d) {
        DayRecord.Conditions c = d.conditions();
        double adr = d.adr();
        double previousRange = d.levels().get(LevelName.PREVIOUS_DAY_HIGH) - d.levels().get(LevelName.PREVIOUS_DAY_LOW);
        double gap = Math.abs(d.refPrice() - d.levels().get(LevelName.PREVIOUS_DAY_CLOSE)) / adr;
        DayOfWeek wd = d.date().getDayOfWeek();
        String news = c.news().name();
        return new double[]{1, Math.log(adr), Math.log(Math.max(c.beforeNyRange(), 0.25)),
                Math.log(Math.max(previousRange, 0.25)), gap,
                news.equals("CPI") ? 1 : 0, news.equals("NFP") ? 1 : 0, news.equals("FOMC") ? 1 : 0,
                wd == DayOfWeek.MONDAY ? 1 : 0, wd == DayOfWeek.TUESDAY ? 1 : 0, wd == DayOfWeek.WEDNESDAY ? 1 : 0,
                wd == DayOfWeek.THURSDAY ? 1 : 0};
    }

    /** Share of a sorted array at or above {@code x}. */
    static double share(double[] sorted, double x) {
        int i = Arrays.binarySearch(sorted, x);
        if (i < 0) {
            i = -i - 1;
        } else {
            while (i > 0 && sorted[i - 1] == x) {
                i--;
            }
        }
        return (sorted.length - i) / (double) sorted.length;
    }

    /** Solves a x = b by Gaussian elimination with partial pivoting (12 x 12 normal equations). */
    static double[] solve(double[][] a, double[] b) {
        int n = b.length;
        double[][] m = new double[n][n + 1];
        for (int i = 0; i < n; i++) {
            System.arraycopy(a[i], 0, m[i], 0, n);
            m[i][n] = b[i];
        }
        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int r = col + 1; r < n; r++) {
                if (Math.abs(m[r][col]) > Math.abs(m[pivot][col])) {
                    pivot = r;
                }
            }
            double[] tmp = m[col];
            m[col] = m[pivot];
            m[pivot] = tmp;
            if (Math.abs(m[col][col]) < 1e-12) {
                continue;   // a feature that never varies (no day of that kind): leave its weight at 0
            }
            for (int r = 0; r < n; r++) {
                if (r != col) {
                    double f = m[r][col] / m[col][col];
                    for (int k = col; k <= n; k++) {
                        m[r][k] -= f * m[col][k];
                    }
                }
            }
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = Math.abs(m[i][i]) < 1e-12 ? 0 : m[i][n] / m[i][i];
        }
        return x;
    }
}

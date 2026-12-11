package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.DayRecord.LevelOutcome;
import com.algofuture.premarket.domain.model.DayRecord.Side;
import com.algofuture.premarket.domain.model.LevelName;
import com.algofuture.premarket.domain.model.Report;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * How reliable the zone % has been: the report replayed on every day of the {@link #YEARS} years before the requested
 * date, each day with a session-size model fitted only on earlier days (refitted at each month start), the zones
 * chosen by {@link Zones}, and the share actually reached in New York per band of predicted chance.
 */
public final class TrackRecord {
    public static final int YEARS = 4;
    static final double[] BANDS = {0, 0.2, 0.4, 0.6, 0.8, 1.0};

    private TrackRecord() {
    }

    /** @param pool the days that count, before the requested date, in date order */
    public static Report.TrackRecord of(List<DayRecord> pool, LocalDate date) {
        LocalDate from = date.minusYears(YEARS);
        int bands = BANDS.length - 1;
        int[] n = new int[bands];
        double[] predicted = new double[bands];
        int[] touched = new int[bands];
        int days = 0;
        SessionSize.Model model = null;
        LocalDate fittedFor = null;
        for (int i = 0; i < pool.size(); i++) {
            DayRecord d = pool.get(i);
            if (d.date().isBefore(from) || !d.date().isBefore(date) || i < SessionSize.MIN_DAYS) {
                continue;
            }
            LocalDate month = d.date().withDayOfMonth(1);
            if (!month.equals(fittedFor)) {
                model = SessionSize.fit(pool.subList(0, i));
                fittedFor = month;
            }
            days++;
            double forecast = model.forecast(d);
            List<Zones.Candidate<LevelOutcome>> candidates = new ArrayList<>();
            for (Map.Entry<LevelName, Double> level : d.levels().entrySet()) {
                LevelOutcome o = d.outcome().levels().get(level.getKey());
                if (o == null || o.side() == Side.AT) {
                    continue;
                }
                boolean above = o.side() == Side.ABOVE;
                double distance = Math.abs(level.getValue() - d.refPrice());
                double p = ReportBuilder.round(model.touch(above, distance, forecast));
                candidates.add(new Zones.Candidate<>(o, level.getKey(), level.getValue(), above, p, distance));
            }
            for (Zones.Candidate<LevelOutcome> z : Zones.likeliest(candidates, d.adr())) {
                int b = Math.min(bands - 1, (int) (z.probability() / 0.2));
                n[b]++;
                predicted[b] += z.probability();
                touched[b] += z.item().touched() ? 1 : 0;
            }
        }
        List<Report.TrackBand> out = new ArrayList<>();
        for (int b = 0; b < bands; b++) {
            out.add(new Report.TrackBand(BANDS[b], BANDS[b + 1], n[b], n[b] == 0 ? null : ReportBuilder.round(predicted[b] / n[b]),
                    n[b] == 0 ? null : ReportBuilder.round(touched[b] / (double) n[b])));
        }
        return days == 0 ? null : new Report.TrackRecord(from, date.minusDays(1), days, out);
    }
}

package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.MarketSeries;
import com.algofuture.premarket.domain.model.Report.Candle;
import com.algofuture.premarket.domain.model.Session;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/** Groups roll-adjusted 1-minute bars into candles of a few hours, in one contract's prices. */
public final class Candles {

    private Candles() {
    }

    /**
     * Candles of {@code minutes} minutes aligned on the 18:00 New York session start (for 3 hours: 18:00, 21:00,
     * 00:00 ... 15:00). Prices are adjusted price - {@code adjustment}: pass the requested day's adjustment so every
     * candle is in that day's contract and a roll inside the range leaves no gap. A period without bars has no candle.
     * {@code time} is the candle's start as "yyyy-MM-dd HH:mm" (New York).
     */
    public static List<Candle> of(MarketSeries bars, int minutes, double adjustment) {
        List<Candle> out = new ArrayList<>();
        String time = null;
        double o = 0;
        double h = 0;
        double l = 0;
        double c = 0;
        for (int i = 0; i < bars.size(); i++) {
            ZonedDateTime t = Instant.ofEpochSecond(bars.utcMinute(i) * 60).atZone(Session.ZONE);
            int sinceStart = Math.floorMod(t.getHour() * 60 + t.getMinute() - Session.DAY_START.toSecondOfDay() / 60, 1440);
            ZonedDateTime start = t.minusMinutes(sinceStart % minutes);
            String key = start.toLocalDate() + " " + start.toLocalTime();
            if (!key.equals(time)) {
                if (time != null) {
                    out.add(new Candle(time, o, h, l, c));
                }
                time = key;
                o = bars.open(i) - adjustment;
                h = bars.high(i) - adjustment;
                l = bars.low(i) - adjustment;
            } else {
                h = Math.max(h, bars.high(i) - adjustment);
                l = Math.min(l, bars.low(i) - adjustment);
            }
            c = bars.close(i) - adjustment;
        }
        if (time != null) {
            out.add(new Candle(time, o, h, l, c));
        }
        return out;
    }
}

package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.DayRecord;
import com.algofuture.premarket.domain.model.NewsType;
import com.algofuture.premarket.domain.model.Thresholds;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Picks the past days that look like the requested one. Conditions are tried in a fixed priority order and each is
 * kept only if at least {@link Thresholds#MIN_SAMPLE} days remain; at most {@link Thresholds#MAX_CONDITIONS} are
 * combined. A CPI, NFP or FOMC day tries the news condition first; any other day tries it last.
 */
public final class SimilarDays {

    public enum Condition {
        NEWS("News type", d -> d.conditions().news()),
        GAP_TYPE("Gap type", d -> d.conditions().gapType()),
        OPEN_POSITION("Open versus yesterday's range", d -> d.conditions().openPosition()),
        RANGE("Pre-New York range (60-day percentile)", d -> d.conditions().rangeGroup()),
        RELATIVE_STRENGTH("NQ/ES relative strength", d -> d.conditions().strengthGroup());

        private final String label;
        private final Function<DayRecord, Object> value;

        Condition(String label, Function<DayRecord, Object> value) {
            this.label = label;
            this.value = value;
        }

        public String label() {
            return label;
        }

        public Object valueOf(DayRecord day) {
            return value.apply(day);
        }
    }

    public record Skipped(Condition condition, String reason) {
    }

    public record Selection(List<Condition> used, List<Skipped> skipped, List<DayRecord> days, int poolSize) {
    }

    private SimilarDays() {
    }

    /**
     * @param today the requested day, with its news type already resolved
     * @param pool  days that count in the statistics, all before the requested date
     */
    public static Selection select(DayRecord today, List<DayRecord> pool) {
        NewsType news = today.conditions().news();
        List<Condition> order = news.inCalendar()
                ? List.of(Condition.NEWS, Condition.GAP_TYPE, Condition.OPEN_POSITION, Condition.RANGE, Condition.RELATIVE_STRENGTH)
                : List.of(Condition.GAP_TYPE, Condition.OPEN_POSITION, Condition.RANGE, Condition.RELATIVE_STRENGTH, Condition.NEWS);
        List<Condition> used = new ArrayList<>();
        List<Skipped> skipped = new ArrayList<>();
        List<DayRecord> current = pool;
        for (Condition c : order) {
            Object value = c.valueOf(today);
            if (used.size() == Thresholds.MAX_CONDITIONS) {
                skipped.add(new Skipped(c, "already combining " + Thresholds.MAX_CONDITIONS + " conditions"));
            } else if (value == null) {
                skipped.add(new Skipped(c, "no value for that day"));
            } else if (value == NewsType.OTHER) {
                skipped.add(new Skipped(c, "the historical calendar only has CPI, NFP and FOMC"));
            } else {
                List<DayRecord> filtered = current.stream().filter(d -> Objects.equals(c.valueOf(d), value)).toList();
                if (filtered.size() < Thresholds.MIN_SAMPLE) {
                    skipped.add(new Skipped(c, "would leave " + filtered.size() + " days (fewer than " + Thresholds.MIN_SAMPLE + ")"));
                } else {
                    current = filtered;
                    used.add(c);
                }
            }
        }
        return new Selection(used, skipped, current, pool.size());
    }
}

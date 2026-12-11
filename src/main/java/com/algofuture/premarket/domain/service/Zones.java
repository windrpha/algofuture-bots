package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.LevelName;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which levels the report shows as zones likely to be hit: within {@link #MAX_DISTANCE_ADR} average ranges of the 09:29
 * price, one per price (the first name in {@link LevelName} order), the {@link #PER_SIDE} likeliest above and below.
 * The same rule draws the chart and scores the track record.
 */
public final class Zones {
    /**
     * Levels never shown as zones: the Asia, London and premarket highs and lows (together they are the pre-New York
     * high and low, which is shown), and yesterday's close.
     */
    public static final Set<LevelName> HIDDEN = EnumSet.of(LevelName.ASIA_HIGH, LevelName.ASIA_LOW,
            LevelName.LONDON_HIGH, LevelName.LONDON_LOW, LevelName.PREMARKET_HIGH, LevelName.PREMARKET_LOW,
            LevelName.PREVIOUS_DAY_CLOSE);
    public static final int PER_SIDE = 2;
    public static final double MAX_DISTANCE_ADR = 1.2;

    private Zones() {
    }

    /** A level that may be shown: {@code distance} in points from the 09:29 price, always positive. */
    public record Candidate<T>(T item, LevelName name, double price, boolean above, double probability, double distance) {
    }

    /** The zones to show, above first, each side likeliest first. */
    public static <T> List<Candidate<T>> likeliest(List<Candidate<T>> candidates, double adr) {
        Map<Double, Candidate<T>> byPrice = new LinkedHashMap<>();
        candidates.stream()
                .filter(c -> !HIDDEN.contains(c.name()) && c.distance() <= MAX_DISTANCE_ADR * adr)
                .sorted(Comparator.comparingInt(c -> c.name().ordinal()))
                .forEach(c -> byPrice.putIfAbsent(c.price(), c));
        Comparator<Candidate<T>> likeliest = Comparator.comparingDouble((Candidate<T> c) -> -c.probability())
                .thenComparingDouble(Candidate::distance);
        List<Candidate<T>> out = new ArrayList<>();
        for (boolean above : new boolean[]{true, false}) {
            byPrice.values().stream().filter(c -> c.above() == above).sorted(likeliest).limit(PER_SIDE).forEach(out::add);
        }
        return out;
    }
}

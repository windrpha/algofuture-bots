package com.algofuture.premarket.domain.model;

import java.util.Arrays;

/** 1-minute bars of one market in time order: UTC epoch minute, roll-adjusted prices and the adjustment. */
public final class MarketSeries {
    /** Prices are stored in ticks of 0.25 so they stay exact. */
    public static final double TICK = 0.25;

    private final int size;
    private final long[] utcMinute;
    private final int[] open;
    private final int[] high;
    private final int[] low;
    private final int[] close;
    private final int[] adjustment;

    private MarketSeries(int size, long[] utcMinute, int[] open, int[] high, int[] low, int[] close, int[] adjustment) {
        this.size = size;
        this.utcMinute = utcMinute;
        this.open = open;
        this.high = high;
        this.low = low;
        this.close = close;
        this.adjustment = adjustment;
    }

    public int size() {
        return size;
    }

    public long utcMinute(int i) {
        return utcMinute[i];
    }

    public double open(int i) {
        return open[i] * TICK;
    }

    public double high(int i) {
        return high[i] * TICK;
    }

    public double low(int i) {
        return low[i] * TICK;
    }

    public double close(int i) {
        return close[i] * TICK;
    }

    public double adjustment(int i) {
        return adjustment[i] * TICK;
    }

    /** The bars from {@code utcMinute} on (inclusive). */
    public MarketSeries from(long utcMinute) {
        int start = Arrays.binarySearch(this.utcMinute, 0, size, utcMinute);
        start = start >= 0 ? start : -start - 1;
        Builder out = builder();
        for (int i = start; i < size; i++) {
            out.add(this.utcMinute[i], open(i), high(i), low(i), close(i), adjustment(i));
        }
        return out.build();
    }

    /** {@code first} followed by the bars of {@code second} that come after its last bar. */
    public static MarketSeries concat(MarketSeries first, MarketSeries second) {
        Builder out = builder();
        long last = Long.MIN_VALUE;
        for (MarketSeries s : new MarketSeries[]{first, second}) {
            for (int i = 0; i < s.size; i++) {
                if (s.utcMinute[i] > last) {
                    out.add(s.utcMinute[i], s.open(i), s.high(i), s.low(i), s.close(i), s.adjustment(i));
                    last = s.utcMinute[i];
                }
            }
        }
        return out.build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private int size;
        private long[] utcMinute = new long[1 << 16];
        private int[] open = new int[1 << 16];
        private int[] high = new int[1 << 16];
        private int[] low = new int[1 << 16];
        private int[] close = new int[1 << 16];
        private int[] adjustment = new int[1 << 16];

        public Builder add(long minute, double o, double h, double l, double c, double adj) {
            if (size > 0 && minute <= utcMinute[size - 1]) {
                throw new IllegalArgumentException("bars out of order or duplicated at UTC minute " + minute);
            }
            if (size == utcMinute.length) {
                int n = size * 2;
                utcMinute = Arrays.copyOf(utcMinute, n);
                open = Arrays.copyOf(open, n);
                high = Arrays.copyOf(high, n);
                low = Arrays.copyOf(low, n);
                close = Arrays.copyOf(close, n);
                adjustment = Arrays.copyOf(adjustment, n);
            }
            utcMinute[size] = minute;
            open[size] = ticks(o);
            high[size] = ticks(h);
            low[size] = ticks(l);
            close[size] = ticks(c);
            adjustment[size] = ticks(adj);
            size++;
            return this;
        }

        public MarketSeries build() {
            return new MarketSeries(size, utcMinute, open, high, low, close, adjustment);
        }

        private static int ticks(double price) {
            return (int) Math.round(price / TICK);
        }
    }
}

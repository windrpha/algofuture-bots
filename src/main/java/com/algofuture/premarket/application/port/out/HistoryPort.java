package com.algofuture.premarket.application.port.out;

import com.algofuture.premarket.domain.model.Instrument;
import com.algofuture.premarket.domain.model.MarketSeries;

import java.time.Instant;

/** 1-minute bars of an instrument, roll-adjusted into one continuous series (trade_1m_history, then trade_1m_live). */
public interface HistoryPort {

    /** Bars from {@code from} (inclusive) to {@code to} (exclusive), in time order. */
    MarketSeries bars(Instrument instrument, Instant from, Instant to);

    /** The first bar of the history, where a full build starts. */
    Instant start();
}

package com.algofuture.shared.marketdata.domain.model;

/**
 * One 1-minute OHLC bar for bulk reads. {@code adjustment} is trade_1m_history's roll adjustment (adjusted price =
 * price + adjustment); bars from trade_1m_live carry 0 because that table is not adjusted.
 */
public record MinuteBar(long utcMinute, double open, double high, double low, double close, double adjustment) {
}

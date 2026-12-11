-- 1-minute OHLCV history bought from Databento (continuous front contract, volume roll), NQ and ES 2010-2025.
-- Loaded once by tools/load_history.py; the bots keep reading trade_1m_live, which this table never touches.
-- Prices are the traded prices, like trade_1m_live. Roll-adjusted price = price + adjustment (additive back
-- adjustment from tools/adjust_rolls.py: 0 after the last roll), which keeps point distances exact across rolls.

CREATE TABLE IF NOT EXISTS trade_1m_history (
    symbol         VARCHAR(10)      NOT NULL,                     -- 'NQ.FUT' / 'ES.FUT', as in trade_1m_live
    ts_event       TIMESTAMPTZ      NOT NULL,                     -- candle open, UTC
    instrument_id  INTEGER          NOT NULL,                     -- Databento contract id: a change = a roll
    open           DOUBLE PRECISION NOT NULL,
    high           DOUBLE PRECISION NOT NULL,
    low            DOUBLE PRECISION NOT NULL,
    close          DOUBLE PRECISION NOT NULL,
    volume         BIGINT           NOT NULL,
    adjustment     DOUBLE PRECISION NOT NULL,                     -- add to a price to get the roll-adjusted price
    PRIMARY KEY (symbol, ts_event)
);

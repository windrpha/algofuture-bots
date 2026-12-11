-- The premarket report's per-day summary (one row per instrument and trading day): levels, conditions, what the New
-- York session did, and the 15-minute candles before New York. Built from trade_1m_history + trade_1m_live by the
-- premarket slice: once for the whole history, then one day at a time after each close. The app loads it at startup
-- instead of reading the 11 million 1-minute bars again.

CREATE TABLE IF NOT EXISTS premarket_day (
    instrument  VARCHAR(4)  NOT NULL,                  -- 'NQ' / 'ES'
    trade_date  DATE        NOT NULL,                  -- New York trading date (the session that opens at 18:00 the evening before)
    version     INTEGER     NOT NULL,                  -- PremarketStatsService.VERSION the row was built with
    record      JSONB       NOT NULL,                  -- the DayRecord, as the app's JSON
    built_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (instrument, trade_date)
);

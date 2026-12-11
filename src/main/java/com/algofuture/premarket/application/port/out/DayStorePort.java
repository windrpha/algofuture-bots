package com.algofuture.premarket.application.port.out;

import com.algofuture.premarket.domain.model.DayRecord;

import java.util.Collection;
import java.util.List;

/** Where the per-day summaries are kept (table premarket_day), so a restart only reads them. */
public interface DayStorePort {

    /** Every stored day built with {@code version}, ordered by instrument and date. */
    List<DayRecord> load(int version);

    /** Inserts or replaces these days. */
    void save(Collection<DayRecord> days, int version);
}

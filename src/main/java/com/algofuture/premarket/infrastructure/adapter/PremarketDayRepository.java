package com.algofuture.premarket.infrastructure.adapter;

import com.algofuture.premarket.application.port.out.DayStorePort;
import com.algofuture.premarket.domain.model.DayRecord;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.narayana.jta.runtime.TransactionConfiguration;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Table premarket_day (db/migrations/003_premarket_day.sql): one JSONB {@link DayRecord} per instrument and trading
 * day. Writes go in blocks of {@link #BLOCK} days per statement, so a full build is a few round trips.
 */
@ApplicationScoped
public class PremarketDayRepository implements DayStorePort {
    static final int BLOCK = 500;

    private final EntityManager db;
    private final ObjectMapper json;

    public PremarketDayRepository(EntityManager db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    @Override
    @Transactional
    @TransactionConfiguration(timeout = 600)
    @SuppressWarnings("unchecked")
    public List<DayRecord> load(int version) {
        db.createNativeQuery("SET LOCAL statement_timeout = 0").executeUpdate();
        List<Object> rows = db.createNativeQuery(
                        "SELECT record::text FROM premarket_day WHERE version = :version ORDER BY instrument, trade_date")
                .setParameter("version", version)
                .getResultList();
        List<DayRecord> out = new ArrayList<>(rows.size());
        for (Object row : rows) {
            try {
                out.add(json.readValue((String) row, DayRecord.class));
            } catch (JsonProcessingException e) {
                throw new UncheckedIOException(e);
            }
        }
        return out;
    }

    @Override
    @Transactional
    @TransactionConfiguration(timeout = 600)
    public void save(Collection<DayRecord> days, int version) {
        db.createNativeQuery("SET LOCAL statement_timeout = 0").executeUpdate();
        List<DayRecord> all = new ArrayList<>(days);
        for (int i = 0; i < all.size(); i += BLOCK) {
            String block;
            try {
                block = json.writeValueAsString(all.subList(i, Math.min(all.size(), i + BLOCK)));
            } catch (JsonProcessingException e) {
                throw new UncheckedIOException(e);
            }
            db.createNativeQuery("""
                            INSERT INTO premarket_day (instrument, trade_date, version, record)
                            SELECT d->>'instrument', (d->>'date')::date, :version, d
                            FROM jsonb_array_elements(CAST(:days AS jsonb)) AS d
                            ON CONFLICT (instrument, trade_date)
                            DO UPDATE SET version = EXCLUDED.version, record = EXCLUDED.record, built_at = now()
                            """)
                    .setParameter("version", version)
                    .setParameter("days", block)
                    .executeUpdate();
        }
    }
}

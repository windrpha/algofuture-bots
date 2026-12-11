package com.algofuture.premarket.infrastructure.adapter;

import com.algofuture.premarket.application.port.out.HistoryPort;
import com.algofuture.premarket.domain.model.Instrument;
import com.algofuture.premarket.domain.model.MarketSeries;
import com.algofuture.premarket.domain.model.Session;
import com.algofuture.premarket.domain.service.LiveRolls;
import com.algofuture.premarket.domain.service.LiveRolls.Bar;
import com.algofuture.premarket.domain.service.LiveRolls.Carry;
import com.algofuture.premarket.domain.service.LiveRolls.Roll;
import com.algofuture.shared.infrastructure.persistence.MarketDataRepository;
import com.algofuture.shared.marketdata.domain.model.MinuteBar;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads the bars through the shared {@link MarketDataRepository}: trade_1m_history (already roll-adjusted, its last
 * contract at adjustment 0) up to its last bar, then trade_1m_live, whose traded prices are brought onto the same
 * series with {@link LiveRolls}. Rolls are found once per expiry and kept; the estimated jumps are logged. Only those
 * cached lookups are synchronized: reads run in parallel (a report does not wait for the window of recent bars).
 */
@ApplicationScoped
public class SupabaseHistoryAdapter implements HistoryPort {
    private static final Logger LOG = Logger.getLogger(SupabaseHistoryAdapter.class);
    static final Instant HISTORY_START = Instant.parse("2010-06-06T00:00:00Z");

    private final MarketDataRepository bars;
    private final Map<Instrument, OffsetDateTime> historyEnd = new EnumMap<>(Instrument.class);
    private final Map<Instrument, Carry> historyCarry = new EnumMap<>(Instrument.class);
    private final Map<Instrument, TreeMap<LocalDate, Roll>> rolls = new EnumMap<>(Instrument.class);

    public SupabaseHistoryAdapter(MarketDataRepository bars) {
        this.bars = bars;
    }

    @Override
    public Instant start() {
        return HISTORY_START;
    }

    @Override
    public MarketSeries bars(Instrument instrument, Instant from, Instant to) {
        String symbol = symbol(instrument);
        OffsetDateTime end = historyEnd(instrument);
        OffsetDateTime liveFrom = end.plusMinutes(1);
        MarketSeries.Builder out = MarketSeries.builder();
        OffsetDateTime f = from.atOffset(ZoneOffset.UTC);
        OffsetDateTime t = to.atOffset(ZoneOffset.UTC);
        if (f.isBefore(liveFrom)) {
            bars.streamHistoryBars(symbol, f, t.isBefore(liveFrom) ? t : liveFrom,
                    b -> out.add(b.utcMinute(), b.open() + b.adjustment(), b.high() + b.adjustment(),
                            b.low() + b.adjustment(), b.close() + b.adjustment(), b.adjustment()));
        }
        if (t.isAfter(liveFrom)) {
            List<Roll> known = rolls(instrument, to);
            bars.streamLiveBars(symbol, f.isAfter(liveFrom) ? f : liveFrom, t, b -> {
                double adj = LiveRolls.adjustment(known, b.utcMinute());
                out.add(b.utcMinute(), b.open() + adj, b.high() + adj, b.low() + adj, b.close() + adj, adj);
            });
        }
        return out.build();
    }

    /** The live rolls up to {@code to}, with estimated jumps filled in. */
    private synchronized List<Roll> rolls(Instrument instrument, Instant to) {
        TreeMap<LocalDate, Roll> found = rolls.computeIfAbsent(instrument, k -> new TreeMap<>());
        LocalDate liveStart = historyEnd(instrument).atZoneSameInstant(Session.ZONE).toLocalDate();
        LocalDate until = to.atZone(Session.ZONE).toLocalDate();
        for (LocalDate friday : LiveRolls.quarterlyExpiries(liveStart, until)) {
            if (found.containsKey(friday) || LiveRolls.newYorkOpen(friday.minusDays(1)) > to.getEpochSecond() / 60) {
                continue;
            }
            List<Bar> around = new ArrayList<>();
            OffsetDateTime from = friday.minusDays(2).atStartOfDay(Session.ZONE).toOffsetDateTime();
            bars.streamLiveBars(symbol(instrument), from, from.plusDays(7),
                    b -> around.add(new Bar(b.utcMinute(), b.open(), b.close())));
            Roll roll = LiveRolls.find(friday, around);
            if (roll != null && roll.utcMinute() * 60 < to.getEpochSecond()) {
                found.put(friday, roll);   // only once the new contract has started
            }
        }
        List<Roll> estimated = LiveRolls.withEstimates(new ArrayList<>(found.values()), List.of(historyCarry(instrument)));
        estimated.stream().filter(r -> !r.measured()).forEach(r -> LOG.debugf(
                "%s roll %s: jump %+.2f estimated (the feed paused %d minutes across the switch)",
                instrument, r.expiry(), r.jump(), r.gapMinutes()));
        return estimated;
    }

    private synchronized OffsetDateTime historyEnd(Instrument instrument) {
        return historyEnd.computeIfAbsent(instrument, i -> bars.findLastHistoryBar(symbol(i))
                .orElseThrow(() -> new IllegalStateException("trade_1m_history has no bars for " + symbol(i))));
    }

    /** Carry of the last roll in trade_1m_history: where its adjustment last changed. */
    private synchronized Carry historyCarry(Instrument instrument) {
        return historyCarry.computeIfAbsent(instrument, i -> {
            OffsetDateTime end = historyEnd(i);
            List<MinuteBar> recent = new ArrayList<>();
            bars.streamHistoryBars(symbol(i), end.minusDays(130), end.plusMinutes(1), recent::add);
            for (int k = recent.size() - 1; k > 0; k--) {
                MinuteBar before = recent.get(k - 1);
                MinuteBar after = recent.get(k);
                if (before.adjustment() != after.adjustment()) {
                    double jump = before.adjustment() - after.adjustment();
                    LocalDate rollDay = Instant.ofEpochSecond(after.utcMinute() * 60).atZone(Session.ZONE).toLocalDate();
                    LocalDate expiry = LiveRolls.quarterlyExpiries(rollDay.minusDays(1), rollDay.plusDays(40)).getFirst();
                    return LiveRolls.carry(expiry, after.utcMinute(), jump, before.close());
                }
            }
            throw new IllegalStateException("No roll in the last 130 days of trade_1m_history for " + symbol(i));
        });
    }

    static String symbol(Instrument instrument) {
        return instrument.name() + ".FUT";
    }
}

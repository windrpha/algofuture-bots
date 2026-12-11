package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.Session;
import com.algofuture.premarket.domain.service.LiveRolls.Bar;
import com.algofuture.premarket.domain.service.LiveRolls.Carry;
import com.algofuture.premarket.domain.service.LiveRolls.Roll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveRollsTest {

    @Test
    void quarterlyExpiriesAreThirdFridays() {
        assertEquals(List.of(LocalDate.of(2025, 12, 19), LocalDate.of(2026, 3, 20), LocalDate.of(2026, 6, 19),
                LocalDate.of(2026, 9, 18)), LiveRolls.quarterlyExpiries(LocalDate.of(2025, 11, 14), LocalDate.of(2026, 12, 10)));
    }

    @Test
    void aSwitchOneMinuteApartIsMeasured() {
        // Sep 2026: 09:29 old contract at 7643.25, 09:30 new contract opening at 7710
        List<Bar> bars = List.of(bar(2026, 9, 18, 9, 28, 7643, 7643), bar(2026, 9, 18, 9, 29, 7643.25, 7643.25),
                bar(2026, 9, 18, 9, 30, 7710, 7711), bar(2026, 9, 18, 9, 31, 7711, 7712));
        Roll roll = LiveRolls.find(LocalDate.of(2026, 9, 18), bars);
        assertTrue(roll.measured());
        assertEquals(66.75, roll.jump());
        assertEquals(1, roll.gapMinutes());
    }

    @Test
    void aPauseAfterThursday0929MovesTheExpiryToThursday() {
        // Juneteenth 2026: the expiry moved to Thursday; the feed stops Thursday 09:29 and resumes that evening with the
        // new contract, which also trades Friday morning (09:29 -> 09:30 without a pause)
        List<Bar> bars = List.of(bar(2026, 6, 18, 9, 29, 7513.25, 7513.25), bar(2026, 6, 18, 20, 0, 7565.5, 7566),
                bar(2026, 6, 19, 9, 29, 7570, 7570), bar(2026, 6, 19, 9, 30, 7570, 7571));
        Roll roll = LiveRolls.find(LocalDate.of(2026, 6, 19), bars);
        assertEquals(LocalDate.of(2026, 6, 18), roll.expiry());
        assertFalse(roll.measured());
        assertTrue(roll.gapMinutes() > LiveRolls.MAX_MEASURED_GAP);
    }

    @Test
    void noRollBeforeTheNewContractStarts() {
        assertNull(LiveRolls.find(LocalDate.of(2026, 12, 18), List.of(bar(2026, 12, 18, 9, 28, 7000, 7000),
                bar(2026, 12, 18, 9, 29, 7000, 7000))));
    }

    @Test
    void anUnmeasuredJumpUsesTheNearestCarry() {
        Roll gapped = LiveRolls.find(LocalDate.of(2025, 12, 19),
                List.of(bar(2025, 12, 19, 9, 29, 6798, 6798), bar(2025, 12, 21, 18, 0, 6906.25, 6907)));
        // a measured carry far away (4%) and a near one (3.5%): the near one wins
        long dec2025 = gapped.utcMinute();
        List<Carry> anchors = List.of(new Carry(dec2025 - 400 * 1440L, 0.04), new Carry(dec2025 - 90 * 1440L, 0.035));
        Roll estimated = LiveRolls.withEstimates(List.of(gapped), anchors).getFirst();
        // 6798 x 3.5% x 91 days (Dec 19, 2025 to Mar 20, 2026) / 365 = 59.32 -> 59.25 (tick)
        assertEquals(59.25, estimated.jump());
        assertFalse(estimated.measured());
    }

    @Test
    void adjustmentSubtractsEveryRollUpToTheBar() {
        List<Roll> rolls = List.of(
                new Roll(LocalDate.of(2025, 12, 19), 1000, 0, 0, 1, 50, true),
                new Roll(LocalDate.of(2026, 3, 20), 2000, 0, 0, 1, 40, true));
        assertEquals(0, LiveRolls.adjustment(rolls, 999));
        assertEquals(-50, LiveRolls.adjustment(rolls, 1000));
        assertEquals(-90, LiveRolls.adjustment(rolls, 2500));
    }

    private static Bar bar(int y, int m, int d, int h, int min, double open, double close) {
        return new Bar(LocalDateTime.of(y, m, d, h, min).atZone(Session.ZONE).toEpochSecond() / 60, open, close);
    }

}

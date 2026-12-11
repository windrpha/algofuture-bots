package com.algofuture.premarket.domain.service;

import com.algofuture.premarket.domain.model.Session;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Contract rolls inside trade_1m_live, which stores prices as traded and no contract id. The live feed switches to
 * the next quarterly contract at the expiry, 09:30 New York on the third Friday of March, June, September and December
 * (on the Thursday before when the exchange moves the expiry, as for Juneteenth 2026). The old contract's last bar is
 * at 09:29; the first bar at or after 09:30 is the new contract. Seen in the data: the feed either pauses after that
 * 09:29 bar (until Sunday evening, or Thursday evening for Juneteenth) or switches in the next minute.
 * <p>
 * When the old and the new contract's bars are at most {@link #MAX_MEASURED_GAP} minutes apart, the price jump is
 * measured (new open - old close). When the feed paused across the switch (it often resumes on Sunday evening), the
 * jump would include days of market movement, so it is estimated instead: old close x carry x days to the next expiry
 * / 365, with the carry (annual rate implied by a measured roll) of the measured roll nearest in time.
 */
public final class LiveRolls {
    static final int MAX_MEASURED_GAP = 5;
    static final double TICK = 0.25;

    private LiveRolls() {
    }

    /**
     * @param utcMinute first minute of the new contract
     * @param jump      new contract price - old contract price at the switch
     * @param measured  false when the jump is an estimate
     */
    public record Roll(LocalDate expiry, long utcMinute, double oldClose, double newOpen, int gapMinutes, double jump,
                       boolean measured) {
    }

    /** Annual carry implied by a measured roll, at the minute it happened. */
    public record Carry(long utcMinute, double annualRate) {
    }

    /** A bar reduced to what the roll needs. */
    public record Bar(long utcMinute, double open, double close) {
    }

    /** Third Fridays of March, June, September and December strictly after {@code from} and up to {@code to}. */
    public static List<LocalDate> quarterlyExpiries(LocalDate from, LocalDate to) {
        List<LocalDate> out = new ArrayList<>();
        for (int year = from.getYear(); year <= to.getYear(); year++) {
            for (int month = 3; month <= 12; month += 3) {
                LocalDate expiry = thirdFriday(year, month);
                if (expiry.isAfter(from) && !expiry.isAfter(to)) {
                    out.add(expiry);
                }
            }
        }
        return out;
    }

    public static LocalDate thirdFriday(int year, int month) {
        return LocalDate.of(year, month, 1).with(TemporalAdjusters.dayOfWeekInMonth(3, DayOfWeek.FRIDAY));
    }

    /** The next quarterly third Friday after an expiry. */
    static LocalDate nextExpiry(LocalDate expiry) {
        LocalDate next = expiry.plusMonths(3);
        return thirdFriday(next.getYear(), next.getMonthValue());
    }

    /** 09:30 New York on a date, as a UTC epoch minute. */
    public static long newYorkOpen(LocalDate date) {
        return date.atTime(LocalTime.of(9, 30)).atZone(Session.ZONE).toEpochSecond() / 60;
    }

    /**
     * The roll at one expiry, from the live bars around it (the day before to a few days after), or null when those
     * bars do not reach past the switch yet. The jump is measured or left for {@link #withEstimates}.
     */
    public static Roll find(LocalDate thirdFriday, List<Bar> barsAround) {
        // the expiry day is the Friday, or the Thursday, whose 09:29 bar is followed by a pause; with no pause on
        // either day the switch was immediate, on the Friday
        LocalDate day = thirdFriday;
        for (LocalDate candidate : List.of(thirdFriday, thirdFriday.minusDays(1))) {
            if (pausesAfter(barsAround, newYorkOpen(candidate) - 1)) {
                day = candidate;
                break;
            }
        }
        long cut = newYorkOpen(day);
        Bar old = null;
        Bar next = null;
        for (Bar b : barsAround) {
            if (b.utcMinute() < cut) {
                old = b;
            } else {
                next = b;
                break;
            }
        }
        if (old == null || next == null) {
            return null;
        }
        int gap = (int) (next.utcMinute() - old.utcMinute());
        boolean measured = gap <= MAX_MEASURED_GAP;
        return new Roll(day, next.utcMinute(), old.close(), next.open(), gap,
                measured ? next.open() - old.close() : Double.NaN, measured);
    }

    /** True when there is a bar at {@code minute} and the next bar comes more than MAX_MEASURED_GAP minutes later. */
    private static boolean pausesAfter(List<Bar> bars, long minute) {
        for (int i = 0; i < bars.size(); i++) {
            if (bars.get(i).utcMinute() == minute) {
                return i + 1 == bars.size() || bars.get(i + 1).utcMinute() - minute > MAX_MEASURED_GAP;
            }
        }
        return false;
    }

    /** The carry a measured roll implies: jump / old close per year, over the days to the next expiry. */
    public static Carry carry(Roll measured) {
        double days = nextExpiry(thirdFridayOf(measured.expiry())).toEpochDay() - thirdFridayOf(measured.expiry()).toEpochDay();
        return new Carry(measured.utcMinute(), measured.jump() / measured.oldClose() / days * 365);
    }

    /** Carry of a roll in the adjusted history (jump and old contract close known), expiring on {@code expiry}. */
    public static Carry carry(LocalDate expiry, long utcMinute, double jump, double oldClose) {
        double days = nextExpiry(expiry).toEpochDay() - expiry.toEpochDay();
        return new Carry(utcMinute, jump / oldClose / days * 365);
    }

    /**
     * Fills in the jumps that could not be measured, each from the carry nearest in time among {@code anchors} and the
     * measured rolls themselves. Rolls stay in time order.
     */
    public static List<Roll> withEstimates(List<Roll> rolls, List<Carry> anchors) {
        List<Carry> carries = new ArrayList<>(anchors);
        rolls.stream().filter(Roll::measured).map(LiveRolls::carry).forEach(carries::add);
        List<Roll> out = new ArrayList<>();
        for (Roll r : rolls) {
            if (r.measured() || carries.isEmpty()) {
                out.add(r.measured() ? r : new Roll(r.expiry(), r.utcMinute(), r.oldClose(), r.newOpen(), r.gapMinutes(), 0, false));
                continue;
            }
            Carry nearest = carries.stream()
                    .min(Comparator.comparingLong(c -> Math.abs(c.utcMinute() - r.utcMinute())))
                    .orElseThrow();
            LocalDate friday = thirdFridayOf(r.expiry());
            double days = nextExpiry(friday).toEpochDay() - friday.toEpochDay();
            double jump = Math.round(r.oldClose() * nearest.annualRate() * days / 365 / TICK) * TICK;
            out.add(new Roll(r.expiry(), r.utcMinute(), r.oldClose(), r.newOpen(), r.gapMinutes(), jump, false));
        }
        out.sort(Comparator.comparingLong(Roll::utcMinute));
        return out;
    }

    /**
     * The adjustment of a live bar so that it lines up with trade_1m_history's adjusted series (whose last contract
     * has adjustment 0): minus the jumps of every roll at or before it. Adjusted price = traded price + adjustment.
     */
    public static double adjustment(List<Roll> rolls, long utcMinute) {
        double total = 0;
        for (Roll r : rolls) {
            if (r.utcMinute() <= utcMinute) {
                total -= r.jump();
            }
        }
        return total;
    }

    /** The third Friday of the expiry's month (the expiry itself may be the Thursday before it). */
    private static LocalDate thirdFridayOf(LocalDate expiry) {
        return thirdFriday(expiry.getYear(), expiry.getMonthValue());
    }
}

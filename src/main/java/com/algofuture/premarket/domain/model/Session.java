package com.algofuture.premarket.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Trading sessions in New York time. Asia starts the evening before: a bar at or after 18:00 belongs to the next
 * trading date, so "before New York" for date D runs from 18:00 on the previous calendar day to 09:30 on D.
 * Bars from 16:00 to 18:00 (post-session and the daily break) belong to no session.
 */
public enum Session {
    ASIA(LocalTime.of(18, 0), LocalTime.of(3, 0)),
    LONDON(LocalTime.of(3, 0), LocalTime.of(8, 0)),
    PREMARKET(LocalTime.of(8, 0), LocalTime.of(9, 30)),
    NEW_YORK(LocalTime.of(9, 30), LocalTime.of(16, 0));

    public static final ZoneId ZONE = ZoneId.of("America/New_York");
    public static final LocalTime DAY_START = LocalTime.of(18, 0);
    /** Minutes in the regular session (09:30-16:00) and before it (18:00-09:30). */
    public static final int NEW_YORK_MINUTES = 390;
    public static final int BEFORE_NEW_YORK_MINUTES = 930;

    private final LocalTime start;
    private final LocalTime end;

    Session(LocalTime start, LocalTime end) {
        this.start = start;
        this.end = end;
    }

    public LocalTime start() {
        return start;
    }

    public LocalTime end() {
        return end;
    }

    /** Start inclusive, end exclusive; Asia wraps past midnight. */
    public boolean contains(LocalTime t) {
        return start.isBefore(end)
                ? !t.isBefore(start) && t.isBefore(end)
                : !t.isBefore(start) || t.isBefore(end);
    }

    public static Optional<Session> of(LocalTime t) {
        for (Session s : values()) {
            if (s.contains(t)) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }

    public static boolean isBeforeNewYork(LocalTime t) {
        return ASIA.contains(t) || LONDON.contains(t) || PREMARKET.contains(t);
    }

    /** The trading date a New York local bar time belongs to. */
    public static LocalDate tradingDate(LocalDateTime ny) {
        return ny.toLocalTime().isBefore(DAY_START) ? ny.toLocalDate() : ny.toLocalDate().plusDays(1);
    }

    /** Minute index inside the regular session: 0 at 09:30, 389 at 15:59; -1 outside it. */
    public static int newYorkMinute(LocalTime t) {
        return NEW_YORK.contains(t) ? minutesBetween(NEW_YORK.start, t) : -1;
    }

    /** Minute index before New York: 0 at 18:00, 929 at 09:29; -1 outside it. */
    public static int beforeNewYorkMinute(LocalTime t) {
        return isBeforeNewYork(t) ? Math.floorMod(minutesBetween(DAY_START, t), 1440) : -1;
    }

    /** "HH:mm" of a regular-session minute index. */
    public static String newYorkTime(int minute) {
        return NEW_YORK.start.plusMinutes(minute).toString();
    }

    /** "HH:mm" of a before-New-York minute index. */
    public static String beforeNewYorkTime(int minute) {
        return DAY_START.plusMinutes(minute).toString();
    }

    private static int minutesBetween(LocalTime a, LocalTime b) {
        return (b.toSecondOfDay() - a.toSecondOfDay()) / 60;
    }
}

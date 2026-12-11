package com.algofuture.premarket.domain.model;

import com.algofuture.premarket.domain.model.NewsType;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Historical CPI, NFP and FOMC days (csv: date,type,time_ny,source). A day with several releases gets the strongest
 * type (FOMC, then CPI, then NFP).
 */
public final class NewsCalendar {
    /** One release: date, type and New York time (HH:mm). */
    public record Event(LocalDate date, NewsType type, String time) {
    }

    private final Map<LocalDate, NewsType> days;
    private final List<Event> events;
    private final String fingerprint;

    public NewsCalendar(List<Event> events, String fingerprint) {
        Map<LocalDate, NewsType> byDay = new HashMap<>();
        events.forEach(e -> byDay.merge(e.date(), e.type(), NewsType::strongest));
        this.days = Map.copyOf(byDay);
        this.events = events.stream().sorted(Comparator.comparing(Event::date).thenComparing(Event::time)).toList();
        this.fingerprint = fingerprint;
    }

    public static NewsCalendar empty() {
        return new NewsCalendar(List.of(), "empty");
    }

    public static NewsCalendar parse(byte[] content) throws IOException {
        List<Event> events = new ArrayList<>();
        try (var in = new BufferedReader(new InputStreamReader(
                new java.io.ByteArrayInputStream(content), StandardCharsets.UTF_8))) {
            String header = in.readLine();
            if (header == null || !header.startsWith("date,type")) {
                throw new IOException("news calendar must start with date,type: " + header);
            }
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String[] f = line.split(",", -1);
                events.add(new Event(LocalDate.parse(f[0]), NewsType.parse(f[1]), f.length > 2 ? f[2] : ""));
            }
        }
        return new NewsCalendar(events, sha256(content));
    }

    public NewsType on(LocalDate date) {
        return days.getOrDefault(date, NewsType.NONE);
    }

    /** Releases from {@code from} to {@code to}, both included, in date and time order. */
    public List<Event> between(LocalDate from, LocalDate to) {
        return events.stream().filter(e -> !e.date().isBefore(from) && !e.date().isAfter(to)).toList();
    }

    public LocalDate firstDate() {
        return events.isEmpty() ? null : events.getFirst().date();
    }

    public LocalDate lastDate() {
        return events.isEmpty() ? null : events.getLast().date();
    }

    public String fingerprint() {
        return fingerprint;
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

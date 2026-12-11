package com.algofuture.premarket.infrastructure.adapter;

import com.algofuture.premarket.application.port.out.NewsCalendarPort;
import com.algofuture.premarket.domain.model.NewsCalendar;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.InputStream;

/**
 * The calendar shipped with the app (resource {@code premarket/news-calendar.csv}): CPI and NFP release days from the
 * BLS archives and FOMC announcement days from the Federal Reserve calendars, June 2010 to November 2025, each row
 * with its source URL.
 */
@ApplicationScoped
public class ClasspathNewsCalendarAdapter implements NewsCalendarPort {
    static final String RESOURCE = "/premarket/news-calendar.csv";

    @Override
    public NewsCalendar calendar() throws IOException {
        try (InputStream in = ClasspathNewsCalendarAdapter.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IOException("Missing resource " + RESOURCE);
            }
            return NewsCalendar.parse(in.readAllBytes());
        }
    }
}

package com.algofuture.premarket.domain.model;

import java.time.LocalDate;
import java.util.List;

/**
 * One premarket report: NQ and ES side by side, and the news of the day and of the week. The PDF follows its four
 * parts: premarket, historical behavior, today's plan, news.
 *
 * @param relativeStrength NQ % change minus ES % change before New York, null when a market has no data
 * @param today            news of the requested date: the request's items when it sent any, else the calendar's
 * @param week             calendar news from Monday to Friday of that week
 */
public record PremarketReport(
        LocalDate date,
        LocalDate dataFrom,
        LocalDate dataUntil,
        List<Report> instruments,
        Double relativeStrength,
        String strengthGroup,
        List<NewsEvent> today,
        List<NewsEvent> week,
        String newsSource,
        List<String> notes) {

    /** {@code time} is New York time (HH:mm), null when unknown. */
    public record NewsEvent(LocalDate date, String type, String time, String description) {
    }
}

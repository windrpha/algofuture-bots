package com.algofuture.premarket.application.port.out;

import com.algofuture.premarket.domain.model.NewsCalendar;

import java.io.IOException;

/** Historical CPI, NFP and FOMC days. */
public interface NewsCalendarPort {

    NewsCalendar calendar() throws IOException;
}

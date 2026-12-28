package com.algofuture.premarket.application.port.out;

import com.algofuture.premarket.domain.model.PremarketReport;

/** Where the scheduled premarket reports are sent (Telegram). */
public interface ReportDeliveryPort {

    /** Whether reports can actually be delivered (e.g. a bot token and chat are configured). */
    boolean configured();

    /** Sends the report as a PDF with a short caption; tells whether it was accepted. */
    boolean sendReport(PremarketReport report, String caption);

    /** Sends a plain text notice, e.g. why a scheduled report could not be built; tells whether it was accepted. */
    boolean sendNotice(String text);
}

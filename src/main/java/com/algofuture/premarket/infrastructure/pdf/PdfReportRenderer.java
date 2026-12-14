package com.algofuture.premarket.infrastructure.pdf;

import com.algofuture.premarket.domain.model.LevelName;
import com.algofuture.premarket.domain.model.PremarketReport;
import com.algofuture.premarket.domain.model.PremarketReport.NewsEvent;
import com.algofuture.premarket.domain.model.Report;
import com.algofuture.premarket.domain.model.Report.ExtremesStat;
import com.algofuture.premarket.domain.model.Report.LevelStat;
import com.algofuture.premarket.domain.model.Report.SessionRange;
import com.algofuture.premarket.domain.service.Zones;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Renders a {@link PremarketReport}: NQ on page 1 (with the news) and the S&P 500 on page 2, each a line with the last
 * price and how big the day is expected to be, a tall chart of 3-hour candles where the zones likely to be hit today
 * are drawn by how likely they are (labels over their bands), and a line with the 80% range and when the day's high or
 * low is usually made. Page 3: how to read the zones and how reliable the % has been. Updated to a time of the session
 * ({@link Report#intraday()}), the zones show their updated chance and the zones already reached are listed.
 */
public final class PdfReportRenderer {
    /** English day names, without locale data (the native image keeps only what it needs). */
    static final String[] DAYS = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};
    /** Room kept under the chart for the line with the 80% range. */
    static final float UNDER_CHART = 26;

    private PdfReportRenderer() {
    }

    public static String fileName(PremarketReport r) {
        String asOf = asOf(r);
        return "premarket-report-" + r.date() + (asOf == null ? "" : "-" + asOf.replace(":", "")) + ".pdf";
    }

    /** The time the zones were updated to, null for the report as of 09:29. */
    static String asOf(PremarketReport r) {
        return r.instruments().isEmpty() || r.instruments().getFirst().intraday() == null ? null
                : r.instruments().getFirst().intraday().asOf();
    }

    public static byte[] render(PremarketReport r) {
        String title = "Premarket report " + r.date();
        PdfLayout pdf = new PdfLayout(title);
        pdf.text(PdfLayout.LEFT, pdf.y() - 8, "PREMARKET REPORT - NOT A TRADING SIGNAL OR INVESTMENT ADVICE",
                pdf.regular, 7, PdfLayout.MUTED);
        pdf.space(12);
        String asOf = asOf(r);
        pdf.text(PdfLayout.LEFT, pdf.y() - 17, "NQ and S&P 500 - " + DAYS[r.date().getDayOfWeek().ordinal()] + " " + r.date()
                + (asOf == null ? "" : " - updated to " + asOf), pdf.bold, 17, PdfLayout.TEXT);
        pdf.space(26);
        news(pdf, r);
        for (int i = 0; i < r.instruments().size(); i++) {
            if (i > 0) {
                pdf.newPage();
            }
            instrument(pdf, r.instruments().get(i));
        }
        pdf.newPage();
        legend(pdf, asOf);
        trackRecord(pdf, r);
        return pdf.finish(title + " - NQ and S&P 500 - statistical context, not a trading signal or investment advice",
                r.toString());
    }

    private static void instrument(PdfLayout pdf, Report x) {
        float y = pdf.y();
        Report.Intraday now = x.intraday();
        String head = now == null
                ? String.format(Locale.ROOT, "%s   %s  (%+.2f%%)", name(x), price(x.referencePrice()), x.conditions().gapPct())
                : String.format(Locale.ROOT, "%s   %s at %s  (09:29: %s)", name(x), price(now.lastPrice()), now.asOf(),
                price(x.referencePrice()));
        pdf.text(PdfLayout.LEFT, y - 11, head, pdf.bold, 11.5f, PdfLayout.TEXT);
        SessionRange range = x.sessionRange();
        if (range != null) {
            String size = String.format(Locale.ROOT, "%s day: %.0f pts expected (bigger than %.0f%% of the last 250 days)",
                    dayWord(range.percentile()), range.expected(), range.percentile() * 100);
            pdf.text(PdfLayout.LEFT + PdfLayout.WIDTH - pdf.width(size, pdf.bold, 9), y - 10.5f, size, pdf.bold, 9,
                    range.percentile() >= 0.7 ? PdfLayout.DOWN : PdfLayout.TEXT);
        }
        pdf.space(16);
        List<String> under = new ArrayList<>();
        float lineHeight = 11;
        if (now != null) {
            under.add(String.format(Locale.ROOT, "New York so far: high %s, low %s", price(now.high()), price(now.low())));
            under.addAll(wrap(pdf, reached(x), PdfLayout.WIDTH));
        }
        float height = pdf.y() - PdfLayout.BOTTOM - UNDER_CHART - under.size() * lineHeight;    // the chart takes the rest
        PdfCharts.contextCandles(pdf, x, likelyZones(x), PdfLayout.LEFT, pdf.y(), PdfLayout.WIDTH, height);
        pdf.space(height + 2);
        for (String line : under) {
            pdf.text(PdfLayout.LEFT, pdf.y() - 9, line, pdf.regular, 8.2f, PdfLayout.TEXT);
            pdf.space(lineHeight);
        }
        List<String> facts = new ArrayList<>();
        if (range != null) {
            facts.add("80% range today " + price(range.rangeLow()) + " - " + price(range.rangeHigh()));
        }
        String windows = usualExtremeWindows(x.extremes());
        if (!windows.isEmpty()) {
            facts.add("High or low usually made " + windows);
        }
        pdf.text(PdfLayout.LEFT, pdf.y() - 9, String.join("   \u00b7   ", facts), pdf.regular, 8.2f, PdfLayout.TEXT);
        pdf.space(20);
    }

    private static void news(PdfLayout pdf, PremarketReport r) {
        String today = r.today().isEmpty() ? "none"
                : String.join(", ", r.today().stream().map(e -> e.type() + time(e)).toList());
        List<String> later = r.week().stream().filter(e -> e.date().isAfter(r.date()))
                .map(e -> e.type() + " " + DAYS[e.date().getDayOfWeek().ordinal()].substring(0, 3) + time(e)).toList();
        String line = "News today: " + today + (later.isEmpty() ? "" : "     Later this week: " + String.join(", ", later));
        pdf.text(PdfLayout.LEFT, pdf.y() - 9, line, pdf.bold, 8.5f, PdfLayout.TEXT);
        pdf.space(18);
    }

    /** "Reached by 10:30: Pre-New York high 25523.25 at 09:41, ..." or "No zone reached by 10:30". */
    static String reached(Report x) {
        List<String> parts = new ArrayList<>();
        for (Report.IntradayLevel l : x.intraday().levels()) {
            if (l.reachedAt() != null) {
                LevelStat level = x.levels().stream().filter(s -> s.key().equals(l.key())).findFirst().orElseThrow();
                parts.add(level.label() + " " + price(level.price()) + " (" + l.reachedAt() + ")");
            }
        }
        String asOf = x.intraday().asOf();
        return parts.isEmpty() ? "No zone reached by " + asOf : "Reached by " + asOf + ": " + String.join(", ", parts);
    }

    /** Splits {@code text} at ", " into lines no wider than {@code width} in the regular 8.2 pt font. */
    static List<String> wrap(PdfLayout pdf, String text, float width) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String part : text.split(", ")) {
            String next = line.isEmpty() ? part : line + ", " + part;
            if (!line.isEmpty() && pdf.width(next, pdf.regular, 8.2f) > width) {
                lines.add(line + ",");
                line = part;
            } else {
                line = next;
            }
        }
        lines.add(line);
        return lines;
    }

    /** How to read the page: the parts of a zone label, the level names and the marks on the chart. */
    private static void legend(PdfLayout pdf, String asOf) {
        float size = 7f;
        float row = size + 3.2f;
        float left = PdfLayout.LEFT;
        pdf.line(left, pdf.y(), left + PdfLayout.WIDTH, pdf.y(), PdfLayout.LINE, 0.6f);
        pdf.space(4);
        pdf.text(left, pdf.y() - 8, "HOW TO READ A ZONE", pdf.bold, 7, PdfLayout.MUTED);
        float sx = left + 112;
        String[] parts = {"50%", "26840.00", "Pre-New York high", "~10:31"};
        String[] meanings = {
                asOf == null
                        ? "chance that price reaches the level between 09:30 and 16:00 today (16 years of days, scaled to today's expected size)"
                        : "chance that price reaches the level between " + asOf + " and 16:00, updated from what the session did so far",
                "price of the level",
                "which level it is (names below)",
                "usual time of the first touch, on the days it was reached"};
        float x = sx;
        float[] starts = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            starts[i] = x;
            pdf.text(x, pdf.y() - 8, parts[i], i == 0 ? pdf.bold : pdf.regular, 8, i == 0 ? PdfLayout.ZONE_TEXT : PdfLayout.TEXT);
            x += pdf.width(parts[i], i == 0 ? pdf.bold : pdf.regular, 8) + 10;
        }
        pdf.space(13);
        for (int i = 0; i < parts.length; i++) {
            pdf.text(left, pdf.y() - size, parts[i], pdf.bold, size, PdfLayout.TEXT);
            pdf.text(left + 112, pdf.y() - size, meanings[i], pdf.regular, size, PdfLayout.MUTED);
            pdf.space(row);
        }
        pdf.space(3);
        String[][] names = {
                {"Pre-New York high / low", "highest / lowest price from 18:00 to 09:30 (Asia, London and premarket together)"},
                {"Previous day high / low", "yesterday's New York session, 09:30-16:00"},
                {"Week, month high / low", "this week's or this month's extreme so far; \"previous\": last week's or last month's"}};
        for (String[] n : names) {
            pdf.text(left, pdf.y() - size, n[0], pdf.bold, size, PdfLayout.TEXT);
            pdf.text(left + 112, pdf.y() - size, n[1], pdf.regular, size, PdfLayout.MUTED);
            pdf.space(row);
        }
        pdf.space(3);
        String[][] marks = {
                {"Orange line", "a zone, with its price tag on the right axis; the thicker and more orange, the likelier it is reached today (60% or more: bold)"},
                {"Blue box", "80% range: on 80% of past days of this expected size, the whole New York session (high and low) stayed inside"},
                {"Dotted line", (asOf == null ? "last price before 09:30" : "price at " + asOf) + " (dark tag); stripes: one session each (18:00 to 18:00); time axis: hour (NY) every 6 hours, then the session date"},
                {"BIG / NORMAL / SMALL day", "today's expected New York range against the last 250 days (BIG: top 30%, SMALL: bottom 30%)"}};
        for (String[] m : marks) {
            pdf.text(left, pdf.y() - size, m[0], pdf.bold, size, PdfLayout.TEXT);
            pdf.text(left + 112, pdf.y() - size, m[1], pdf.regular, size, PdfLayout.MUTED);
            pdf.space(row);
        }
        if (asOf != null) {
            pdf.space(3);
            pdf.text(left, pdf.y() - size, "Gray dashed line", pdf.bold, size, PdfLayout.TEXT);
            pdf.text(left + 112, pdf.y() - size, "a 09:29 zone already reached, with the time of the first touch; "
                    + "\"(was 61%)\": the zone's chance in the 09:29 report", pdf.regular, size, PdfLayout.MUTED);
            pdf.space(row);
            pdf.text(left, pdf.y() - size, "Updated %", pdf.bold, size, PdfLayout.TEXT);
            pdf.text(left + 112, pdf.y() - size, "re-estimated from the session so far (2016-2026, each year from earlier years only: "
                    + "said 50-60% -> reached 56%, said 80-90% -> reached ~80%); the table below is for the 09:29 %", pdf.regular, size, PdfLayout.MUTED);
            pdf.space(row);
        }
    }

    /**
     * The zones likely to be hit today ({@link Zones}), highest price first: the 09:29 ones, also when the report is
     * updated to a time of the session (the chart then marks those reached and shows the updated chance of the others).
     */
    static List<LevelStat> likelyZones(Report x) {
        List<Zones.Candidate<LevelStat>> candidates = x.levels().stream()
                .filter(l -> l.touch().value() != null && !l.side().equals("at price"))
                .map(l -> new Zones.Candidate<>(l, LevelName.valueOf(l.key()), l.price(), l.side().equals("above"),
                        l.touch().value(), Math.abs(l.distancePoints())))
                .toList();
        List<LevelStat> out = new ArrayList<>(Zones.likeliest(candidates, x.adr()).stream().map(Zones.Candidate::item).toList());
        out.sort(Comparator.comparingDouble(LevelStat::price).reversed());
        return out;
    }

    /** How reliable the zone % has been: per band of predicted chance, the share actually reached, NQ and ES. */
    private static void trackRecord(PdfLayout pdf, PremarketReport r) {
        List<Report> withRecord = r.instruments().stream().filter(x -> x.trackRecord() != null).toList();
        if (withRecord.isEmpty()) {
            return;
        }
        Report.TrackRecord first = withRecord.getFirst().trackRecord();
        float left = PdfLayout.LEFT;
        float size = 7f;
        pdf.space(5);
        pdf.line(left, pdf.y(), left + PdfLayout.WIDTH, pdf.y(), PdfLayout.LINE, 0.6f);
        pdf.space(4);
        String title = "HOW RELIABLE THE % HAS BEEN";
        pdf.text(left, pdf.y() - 8, title, pdf.bold, 7, PdfLayout.MUTED);
        pdf.text(left + pdf.width(title, pdf.bold, 7) + 8, pdf.y() - 8, "every day " + first.from() + " to " + first.to()
                + ", each with only earlier data: chance given to the zones shown vs. share reached",
                pdf.regular, size, PdfLayout.MUTED);
        pdf.space(12);
        float col = (PdfLayout.WIDTH - 112) / first.bands().size();
        for (int b = 0; b < first.bands().size(); b++) {
            Report.TrackBand band = first.bands().get(b);
            pdf.text(left + 112 + b * col, pdf.y() - size, String.format(Locale.ROOT, "zones at %.0f-%.0f%%", band.low() * 100,
                    band.high() * 100), pdf.bold, size, PdfLayout.TEXT);
        }
        pdf.space(size + 3.2f);
        for (Report x : withRecord) {
            pdf.text(left, pdf.y() - size, name(x), pdf.bold, size, PdfLayout.TEXT);
            List<Report.TrackBand> bands = x.trackRecord().bands();
            for (int b = 0; b < bands.size(); b++) {
                Report.TrackBand band = bands.get(b);
                String cell = band.n() == 0 ? "-" : String.format(Locale.ROOT, "said %.0f%%, reached %.0f%%",
                        band.predicted() * 100, band.touched() * 100);
                pdf.text(left + 112 + b * col, pdf.y() - size, cell, pdf.regular, size, PdfLayout.TEXT);
            }
            pdf.space(size + 3.2f);
        }
    }

    /** The two 30-minute windows where the similar days most often made their high or low, in time order. */
    static String usualExtremeWindows(ExtremesStat x) {
        if (x.n() == 0) {
            return "";
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < x.windows().size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingDouble((Integer i) -> -(value(x.highShare().get(i)) + value(x.lowShare().get(i)))));
        List<Integer> top = new ArrayList<>(order.subList(0, Math.min(2, order.size())));
        top.sort(Integer::compareTo);
        return String.join(" or ", top.stream().map(i -> x.windows().get(i)).toList());
    }

    static String dayWord(double percentile) {
        return percentile >= 0.7 ? "BIG" : percentile <= 0.3 ? "SMALL" : "NORMAL";
    }

    private static String time(NewsEvent e) {
        return e.time() == null || e.time().isEmpty() ? "" : " " + e.time();
    }

    private static String name(Report x) {
        return x.instrument().equals("ES") ? "S&P 500 (ES)" : "NQ";
    }

    private static double value(Double share) {
        return share == null ? 0 : share;
    }

    private static String price(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}

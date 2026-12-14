package com.algofuture.premarket.infrastructure.pdf;

import com.algofuture.premarket.domain.model.PremarketReport;
import com.algofuture.premarket.domain.model.PremarketReport.NewsEvent;
import com.algofuture.premarket.domain.model.Report;
import com.algofuture.premarket.domain.model.Report.Candle;
import com.algofuture.premarket.domain.model.Report.ConditionsView;
import com.algofuture.premarket.domain.model.Report.ExtremesStat;
import com.algofuture.premarket.domain.model.Report.GapStat;
import com.algofuture.premarket.domain.model.Report.LevelStat;
import com.algofuture.premarket.domain.model.Report.PathStat;
import com.algofuture.premarket.domain.model.Report.Probability;
import com.algofuture.premarket.domain.model.Report.Scenario;
import com.algofuture.premarket.domain.model.Report.SimilarDaysView;
import com.algofuture.premarket.domain.model.Report.SkippedCondition;
import com.algofuture.premarket.domain.model.Session;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfReportRendererTest {
    static final LocalDate DATE = LocalDate.of(2025, 10, 24);

    @Test
    void rendersNqThenEsThenTheLegend() throws Exception {
        byte[] pdf = PdfReportRenderer.render(report());

        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertEquals(3, doc.getNumberOfPages());
            assertTrue(textOf(doc, 1).contains("NQ   25466.75"));
            assertTrue(textOf(doc, 2).contains("S&P 500 (ES)"));
            assertTrue(textOf(doc, 3).contains("HOW TO READ A ZONE"));
            String text = new PDFTextStripper().getText(doc);
            for (String expected : List.of("NQ and S&P 500 - Friday 2025-10-24", "NQ   25466.75  (+0.85%)",
                    "S&P 500 (ES)", "NORMAL day: 610 pts expected (bigger than 55% of the last 250 days)",
                    "78%  25523.25  Pre-New York high  ~09:36", "80% range today", "High or low usually made 09:30-10:00",
                    "News today: CPI 08:30", "HOW RELIABLE THE % HAS BEEN", "said 70%, reached 72%", "Page 3 of 3")) {
                assertTrue(text.contains(expected), "missing: " + expected);
            }
            assertEquals("Premarket report 2025-10-24", doc.getDocumentInformation().getTitle());
        }
    }

    @Test
    void theSameReportGivesTheSameBytes() {
        assertArrayEquals(PdfReportRenderer.render(report()), PdfReportRenderer.render(report()));
    }

    @Test
    void zonesAreTheLikeliestPerSideWithinReachWithoutYesterdaysClose() {
        List<String> zones = PdfReportRenderer.likelyZones(instrument("NQ", 25466.75)).stream().map(LevelStat::key).toList();
        // above: the pre-New York high (the week high shares its price); below: the previous day high; yesterday's close
        // is never a zone, the previous day low (-467.75) and week low are beyond 1.2 average ranges (390 points)
        assertEquals(List.of("BEFORE_NY_HIGH", "PREVIOUS_DAY_HIGH"), zones);
    }

    @Test
    void updatedToATimeItShowsTheUpdatedChanceAndTheZonesReached() throws Exception {
        Report nq = instrument("NQ", 25466.75).withIntraday(new Report.Intraday("10:30", 25400.25, 25530.0, 25380.5, List.of(
                new Report.IntradayLevel("BEFORE_NY_HIGH", null, "09:41"),
                new Report.IntradayLevel("PREVIOUS_DAY_HIGH", 0.34, null))));
        Report es = instrument("ES", 6791.5).withIntraday(new Report.Intraday("10:30", 6790.0, 6800.0, 6780.0, List.of(
                new Report.IntradayLevel("BEFORE_NY_HIGH", 0.52, null),
                new Report.IntradayLevel("PREVIOUS_DAY_HIGH", 0.61, null))));
        PremarketReport r = report();
        PremarketReport updated = new PremarketReport(r.date(), r.dataFrom(), r.dataUntil(), List.of(nq, es),
                r.relativeStrength(), r.strengthGroup(), r.today(), r.week(), r.newsSource(), r.notes());

        assertEquals(PdfReportRenderer.likelyZones(instrument("NQ", 25466.75)), PdfReportRenderer.likelyZones(nq));
        assertEquals("premarket-report-2025-10-24-1030.pdf", PdfReportRenderer.fileName(updated));
        try (PDDocument doc = Loader.loadPDF(PdfReportRenderer.render(updated))) {
            String text = new PDFTextStripper().getText(doc);
            for (String expected : List.of("Friday 2025-10-24 - updated to 10:30", "NQ   25400.25 at 10:30",
                    "Reached by 10:30: Pre-New York high 25523.25 (09:41)", "New York so far: high 25530.00, low 25380.50", "No zone reached by 10:30",
                    "34%  25288.00  Previous day high  (was ", "Reached 09:41  25523.25  Pre-New York high  (was ",
                    "Gray dashed line", "At 10:30 25400.25", "between 10:30 and 16:00")) {
                assertTrue(text.contains(expected), "missing: " + expected);
            }
        }
    }

    @Test
    void dayWords() {
        assertEquals("BIG", PdfReportRenderer.dayWord(0.82));
        assertEquals("NORMAL", PdfReportRenderer.dayWord(0.55));
        assertEquals("SMALL", PdfReportRenderer.dayWord(0.2));
    }

    private static String textOf(PDDocument doc, int page) throws java.io.IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        return stripper.getText(doc);
    }

    static PremarketReport report() {
        return new PremarketReport(DATE, LocalDate.of(2010, 6, 8), LocalDate.of(2025, 11, 13),
                List.of(instrument("NQ", 25466.75), instrument("ES", 6791.5)), 0.1, "NQ and ES even",
                List.of(new NewsEvent(DATE, "CPI", "08:30", "September CPI")),
                List.of(new NewsEvent(LocalDate.of(2025, 10, 22), "FOMC", "14:00", null),
                        new NewsEvent(DATE, "CPI", "08:30", null)),
                "request", List.of("Only days before 2025-10-24 are compared."));
    }

    static Report instrument(String name, double ref) {
        List<String> times = new ArrayList<>();
        List<Double> median = new ArrayList<>();
        List<Double> p25 = new ArrayList<>();
        List<Double> p75 = new ArrayList<>();
        for (int m = 0; m < Session.NEW_YORK_MINUTES; m++) {
            times.add(Session.newYorkTime(m));
            median.add(ref + m * 0.1);
            p25.add(ref - 40 - m * 0.2);
            p75.add(ref + 40 + m * 0.3);
        }
        List<Candle> candles = new ArrayList<>();
        for (int i = 0; i < 62; i++) {
            double o = ref - 200 + i * 3;
            candles.add(new Candle(Session.beforeNewYorkTime(i * 15), o, o + 6, o - 4, o + (i % 3 == 0 ? -2 : 3)));
        }
        List<Candle> daily = new ArrayList<>();
        java.time.LocalDateTime start = DATE.minusDays(11).atTime(18, 0);
        for (int i = 0; i < 86; i++) {
            java.time.LocalDateTime t = start.plusHours(3L * i);
            double o = ref - 300 + i * 3;
            daily.add(new Candle(t.toLocalDate() + " " + t.toLocalTime(), o, o + 60, o - 50, o + (i % 2 == 0 ? 30 : -20)));
        }
        List<String> windows = new ArrayList<>();
        for (int w = 0; w < 13; w++) {
            windows.add(Session.newYorkTime(w * 30) + "-" + Session.newYorkTime(w * 30 + 30));
        }
        List<Double> shares = new ArrayList<>(Collections.nCopies(13, 0.04));
        shares.set(0, 0.3);
        double close = ref - 213.75;
        return new Report(name, DATE, ref, "09:29", 325.15, List.of(),
                new ConditionsView(0.85, "up", close, 247.25, 83.33, "high", "above yesterday's high", 0.1,
                        "NQ and ES even", "CPI", "request"),
                "Gap up (+0.85%) - opens above yesterday's high - news: CPI",
                new SimilarDaysView(50, false, 3759, LocalDate.of(2010, 9, 17), LocalDate.of(2025, 7, 15),
                        List.of("News type", "Gap type"), List.of(new SkippedCondition("NQ/ES relative strength", "no value for that day"))),
                List.of(new LevelStat("BEFORE_NY_HIGH", "Pre-New York high", ref + 56.5, 56.5, 0.22, "above",
                                new Probability(51, 0.78, false), "09:36", "09:30", "10:11", new Probability(40, 0.45, false), 0.55, 0.0),
                        new LevelStat("WEEK_HIGH", "Week high", ref + 56.5, 56.5, 0.22, "above",
                                new Probability(51, 0.71, false), "09:37", "09:31", "10:11", new Probability(36, 0.5, false), 0.5, 0.0),
                        new LevelStat("PREVIOUS_DAY_HIGH", "Previous day high", ref - 178.75, -178.75, -0.7, "below",
                                new Probability(51, 0.65, false), "09:33", "09:30", "10:02", new Probability(20, 0.55, true), 0.42, 0.03),
                        new LevelStat("PREVIOUS_DAY_CLOSE", "Previous day close", close, -213.75, -0.84, "below",
                                new Probability(51, 0.47, false), "09:53", "09:35", "10:24", new Probability(24, 0.5, true), 0.46, 0.04),
                        new LevelStat("PREVIOUS_WEEK_LOW", "Previous week low", ref - 1056.75, -1056.75, -4.15, "below",
                                new Probability(49, 0.0, false), null, null, null, new Probability(0, null, true), null, null),
                        new LevelStat("PREVIOUS_DAY_LOW", "Previous day low", ref - 467.75, -467.75, -1.84, "below",
                                new Probability(51, 0.16, false), "11:12", "10:42", "12:24", new Probability(8, 1.0, true), 0.0, 0.0)),
                new GapStat("up", 0.85, close, new Probability(51, 0.47, false), "09:53"),
                new ExtremesStat(50, false, windows, shares, shares, windows.getFirst(), windows.getFirst()),
                new Probability(50, 0.5, false), new PathStat(50, times, median, p25, p75),
                List.of(new Scenario("UP", "Up", new Probability(50, 0.4, false), List.of(ref + 220), List.of(ref - 90), "Closes more than 0.25 ADR above the open."),
                        new Scenario("RANGE", "Range", new Probability(50, 0.3, false), List.of(ref - 140, ref + 110), List.of(ref - 230, ref + 125), "Closes within 0.25 ADR of the open."),
                        new Scenario("DOWN", "Down", new Probability(50, 0.3, false), List.of(ref - 230), List.of(ref + 85), "Closes more than 0.25 ADR below the open.")),
                "UP", candles, daily, new Report.SessionRange(610, ref + 180, ref - 170, 3800, 0.55),
                new Report.TrackRecord(LocalDate.of(2021, 10, 24), LocalDate.of(2025, 10, 23), 990, List.of(
                        new Report.TrackBand(0, 0.2, 200, 0.14, 0.13), new Report.TrackBand(0.2, 0.4, 725, 0.31, 0.35),
                        new Report.TrackBand(0.4, 0.6, 888, 0.5, 0.5), new Report.TrackBand(0.6, 0.8, 929, 0.7, 0.72),
                        new Report.TrackBand(0.8, 1.0, 948, 0.9, 0.89))), null);
    }
}

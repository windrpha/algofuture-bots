package com.algofuture.premarket.infrastructure.pdf;

import com.algofuture.premarket.domain.model.Report;
import com.algofuture.premarket.domain.model.Report.Candle;
import com.algofuture.premarket.domain.model.Report.LevelStat;
import com.algofuture.premarket.domain.model.Report.Probability;
import com.algofuture.premarket.domain.model.Report.Scenario;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The report's charts, drawn as PDF vectors in a box given by its top-left corner ({@code x}, {@code top}) and size.
 * PDF coordinates grow upwards, so every chart maps prices with its own {@link Scale}.
 */
final class PdfCharts {
    static final float AXIS = 6.5f;

    private PdfCharts() {
    }

    /** A point on a chart's time axis, in candle slots from its start, with a label. */
    record Mark(float position, String label) {
    }

    /**
     * What a candlestick chart shows: the candles and their positions on the time axis (in slots), how many slots the
     * axis has, session boundaries and time labels, where the plan's lines start, the width of the label column,
     * whether zone labels carry the full detail, and whether the last candle is partial (drawn as an outline).
     */
    record CandleChart(List<Candle> candles, float[] positions, int slots, List<Mark> sessions, List<Mark> ticks,
                       float planFrom, float labelWidth, boolean detailed, boolean lastPartial, boolean showRange) {
    }

    /**
     * Section 1: 3-hour candles over the last sessions and the day so far (its last candle outlined), with the
     * likeliest zones labelled in full and the typical session high and low from the day's first candle on. A dotted
     * line marks each session start (18:00), labelled with its trading date.
     */
    static void contextCandles(PdfLayout pdf, Report r, List<LevelStat> zones, float x, float top, float w, float h) {
        List<Candle> candles = r.contextCandles();
        float[] positions = new float[candles.size()];
        List<Mark> sessions = new ArrayList<>();
        List<Mark> ticks = new ArrayList<>();
        String today = r.date().toString();
        float todayStart = candles.size();
        for (int i = 0; i < positions.length; i++) {
            positions[i] = i;
            String[] t = candles.get(i).time().split(" ");
            if (t[1].equals("18:00")) {
                String tradingDate = java.time.LocalDate.parse(t[0]).plusDays(1).toString();
                boolean isToday = tradingDate.equals(today);
                if (isToday) {
                    todayStart = i;
                }
                sessions.add(new Mark(i, ""));
                ticks.add(new Mark(i + 4, isToday ? "Today" : shortDate(tradingDate)));
            }
        }
        CandleChart spec = new CandleChart(candles, positions, candles.size() + 1, sessions, ticks,
                todayStart, 180, true, true, true);
        candleChart(pdf, r, spec, zones, null, x, top, w, h);
    }

    /**
     * Candles with the liquidity zones drawn behind them as bands whose color gets stronger with the chance of a
     * touch (grey: few similar days), the last price, and the plan's target and invalidation when {@code plan} is set.
     * Labels sit on the right, pushed apart, with a thin line back to their price when moved.
     */
    static void candleChart(PdfLayout pdf, Report r, CandleChart spec, List<LevelStat> zones, Scenario plan,
                            float x, float top, float w, float h) {
        List<Candle> candles = spec.candles();
        double lo = r.referencePrice();
        double hi = r.referencePrice();
        for (Candle c : candles) {
            lo = Math.min(lo, c.low());
            hi = Math.max(hi, c.high());
        }
        for (LevelStat z : zones) {
            lo = Math.min(lo, z.price());
            hi = Math.max(hi, z.price());
        }
        Report.SessionRange range = spec.showRange() ? r.sessionRange() : null;
        if (range != null) {
            lo = Math.min(lo, range.rangeLow());
            hi = Math.max(hi, range.rangeHigh());
        }
        if (plan != null) {
            for (double v : plan.targets()) {
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
            for (double v : plan.invalidations()) {
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
        }
        Scale s = new Scale(lo, hi, x + 40, top - 4, w - 40 - spec.labelWidth(), h - 18);
        s.priceGrid(pdf, 5);
        int slots = spec.slots();
        pdf.dash(2, 2);
        for (Mark m : spec.sessions()) {
            float sx = s.x(m.position(), slots);
            if (sx > s.x0 + 1) {
                pdf.line(sx, s.top, sx, s.bottom(), PdfLayout.LINE, 0.6f);
            }
            pdf.text(sx + 2, s.top - 7, m.label(), pdf.regular, AXIS, PdfLayout.MUTED);
        }
        pdf.dash(0, 0);
        float lastEnd = Float.NEGATIVE_INFINITY;
        for (Mark m : spec.ticks()) {      // a label that would touch the previous one is left out
            float lw = pdf.width(m.label(), pdf.regular, AXIS);
            float tx = s.x(m.position(), slots) - lw / 2;
            if (tx < lastEnd + 4) {
                continue;
            }
            pdf.text(tx, s.bottom() - 9, m.label(), pdf.regular, AXIS, PdfLayout.MUTED);
            lastEnd = tx + lw;
        }

        // zones first, behind the candles: the likelier, the thicker and more orange the band
        List<Label> labelList = new ArrayList<>();
        for (LevelStat z : zones) {
            float zy = s.y(z.price());
            double p = z.touch().value() == null ? 0 : z.touch().value();
            float half = spec.detailed() ? (float) (1 + 3.5 * p) : Math.max(1.2f, (float) (s.h * 0.006));
            pdf.fillRect(s.x0, zy - half, s.right() - s.x0, 2 * half, zoneColor(z.touch()));
            boolean likely = p >= 0.6;
            labelList.add(new Label(zy, zoneLabel(z, spec.detailed()), likely ? PdfLayout.ZONE_TEXT : PdfLayout.TEXT,
                    spec.detailed() && likely));
        }
        if (plan != null) {
            float planX = s.x(spec.planFrom(), slots);
            for (double v : plan.targets()) {
                float ty = s.y(v);
                pdf.line(planX, ty, s.right(), ty, PdfLayout.UP, 1.2f);
                labelList.add(new Label(ty, "Target " + price(v), PdfLayout.UP, true));
            }
            for (double v : plan.invalidations()) {
                float iy = s.y(v);
                pdf.line(planX, iy, s.right(), iy, PdfLayout.DOWN, 1.2f);
                labelList.add(new Label(iy, "Invalidation " + price(v), PdfLayout.DOWN, true));
            }
        }

        if (range != null) {
            // today's 80% range (size forecast), shaded from the day's first candle to the right edge
            float rx = s.x(spec.planFrom(), slots);
            float rangeTop = s.y(range.rangeHigh());
            float rangeBottom = s.y(range.rangeLow());
            pdf.fillRect(rx, rangeBottom, s.right() - rx, rangeTop - rangeBottom, PdfLayout.BAND);
        }

        float slotWidth = (s.right() - s.x0) / slots;
        float body = Math.max(1f, slotWidth * 0.62f);
        for (int i = 0; i < candles.size(); i++) {
            Candle c = candles.get(i);
            float cx = s.x(spec.positions()[i] + 0.5f, slots);
            Rgb color = c.close() >= c.open() ? PdfLayout.UP : PdfLayout.DOWN;
            float y1 = s.y(Math.max(c.open(), c.close()));
            float y0 = s.y(Math.min(c.open(), c.close()));
            if (spec.lastPartial() && i == candles.size() - 1) {
                // the day so far: an outlined candle, so it reads as unfinished
                pdf.line(cx, s.y(c.low()), cx, y0, color, 0.8f);
                pdf.line(cx, y1, cx, s.y(c.high()), color, 0.8f);
                float bh = Math.max(0.6f, y1 - y0);
                pdf.line(cx - body / 2, y0, cx + body / 2, y0, color, 0.8f);
                pdf.line(cx - body / 2, y0 + bh, cx + body / 2, y0 + bh, color, 0.8f);
                pdf.line(cx - body / 2, y0, cx - body / 2, y0 + bh, color, 0.8f);
                pdf.line(cx + body / 2, y0, cx + body / 2, y0 + bh, color, 0.8f);
                continue;
            }
            pdf.line(cx, s.y(c.low()), cx, s.y(c.high()), color, 0.6f);
            pdf.fillRect(cx - body / 2, y0, body, Math.max(0.6f, y1 - y0), color);
        }
        float refY = s.y(r.referencePrice());
        pdf.dash(1.5f, 2);
        pdf.line(s.x0, refY, s.right(), refY, PdfLayout.TEXT, 0.5f);
        pdf.dash(0, 0);
        labelList.add(new Label(refY, "Last " + price(r.referencePrice()), PdfLayout.TEXT, true));

        // labels on the right, top down, pushed apart and kept inside the chart
        float gap = spec.detailed() ? 11f : 8.2f;
        labelList.sort(Comparator.comparingDouble(Label::y).reversed());
        float[] ys = new float[labelList.size()];
        float previous = s.top + gap;
        for (int i = 0; i < ys.length; i++) {
            ys[i] = Math.min(labelList.get(i).y(), previous - gap);
            previous = ys[i];
        }
        float overflow = ys.length == 0 ? 0 : s.bottom() - ys[ys.length - 1];
        for (int i = 0; i < ys.length; i++) {
            Label l = labelList.get(i);
            float ly = overflow > 0 ? ys[i] + overflow : ys[i];
            float lx = s.right() + (spec.detailed() ? 12 : 5);
            if (spec.detailed() && Math.abs(ly - l.y()) > 1) {
                pdf.line(s.right(), l.y(), lx - 2, ly, PdfLayout.MUTED, 0.4f);
            }
            pdf.text(lx, ly - 2.3f, l.text(), l.strong() ? pdf.bold : pdf.regular, spec.detailed() ? 7.4f : 6.4f, l.color());
        }
    }

    /** "2026-10-15" as "Oct 15". */
    private static String shortDate(String isoDate) {
        String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
        java.time.LocalDate d = java.time.LocalDate.parse(isoDate);
        return months[d.getMonthValue() - 1] + " " + d.getDayOfMonth();
    }

    /** "63%  26768.25  Previous week low  ~09:32" (detailed) or "Previous week low 26768.25 - 63%". */
    private static String zoneLabel(LevelStat z, boolean detailed) {
        String touch = z.touch().value() == null ? "-" : String.format(Locale.ROOT, "%.0f%%", z.touch().value() * 100);
        if (!detailed) {
            return z.label() + " " + price(z.price()) + " - " + touch;
        }
        return touch + "  " + price(z.price()) + "  " + z.label() + (z.typicalTime() == null ? "" : "  ~" + z.typicalTime());
    }

    /** Stronger color for a likelier touch: under 40%, 40-70%, 70% and more. */
    static Rgb zoneColor(Probability touch) {
        double p = touch.value() == null ? 0 : touch.value();
        return p >= 0.7 ? PdfLayout.ZONE_HIGH : p >= 0.4 ? PdfLayout.ZONE_MID : PdfLayout.ZONE_LOW;
    }

    static String price(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }


    private record Label(float y, String text, Rgb color, boolean strong) {
    }

    /** Maps prices to y and slots or minutes to x inside a plot area. */
    private static final class Scale {
        final double yMin;
        final double yMax;
        final float x0;
        final float top;
        final float w;
        final float h;

        Scale(double lo, double hi, float x0, float top, float w, float h) {
            double pad = Math.max((hi - lo) * 0.06, 0.5);
            this.yMin = lo - pad;
            this.yMax = hi + pad;
            this.x0 = x0;
            this.top = top;
            this.w = w;
            this.h = h;
        }

        float x(double position, double total) {
            return (float) (x0 + position / total * w);
        }

        float y(double price) {
            return (float) (top - (yMax - price) / (yMax - yMin) * h);
        }

        float right() {
            return x0 + w;
        }

        float bottom() {
            return top - h;
        }

        void priceGrid(PdfLayout pdf, int count) {
            for (double v : ticks(yMin, yMax, count)) {
                float gy = y(v);
                pdf.line(x0, gy, right(), gy, PdfLayout.LINE, 0.4f);
                String label = String.format(Locale.ROOT, "%.0f", v);
                pdf.text(x0 - 3 - pdf.width(label, pdf.regular, AXIS), gy - 2.2f, label, pdf.regular, AXIS, PdfLayout.MUTED);
            }
        }
    }

    static List<Double> ticks(double lo, double hi, int count) {
        double raw = (hi - lo) / count;
        double magnitude = Math.pow(10, Math.floor(Math.log10(raw)));
        double step = magnitude;
        for (double m : new double[]{1, 2, 2.5, 5, 10}) {
            if (m * magnitude >= raw) {
                step = m * magnitude;
                break;
            }
        }
        List<Double> out = new ArrayList<>();
        for (double v = Math.ceil(lo / step) * step; v <= hi; v += step) {
            out.add(v);
        }
        return out;
    }
}

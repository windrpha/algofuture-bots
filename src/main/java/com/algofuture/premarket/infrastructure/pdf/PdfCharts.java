package com.algofuture.premarket.infrastructure.pdf;

import com.algofuture.premarket.domain.model.Report;
import com.algofuture.premarket.domain.model.Report.Candle;
import com.algofuture.premarket.domain.model.Report.LevelStat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The report's candle chart, drawn as PDF vectors in a box given by its top-left corner ({@code x}, {@code top}) and
 * size, in the style of a trading platform on white: sessions in alternate shading, the price axis on the right with a
 * colored tag per zone and for the last price, zones as lines whose width and color follow their chance, their labels
 * over the chart on the left. PDF coordinates grow upwards, so prices are mapped by a {@link Scale}.
 */
final class PdfCharts {
    static final float AXIS = 6.5f;
    /** Width of the price axis on the right. */
    static final float AXIS_WIDTH = 50;
    static final float LABEL_SIZE = 8.6f;
    static final float TAG_SIZE = 7f;

    private PdfCharts() {
    }

    /** A point on the time axis, in candle slots from its start, with a label. */
    record Mark(float position, String label) {
    }

    /**
     * 3-hour candles over the last sessions and the day so far (its last candle outlined), the likeliest zones, the
     * last price and today's 80% range from the day's first candle on.
     */
    static void contextCandles(PdfLayout pdf, Report r, List<LevelStat> zones, float x, float top, float w, float h) {
        List<Candle> candles = r.contextCandles();
        List<Integer> sessionStarts = new ArrayList<>();
        List<Mark> ticks = new ArrayList<>();
        List<Mark> hours = new ArrayList<>();
        String today = r.date().toString();
        int todayStart = candles.size();
        for (int i = 0; i < candles.size(); i++) {
            String[] t = candles.get(i).time().split(" ");
            if (t[1].equals("00:00") || t[1].equals("06:00") || t[1].equals("12:00") || t[1].equals("18:00")) {
                hours.add(new Mark(i, t[1]));
            }
            if (t[1].equals("18:00")) {
                String tradingDate = java.time.LocalDate.parse(t[0]).plusDays(1).toString();
                boolean isToday = tradingDate.equals(today);
                if (isToday) {
                    todayStart = i;
                }
                sessionStarts.add(i);
                ticks.add(new Mark(i + 4, isToday ? "Today" : shortDate(tradingDate)));
            }
        }
        int slots = candles.size() + 1;

        double last = r.intraday() == null ? r.referencePrice() : r.intraday().lastPrice();
        String lastLabel = r.intraday() == null ? "Last " : "At " + r.intraday().asOf() + " ";
        double lo = Math.min(r.referencePrice(), last);
        double hi = Math.max(r.referencePrice(), last);
        for (Candle c : candles) {
            lo = Math.min(lo, c.low());
            hi = Math.max(hi, c.high());
        }
        for (LevelStat z : zones) {
            lo = Math.min(lo, z.price());
            hi = Math.max(hi, z.price());
        }
        Report.SessionRange range = r.sessionRange();
        if (range != null) {
            lo = Math.min(lo, range.rangeLow());
            hi = Math.max(hi, range.rangeHigh());
        }
        Scale s = new Scale(lo, hi, x, top - 4, w - AXIS_WIDTH, h - 26);

        // sessions in alternate shading, newest white, then the 80% range over today
        for (int k = sessionStarts.size() - 2; k >= 0; k -= 2) {
            float from = s.x(sessionStarts.get(k), slots);
            float to = s.x(sessionStarts.get(k + 1), slots);
            pdf.fillRect(from, s.bottom(), to - from, s.h, PdfLayout.SESSION);
        }
        if (!sessionStarts.isEmpty() && sessionStarts.size() % 2 == 0 && sessionStarts.getFirst() > 0) {
            float to = s.x(sessionStarts.getFirst(), slots);
            pdf.fillRect(s.x0, s.bottom(), to - s.x0, s.h, PdfLayout.SESSION);
        }
        if (range != null) {
            float rx = s.x(todayStart, slots);
            pdf.fillRect(rx, s.y(range.rangeLow()), s.right() - rx, s.y(range.rangeHigh()) - s.y(range.rangeLow()), PdfLayout.BAND);
        }
        List<Float> tagYs = new ArrayList<>();
        zones.forEach(z -> tagYs.add(s.y(z.price())));
        tagYs.add(s.y(last));
        s.priceGrid(pdf, Math.max(6, (int) (s.h / 22)), tagYs);
        // a tick and a light line every 6 hours, labelled with the time; the session's date on a second row
        float hourEnd = Float.NEGATIVE_INFINITY;
        for (Mark m : hours) {
            float hx = s.x(m.position(), slots);
            if (hx > s.x0 + 1) {
                pdf.line(hx, s.bottom(), hx, s.top, PdfLayout.GRID, 0.3f);
            }
            pdf.line(hx, s.bottom(), hx, s.bottom() - 2.5f, PdfLayout.MUTED, 0.5f);
            String label = m.label().substring(0, 2);
            float lw = pdf.width(label, pdf.regular, 5.6f);
            if (hx - lw / 2 < hourEnd + 2) {        // a short session (holiday): leave out a label that would touch
                continue;
            }
            pdf.text(hx - lw / 2, s.bottom() - 9, label, pdf.regular, 5.6f, PdfLayout.MUTED);
            hourEnd = hx + lw / 2;
        }
        pdf.line(s.right(), s.bottom(), s.right(), s.top, PdfLayout.LINE, 0.6f);
        pdf.line(s.x0, s.bottom(), s.right(), s.bottom(), PdfLayout.LINE, 0.6f);
        float lastEnd = Float.NEGATIVE_INFINITY;
        for (Mark m : ticks) {      // a label that would touch the previous one is left out
            float lw = pdf.width(m.label(), pdf.bold, AXIS);
            float tx = s.x(m.position(), slots) - lw / 2;
            if (tx < lastEnd + 4) {
                continue;
            }
            pdf.text(tx, s.bottom() - 18, m.label(), pdf.bold, AXIS, PdfLayout.MUTED);
            lastEnd = tx + lw;
        }

        // zones: a line across the chart, wider and more orange when likelier; updated to a time, a zone already
        // reached is a gray dashed line with the time it was reached
        List<Label> labels = new ArrayList<>();
        List<Label> tags = new ArrayList<>();
        for (LevelStat z : zones) {
            float zy = s.y(z.price());
            Report.IntradayLevel now = intraday(r, z);
            if (now != null && now.reachedAt() != null) {
                pdf.dash(4, 3);
                pdf.line(s.x0, zy, s.right(), zy, PdfLayout.MUTED, 0.9f);
                pdf.dash(0, 0);
                labels.add(new Label(zy, "Reached " + now.reachedAt() + "  " + price(z.price()) + "  " + z.label()
                        + morning(z), PdfLayout.MUTED, false, PdfLayout.MUTED));
                tags.add(new Label(zy, price(z.price()), PdfLayout.WHITE, true, PdfLayout.MUTED));
                continue;
            }
            Double updated = now == null ? null : now.probability();
            double p = updated != null ? updated : z.touch().value() == null ? 0 : z.touch().value();
            Rgb color = zoneColor(p);
            pdf.line(s.x0, zy, s.right(), zy, color, (float) (0.8 + 2.4 * p));
            String text = updated == null ? zoneLabel(z)
                    : String.format(Locale.ROOT, "%.0f%%  %s  %s%s", updated * 100, price(z.price()), z.label(), morning(z));
            labels.add(new Label(zy, text, p >= 0.6 ? PdfLayout.ZONE_TEXT : PdfLayout.TEXT, p >= 0.6, color));
            tags.add(new Label(zy, price(z.price()), p >= 0.4 ? PdfLayout.WHITE : PdfLayout.TEXT, true, color));
        }

        float slotWidth = (s.right() - s.x0) / slots;
        float body = Math.max(1f, slotWidth * 0.66f);
        for (int i = 0; i < candles.size(); i++) {
            Candle c = candles.get(i);
            float cx = s.x(i + 0.5f, slots);
            Rgb color = c.close() >= c.open() ? PdfLayout.UP : PdfLayout.DOWN;
            float y1 = s.y(Math.max(c.open(), c.close()));
            float y0 = s.y(Math.min(c.open(), c.close()));
            float bh = Math.max(0.6f, y1 - y0);
            if (i == candles.size() - 1) {
                // the day so far: an outlined candle, so it reads as unfinished
                pdf.line(cx, s.y(c.low()), cx, y0, color, 0.8f);
                pdf.line(cx, y0 + bh, cx, s.y(c.high()), color, 0.8f);
                pdf.fillRect(cx - body / 2, y0, body, bh, PdfLayout.WHITE);
                pdf.line(cx - body / 2, y0, cx + body / 2, y0, color, 0.8f);
                pdf.line(cx - body / 2, y0 + bh, cx + body / 2, y0 + bh, color, 0.8f);
                pdf.line(cx - body / 2, y0, cx - body / 2, y0 + bh, color, 0.8f);
                pdf.line(cx + body / 2, y0, cx + body / 2, y0 + bh, color, 0.8f);
                continue;
            }
            pdf.line(cx, s.y(c.low()), cx, s.y(c.high()), color, 0.7f);
            pdf.fillRect(cx - body / 2, y0, body, bh, color);
        }

        float refY = s.y(last);
        pdf.dash(1.5f, 2);
        pdf.line(s.x0, refY, s.right(), refY, PdfLayout.TEXT, 0.6f);
        pdf.dash(0, 0);
        labels.add(new Label(refY, lastLabel + price(last), PdfLayout.TEXT, true, PdfLayout.TEXT));
        tags.add(new Label(refY, price(last), PdfLayout.WHITE, true, PdfLayout.TEXT));

        overlayLabels(pdf, s, labels);
        axisTags(pdf, s, tags);
    }

    /**
     * Labels over the chart, on the left, each just above its own line on a white box so it reads over the candles.
     * A label that would cover one already placed moves right, past it, instead of away from its line.
     */
    private static void overlayLabels(PdfLayout pdf, Scale s, List<Label> labels) {
        float height = LABEL_SIZE + 4;
        List<float[]> placed = new ArrayList<>();      // x, bottom, width of each box
        for (Label l : byHeight(labels)) {
            PdfFont font = l.strong() ? pdf.bold : pdf.regular;
            float w = pdf.width(l.text(), font, LABEL_SIZE) + 10;
            float bottom = Math.max(s.bottom() + 2, Math.min(l.y() + 3, s.top - 2 - height));
            float x = s.x0 + 6;
            boolean moved = true;
            while (moved) {
                moved = false;
                for (float[] b : placed) {
                    if (x < b[0] + b[2] + 6 && x + w + 6 > b[0] && bottom < b[1] + height && bottom + height > b[1]) {
                        x = b[0] + b[2] + 8;
                        moved = true;
                    }
                }
            }
            placed.add(new float[]{x, bottom, w});
            pdf.fillRect(x, bottom, w, height, PdfLayout.WHITE);
            pdf.fillRect(x, bottom, 2.5f, height, l.mark());
            pdf.text(x + 6, bottom + 3.6f, l.text(), font, LABEL_SIZE, l.color());
        }
    }

    /** A colored price tag per line on the price axis, pushed apart so they never overlap. */
    private static void axisTags(PdfLayout pdf, Scale s, List<Label> tags) {
        float height = TAG_SIZE + 4;
        float[] bottoms = stack(tags, l -> l.y() - height / 2, height + 1, s.top - height, s.bottom());
        List<Label> sorted = byHeight(tags);
        float x = s.right() + 1;
        for (int i = 0; i < bottoms.length; i++) {
            Label l = sorted.get(i);
            pdf.fillRect(x, bottoms[i], AXIS_WIDTH - 2, height, l.mark());
            pdf.text(x + 4, bottoms[i] + 3.2f, l.text(), pdf.bold, TAG_SIZE, l.color());
        }
    }

    /**
     * Box bottoms for labels, highest first: each where it wants to be, pushed down so no two are closer than
     * {@code step}, kept under {@code ceiling}, and moved back up together when the last one would fall under
     * {@code floor}.
     */
    private static float[] stack(List<Label> labels, java.util.function.ToDoubleFunction<Label> wanted, float step,
                                 float ceiling, float floor) {
        List<Label> sorted = byHeight(labels);
        float[] bottoms = new float[sorted.size()];
        float limit = ceiling + step;
        for (int i = 0; i < bottoms.length; i++) {
            bottoms[i] = Math.min((float) wanted.applyAsDouble(sorted.get(i)), limit - step);
            limit = bottoms[i];
        }
        for (int i = bottoms.length - 1; i >= 0; i--) {
            float min = i == bottoms.length - 1 ? floor : bottoms[i + 1] + step;
            bottoms[i] = Math.max(bottoms[i], min);
        }
        return bottoms;
    }

    private static List<Label> byHeight(List<Label> labels) {
        List<Label> sorted = new ArrayList<>(labels);
        sorted.sort(Comparator.comparingDouble(Label::y).reversed());
        return sorted;
    }

    /** "2026-10-15" as "Oct 15". */
    private static String shortDate(String isoDate) {
        String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
        java.time.LocalDate d = java.time.LocalDate.parse(isoDate);
        return months[d.getMonthValue() - 1] + " " + d.getDayOfMonth();
    }

    /** "63%  26768.25  Previous week low  ~09:32". */
    private static String zoneLabel(LevelStat z) {
        String touch = z.touch().value() == null ? "-" : String.format(Locale.ROOT, "%.0f%%", z.touch().value() * 100);
        return touch + "  " + price(z.price()) + "  " + z.label() + (z.typicalTime() == null ? "" : "  ~" + z.typicalTime());
    }

    /** The zone's state at the report's time (matched by price: one zone per price), or null when not updated. */
    private static Report.IntradayLevel intraday(Report r, LevelStat z) {
        if (r.intraday() == null) {
            return null;
        }
        java.util.Map<String, Double> prices = new java.util.HashMap<>();
        r.levels().forEach(l -> prices.put(l.key(), l.price()));
        return r.intraday().levels().stream().filter(l -> Double.valueOf(z.price()).equals(prices.get(l.key())))
                .findFirst().orElse(null);
    }

    /** "  (was 61%)": the chance at 09:29. */
    private static String morning(LevelStat z) {
        return z.touch().value() == null ? "" : String.format(Locale.ROOT, "  (was %.0f%%)", z.touch().value() * 100);
    }

    /** Stronger orange for a likelier touch: under 40%, 40-60%, 60% and more. */
    static Rgb zoneColor(double p) {
        return p >= 0.6 ? PdfLayout.ZONE_HIGH : p >= 0.4 ? PdfLayout.ZONE_MID : PdfLayout.ZONE_LOW;
    }

    static String price(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    /** A label or tag at height {@code y}: its text and text color, bold or not, and the color of its line. */
    private record Label(float y, String text, Rgb color, boolean strong, Rgb mark) {
    }

    /** Maps prices to y and slots to x inside the plot area. */
    private static final class Scale {
        final double yMin;
        final double yMax;
        final float x0;
        final float top;
        final float w;
        final float h;

        Scale(double lo, double hi, float x0, float top, float w, float h) {
            double pad = Math.max((hi - lo) * 0.05, 0.5);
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

        /** Light horizontal grid with the prices on the right axis. */
        /** {@code tagYs}: heights of the price tags, under which a grid price is not written. */
        void priceGrid(PdfLayout pdf, int count, List<Float> tagYs) {
            List<Double> major = ticks(yMin, yMax, count);
            if (major.size() > 1) {             // an unlabelled line halfway between labelled ones
                double half = (major.get(1) - major.get(0)) / 2;
                for (double v = major.getFirst() - half; v <= yMax; v += 2 * half) {
                    if (v >= yMin) {
                        pdf.line(x0, y(v), right(), y(v), PdfLayout.GRID, 0.2f);
                    }
                }
            }
            for (double v : major) {
                float gy = y(v);
                pdf.line(x0, gy, right(), gy, PdfLayout.GRID, 0.4f);
                if (tagYs.stream().anyMatch(t -> Math.abs(t - gy) < TAG_SIZE + 3)) {
                    continue;
                }
                String label = v == Math.rint(v) ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.2f", v);
                pdf.text(right() + 5, gy - 2.2f, label, pdf.regular, AXIS, PdfLayout.MUTED);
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

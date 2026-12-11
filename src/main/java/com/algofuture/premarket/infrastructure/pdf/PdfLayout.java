package com.algofuture.premarket.infrastructure.pdf;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/**
 * A small flowing layout on top of {@link PdfDocument}: Letter pages, a cursor that moves down, headings, wrapped
 * paragraphs and tables, a new page when the next block does not fit, and "page X of Y" footers at the end. The
 * output is byte-for-byte repeatable: no dates, and the document ID comes from the content.
 */
final class PdfLayout {
    static final float PAGE_WIDTH = 612;
    static final float PAGE_HEIGHT = 792;
    static final float MARGIN = 44;
    static final float LEFT = MARGIN;
    static final float WIDTH = PAGE_WIDTH - 2 * MARGIN;
    static final float TOP = PAGE_HEIGHT - MARGIN;
    static final float BOTTOM = MARGIN + 18;

    static final Rgb TEXT = Rgb.hex(0x1a2130);
    static final Rgb WHITE = Rgb.hex(0xffffff);
    static final Rgb MUTED = Rgb.hex(0x5f6a7c);
    static final Rgb LINE = Rgb.hex(0xd8dde5);
    static final Rgb ACCENT = Rgb.hex(0x2457c5);
    static final Rgb UP = Rgb.hex(0x089981);
    static final Rgb DOWN = Rgb.hex(0xe5323f);
    /** Shading of every other session on the candle chart, and its grid. */
    static final Rgb SESSION = Rgb.hex(0xf3f5f8);
    static final Rgb GRID = Rgb.hex(0xe9ecf1);
    static final Rgb HIGHLIGHT = Rgb.hex(0xeef3fd);
    static final Rgb BAND = Rgb.hex(0xd6e1f6);
    static final Rgb TRACK = Rgb.hex(0xeef0f4);
    /** Liquidity zones: a stronger orange for a likelier touch (70% and more, 40-70%, under 40%). */
    static final Rgb ZONE_HIGH = Rgb.hex(0xee7a12);
    static final Rgb ZONE_MID = Rgb.hex(0xf3a456);
    static final Rgb ZONE_LOW = Rgb.hex(0xf7cfa6);
    /** Label color of a zone likely to be hit (60% or more). */
    static final Rgb ZONE_TEXT = Rgb.hex(0xb4530a);

    final PdfFont regular = PdfFont.REGULAR;
    final PdfFont bold = PdfFont.BOLD;

    private final PdfDocument doc = new PdfDocument(PAGE_WIDTH, PAGE_HEIGHT);
    private final String title;
    private StringBuilder out;
    private float y;

    /** A table cell: text, optional color and weight, a "small sample" tag, or a bar (share of the widest bar). */
    record Cell(String text, Rgb color, boolean strong, boolean smallSample, Double bar) {
        static Cell of(String text) {
            return new Cell(text, null, false, false, null);
        }

        static Cell strong(String text) {
            return new Cell(text, null, true, false, null);
        }

        static Cell colored(String text, Rgb color) {
            return new Cell(text, color, false, false, null);
        }
    }

    PdfLayout(String title) {
        this.title = title;
        newPage();
    }

    float y() {
        return y;
    }

    void space(float points) {
        y -= points;
    }

    /** Starts a new page when fewer than {@code height} points are left. */
    void ensure(float height) {
        if (y - height < BOTTOM) {
            newPage();
        }
    }

    void newPage() {
        out = doc.newPage();
        y = TOP;
    }

    void heading(String text) {
        ensure(60);
        space(6);
        text(LEFT, y - 12, text, bold, 12.5f, TEXT);
        space(20);
    }

    void paragraph(String text, PdfFont font, float size, Rgb color) {
        for (String line : wrap(text, font, size, WIDTH)) {
            ensure(size + 4);
            text(LEFT, y - size, line, font, size, color);
            space(size + 3.5f);
        }
    }

    void bullet(String text, float size) {
        List<String> lines = wrap(text, regular, size, WIDTH - 12);
        for (int i = 0; i < lines.size(); i++) {
            ensure(size + 4);
            if (i == 0) {
                text(LEFT + 2, y - size, "-", regular, size, MUTED);
            }
            text(LEFT + 12, y - size, lines.get(i), regular, size, MUTED);
            space(size + 3.5f);
        }
    }

    /**
     * A table with a header row; cells wrap inside their column. {@code highlight} is a row index to shade, or -1.
     * A row never splits across pages; the header repeats on a new page.
     */
    void table(String[] header, float[] widths, List<Cell[]> rows, int highlight, float size) {
        float pad = 4;
        float headerHeight = size + 2 * pad + 2;
        ensure(headerHeight + rowHeight(rows.isEmpty() ? null : rows.getFirst(), widths, size, pad));
        drawHeader(header, widths, size, pad);
        for (int r = 0; r < rows.size(); r++) {
            Cell[] row = rows.get(r);
            float h = rowHeight(row, widths, size, pad);
            if (y - h < BOTTOM) {
                newPage();
                drawHeader(header, widths, size, pad);
            }
            if (r == highlight) {
                fillRect(LEFT, y - h, WIDTH, h, HIGHLIGHT);
            }
            float x = LEFT;
            for (int c = 0; c < row.length; c++) {
                drawCell(row[c], x + pad, y - pad, widths[c] - 2 * pad, size);
                x += widths[c];
            }
            space(h);
            line(LEFT, y, LEFT + WIDTH, y, LINE, 0.6f);
        }
        space(6);
    }

    private void drawHeader(String[] header, float[] widths, float size, float pad) {
        float x = LEFT;
        float h = size + 2 * pad + 2;
        for (int c = 0; c < header.length; c++) {
            text(x + pad, y - pad - size + 1, header[c].toUpperCase(), bold, size - 1.5f, MUTED);
            x += widths[c];
        }
        space(h);
        line(LEFT, y, LEFT + WIDTH, y, LINE, 0.8f);
    }

    private float rowHeight(Cell[] row, float[] widths, float size, float pad) {
        if (row == null) {
            return size + 2 * pad;
        }
        int lines = 1;
        for (int c = 0; c < row.length; c++) {
            Cell cell = row[c];
            if (cell.bar() == null) {
                float w = widths[c] - 2 * pad - (cell.smallSample() ? tagWidth(size) : 0);
                lines = Math.max(lines, wrap(cell.text(), cell.strong() ? bold : regular, size, w).size());
            }
        }
        return lines * (size + 3) + 2 * pad - 2;
    }

    private void drawCell(Cell cell, float x, float top, float width, float size) {
        Rgb color = cell.color() == null ? TEXT : cell.color();
        if (cell.bar() != null) {
            float track = width - 32;
            fillRect(x, top - size + 1, Math.max(0.5f, (float) (track * cell.bar())), size - 2, color);
            text(x + track + 4, top - size + 1, cell.text(), regular, size, TEXT);
            return;
        }
        PdfFont font = cell.strong() ? bold : regular;
        float textWidth = width - (cell.smallSample() ? tagWidth(size) : 0);
        List<String> lines = wrap(cell.text(), font, size, textWidth);
        float lineY = top - size + 1;
        for (String line : lines) {
            text(x, lineY, line, font, size, color);
            lineY -= size + 3;
        }
        if (cell.smallSample()) {      // on the last line, right after its text
            float tx = x + width(lines.getLast(), font, size) + 4;
            text(tx, lineY + size + 3, "small sample", bold, size - 1.5f, DOWN);
        }
    }

    private float tagWidth(float size) {
        return width("small sample", bold, size - 1.5f) + 6;
    }

    // ---- drawing primitives (PDF coordinates: y grows upwards)

    void text(float x, float baseline, String text, PdfFont font, float size, Rgb color) {
        out.append("BT /").append(font.resource).append(' ').append(PdfDocument.num(size)).append(" Tf ")
                .append(color.operator("rg")).append(' ').append(PdfDocument.num(x)).append(' ')
                .append(PdfDocument.num(baseline)).append(" Td ").append(PdfDocument.literal(text)).append(" Tj ET\n");
    }

    void line(float x1, float y1, float x2, float y2, Rgb color, float width) {
        out.append(color.operator("RG")).append(' ').append(PdfDocument.num(width)).append(" w ")
                .append(PdfDocument.num(x1)).append(' ').append(PdfDocument.num(y1)).append(" m ")
                .append(PdfDocument.num(x2)).append(' ').append(PdfDocument.num(y2)).append(" l S\n");
    }

    void fillRect(float x, float yBottom, float w, float h, Rgb color) {
        out.append(color.operator("rg")).append(' ').append(PdfDocument.num(x)).append(' ')
                .append(PdfDocument.num(yBottom)).append(' ').append(PdfDocument.num(w)).append(' ')
                .append(PdfDocument.num(h)).append(" re f\n");
    }

    /** A line through the points, stroked. */
    void polyline(List<float[]> points, Rgb color, float width) {
        if (points.size() < 2) {
            return;
        }
        out.append(color.operator("RG")).append(' ').append(PdfDocument.num(width)).append(" w ");
        path(points);
        out.append("S\n");
    }

    /** A closed shape through the points, filled. */
    void fillPolygon(List<float[]> points, Rgb color) {
        if (points.size() < 3) {
            return;
        }
        out.append(color.operator("rg")).append(' ');
        path(points);
        out.append("h f\n");
    }

    private void path(List<float[]> points) {
        for (int i = 0; i < points.size(); i++) {
            out.append(PdfDocument.num(points.get(i)[0])).append(' ').append(PdfDocument.num(points.get(i)[1]))
                    .append(i == 0 ? " m " : " l ");
        }
    }

    /** Dashed lines from now on ({@code on} = 0 goes back to solid). */
    void dash(float on, float off) {
        out.append(on == 0 ? "[] 0 d\n" : "[" + PdfDocument.num(on) + " " + PdfDocument.num(off) + "] 0 d\n");
    }

    float width(String text, PdfFont font, float size) {
        return font.width(text, size);
    }

    List<String> wrap(String text, PdfFont font, float size, float maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (width(candidate, font, size) <= maxWidth || current.isEmpty()) {
                current.setLength(0);
                current.append(candidate);
            } else {
                lines.add(current.toString());
                current.setLength(0);
                current.append(word);
            }
        }
        lines.add(current.toString());
        return lines;
    }

    /** Adds the footers and returns the PDF bytes; {@code identity} (the report's content) seeds the document ID. */
    byte[] finish(String footer, String identity) {
        int pages = doc.pageCount();
        for (int i = 0; i < pages; i++) {
            out = doc.page(i);
            String right = "Page " + (i + 1) + " of " + pages;
            text(LEFT, MARGIN - 8, footer, regular, 7.5f, MUTED);
            text(LEFT + WIDTH - width(right, regular, 7.5f), MARGIN - 8, right, regular, 7.5f, MUTED);
        }
        return doc.write(title, id(identity));
    }

    private static byte[] id(String identity) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            byte[] id = new byte[16];
            System.arraycopy(digest, 0, id, 0, 16);
            return id;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

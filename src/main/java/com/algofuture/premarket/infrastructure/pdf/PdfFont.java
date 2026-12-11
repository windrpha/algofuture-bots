package com.algofuture.premarket.infrastructure.pdf;

/**
 * The two standard PDF fonts the report uses. Viewers always have them, so nothing is embedded. Text is written in
 * WinAnsiEncoding; the widths (1/1000 em) are Adobe's Helvetica metrics (AFM) for codes 32-126, plus the en dash
 * and the middle dot. Any other character prints as '?'.
 */
enum PdfFont {
    REGULAR("F1", "Helvetica", new int[]{
            278, 278, 355, 556, 556, 889, 667, 222, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556,
            556, 556, 556, 556, 278, 278, 584, 584, 584, 556, 1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667,
            556, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556, 222, 556,
            556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556, 556, 556, 333, 500, 278, 556, 500, 722,
            500, 500, 500, 334, 260, 334, 584}),
    BOLD("F2", "Helvetica-Bold", new int[]{
            278, 333, 474, 556, 556, 889, 722, 278, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556,
            556, 556, 556, 556, 333, 333, 584, 584, 584, 611, 975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722,
            611, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556, 278, 556,
            611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611, 611, 611, 389, 556, 333, 611, 556, 778,
            556, 556, 500, 389, 280, 389, 584});

    static final char EN_DASH = 0x96;
    static final char MIDDLE_DOT = 0xB7;

    final String resource;
    final String baseFont;
    private final int[] widths;

    PdfFont(String resource, String baseFont, int[] widths) {
        this.resource = resource;
        this.baseFont = baseFont;
        this.widths = widths;
    }

    /** The WinAnsi code of a character (as a char), with close replacements; '?' when it has none. */
    static char encode(char c) {
        if (c >= 32 && c <= 126) {
            return c;
        }
        return switch (c) {
            case '–' -> EN_DASH;
            case '·' -> MIDDLE_DOT;
            case '−', '—' -> '-';
            case '‘', '’' -> '\'';
            case '“', '”' -> '"';
            case ' ' -> ' ';
            default -> '?';
        };
    }

    /** Width in points of text at a font size. */
    float width(String text, float size) {
        int units = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = encode(text.charAt(i));
            units += c == EN_DASH ? 556 : c == MIDDLE_DOT ? 278 : widths[c - 32];
        }
        return units / 1000f * size;
    }
}

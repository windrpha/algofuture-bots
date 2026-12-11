package com.algofuture.premarket.infrastructure.pdf;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;

/**
 * A minimal PDF 1.4 writer: pages of content-stream operators (compressed), the two standard Helvetica fonts, a
 * title and a document ID. Plain Java with no java.awt, so it works in the native image without the AWT extension.
 * The same pages, title and ID always give the same bytes.
 */
final class PdfDocument {
    private final float width;
    private final float height;
    private final List<StringBuilder> pages = new ArrayList<>();

    PdfDocument(float width, float height) {
        this.width = width;
        this.height = height;
    }

    /** Adds a page and returns its content stream, to append operators to. */
    StringBuilder newPage() {
        StringBuilder page = new StringBuilder(16 * 1024);
        pages.add(page);
        return page;
    }

    int pageCount() {
        return pages.size();
    }

    StringBuilder page(int index) {
        return pages.get(index);
    }

    /** A PDF string literal of text already in WinAnsi codes (see {@link PdfFont#encode}). */
    static String literal(String text) {
        StringBuilder out = new StringBuilder(text.length() + 2).append('(');
        for (int i = 0; i < text.length(); i++) {
            char c = PdfFont.encode(text.charAt(i));
            if (c == '(' || c == ')' || c == '\\') {
                out.append('\\');
            }
            out.append(c);
        }
        return out.append(')').toString();
    }

    /** A number for an operator: two decimals at most, no trailing zeros. */
    static String num(double v) {
        String s = String.format(Locale.ROOT, "%.2f", v);
        s = s.indexOf('.') >= 0 ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
        return s.equals("-0") ? "0" : s;
    }

    byte[] write(String title, byte[] id) {
        // objects: 1 catalog, 2 page tree, 3-4 fonts, 5 info, then a page and its content stream for each page
        int count = 5 + 2 * pages.size();
        List<byte[]> objects = new ArrayList<>(count);
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            kids.append(6 + 2 * i).append(" 0 R ");
        }
        objects.add(ascii("<< /Type /Catalog /Pages 2 0 R >>"));
        objects.add(ascii("<< /Type /Pages /Kids [" + kids.toString().trim() + "] /Count " + pages.size() + " >>"));
        for (PdfFont font : PdfFont.values()) {
            objects.add(ascii("<< /Type /Font /Subtype /Type1 /BaseFont /" + font.baseFont
                    + " /Encoding /WinAnsiEncoding >>"));
        }
        objects.add(latin1("<< /Title " + literal(title) + " >>"));
        String resources = "<< /Font << /" + PdfFont.REGULAR.resource + " 3 0 R /" + PdfFont.BOLD.resource + " 4 0 R >> >>";
        for (int i = 0; i < pages.size(); i++) {
            objects.add(ascii("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + num(width) + " " + num(height)
                    + "] /Resources " + resources + " /Contents " + (7 + 2 * i) + " 0 R >>"));
            byte[] content = deflate(latin1(pages.get(i).toString()));
            ByteArrayOutputStream stream = new ByteArrayOutputStream(content.length + 64);
            stream.writeBytes(ascii("<< /Length " + content.length + " /Filter /FlateDecode >>\nstream\n"));
            stream.writeBytes(content);
            stream.writeBytes(ascii("\nendstream"));
            objects.add(stream.toByteArray());
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
        out.writeBytes(ascii("%PDF-1.4\n"));
        out.writeBytes(new byte[]{'%', (byte) 0xe2, (byte) 0xe3, (byte) 0xcf, (byte) 0xd3, '\n'});   // binary marker
        long[] offsets = new long[count + 1];
        for (int i = 0; i < count; i++) {
            offsets[i + 1] = out.size();
            out.writeBytes(ascii((i + 1) + " 0 obj\n"));
            out.writeBytes(objects.get(i));
            out.writeBytes(ascii("\nendobj\n"));
        }
        long xref = out.size();
        StringBuilder table = new StringBuilder("xref\n0 " + (count + 1) + "\n0000000000 65535 f \n");
        for (int i = 1; i <= count; i++) {
            table.append(String.format(Locale.ROOT, "%010d 00000 n \n", offsets[i]));
        }
        String hex = HexFormat.of().formatHex(id);
        table.append("trailer\n<< /Size ").append(count + 1).append(" /Root 1 0 R /Info 5 0 R /ID [<").append(hex)
                .append("> <").append(hex).append(">] >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        out.writeBytes(ascii(table.toString()));
        return out.toByteArray();
    }

    private static byte[] deflate(byte[] data) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(data);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(data.length / 3 + 64);
            byte[] buffer = new byte[8192];
            while (!deflater.finished()) {
                out.write(buffer, 0, deflater.deflate(buffer));
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    /** Content streams and the title hold WinAnsi codes as chars 0-255, written one byte each. */
    private static byte[] latin1(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }
}

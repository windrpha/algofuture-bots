package com.algofuture.premarket.infrastructure.pdf;

/** A color for the PDF (java.awt.Color is not usable in the native image without the AWT extension). */
record Rgb(int r, int g, int b) {
    static Rgb hex(int rgb) {
        return new Rgb(rgb >> 16 & 0xff, rgb >> 8 & 0xff, rgb & 0xff);
    }

    /** "r g b" in the 0-1 range, followed by the operator ("rg" for fill, "RG" for stroke). */
    String operator(String op) {
        return PdfDocument.num(r / 255.0) + " " + PdfDocument.num(g / 255.0) + " " + PdfDocument.num(b / 255.0) + " " + op;
    }
}

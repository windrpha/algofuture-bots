package com.algofuture.premarket.domain.model;

import java.util.Locale;

/** News category of a day. Declaration order is the priority when a day has several (FOMC first). */
public enum NewsType {
    FOMC("FOMC"),
    CPI("CPI"),
    NFP("NFP"),
    OTHER("Other"),
    NONE("None");

    private final String label;

    NewsType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** True for the categories the historical calendar knows. */
    public boolean inCalendar() {
        return this == FOMC || this == CPI || this == NFP;
    }

    public NewsType strongest(NewsType other) {
        return other.ordinal() < ordinal() ? other : this;
    }

    /** CPI, NFP, FOMC, OTHER or NONE, any case. */
    public static NewsType parse(String value) {
        if (value == null || value.isBlank()) {
            return NONE;
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "CPI" -> CPI;
            case "NFP" -> NFP;
            case "FOMC" -> FOMC;
            case "NONE" -> NONE;
            case "OTHER" -> OTHER;
            default -> throw new IllegalArgumentException(
                    "Invalid news type: " + value + " (use CPI, NFP, FOMC, OTHER or NONE)");
        };
    }
}

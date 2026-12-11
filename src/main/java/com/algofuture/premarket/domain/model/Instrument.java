package com.algofuture.premarket.domain.model;

import java.util.Locale;

public enum Instrument {
    NQ, ES;

    /** Roll-adjusted history file written by tools/adjust_rolls.py. */
    public String historyFile() {
        return name() + "_1m_2010-2025_adjusted.csv.gz";
    }

    public static Instrument parse(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Missing instrument (NQ or ES)");
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid instrument: " + value + " (use NQ or ES)");
        }
    }
}

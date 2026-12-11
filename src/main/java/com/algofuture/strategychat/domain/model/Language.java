package com.algofuture.strategychat.domain.model;

import java.util.Arrays;

/**
 * The language the trader reads. Rules never depend on it: only the text the chat shows and the wording of Claude's
 * doubts change. Adding a language means one more {@code ChatText} implementation and its eval cases.
 */
public enum Language {
    ES("es"), EN("en");

    private final String code;

    Language(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** "es", "en" (any case); anything else, including null, is Spanish. */
    public static Language fromCode(String code) {
        return Arrays.stream(values()).filter(l -> l.code.equalsIgnoreCase(code == null ? "" : code.strip()))
                .findFirst().orElse(ES);
    }
}

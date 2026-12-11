package com.algofuture.strategychat.domain.service;

import com.algofuture.strategychat.domain.model.ChatSession.FrozenRules;
import com.algofuture.strategychat.domain.model.Rules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Freezing: the rules as canonical JSON (keys sorted, no spaces, whole numbers without decimals) and its SHA-256.
 * The same rules always give the same hash, so a result can always be traced to the exact rules that produced it.
 */
public final class RuleFreezer {

    /** Bumped whenever the meaning of a field changes, so old hashes never collide with new rules. */
    static final int VERSION = 2;

    private RuleFreezer() {
    }

    public static FrozenRules freeze(Rules rules) {
        String json = "{\"version\":" + VERSION + ",\"rules\":" + object(new TreeMap<>(rules.toJson())) + "}";
        return new FrozenRules(json, sha256(json));
    }

    private static String object(Map<String, Object> m) {
        StringBuilder s = new StringBuilder("{");
        m.forEach((k, v) -> s.append(s.length() > 1 ? "," : "").append(string(k)).append(':').append(value(v)));
        return s.append('}').toString();
    }

    private static String value(Object v) {
        if (v instanceof List<?> list) {
            StringBuilder s = new StringBuilder("[");
            list.forEach(x -> s.append(s.length() > 1 ? "," : "").append(value(x)));
            return s.append(']').toString();
        }
        return v instanceof Number ? v.toString() : string(v.toString());
    }

    /** Values are enum names, "HH:MM" times and field names; quotes and backslashes are escaped anyway. */
    private static String string(String s) {
        return '"' + s.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

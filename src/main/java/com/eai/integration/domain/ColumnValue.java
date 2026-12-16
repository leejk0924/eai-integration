package com.eai.integration.domain;

import java.nio.charset.StandardCharsets;

public final class ColumnValue {

    public static final int MAX_BYTES = 100;
    private static final String ELLIPSIS = "...";

    private ColumnValue() {
    }

    public static boolean fits(String value) {
        return value.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }

    public static String fit(String value) {
        if (value == null || fits(value)) {
            return value;
        }
        int limit = MAX_BYTES - ELLIPSIS.length();
        StringBuilder result = new StringBuilder();
        int bytes = 0;
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            int size = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8).length;
            if (bytes + size > limit) {
                break;
            }
            result.appendCodePoint(codePoint);
            bytes += size;
            i += Character.charCount(codePoint);
        }
        return result + ELLIPSIS;
    }
}

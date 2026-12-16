package com.eai.integration.domain;

import java.util.Locale;

public final class OrderId {

    private static final int MAX_NUMBER = 999;

    private OrderId() {
    }

    public static String next(String current) {
        if (current == null) {
            return "A001";
        }
        char letter = current.charAt(0);
        int number = Integer.parseInt(current.substring(1));
        if (number < MAX_NUMBER) {
            return format(letter, number + 1);
        }
        if (letter == 'Z') {
            throw new IllegalStateException("발급 가능한 ORDER_ID를 모두 사용했다: " + current);
        }
        return format((char) (letter + 1), 1);
    }

    private static String format(char letter, int number) {
        return String.format(Locale.ROOT, "%c%03d", letter, number);
    }
}

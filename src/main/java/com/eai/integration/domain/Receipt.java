package com.eai.integration.domain;

import java.nio.charset.StandardCharsets;

public record Receipt(String fileName, String content) {

    private static final String LINE_BREAK = "\n";
    private static final String MISSING = "미기재";

    public Receipt {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("영수증 파일명이 비어 있다");
        }
    }

    public static Receipt of(String applicantName, Order order) {
        if (applicantName == null || applicantName.isBlank()) {
            throw new IllegalArgumentException("지원자 이름이 비어 있다");
        }
        String content = String.join(LINE_BREAK,
                "[영수증]",
                "주문번호: " + singleLine(order.orderId()),
                "주문자: " + singleLine(order.name()),
                "배송지: " + singleLine(order.address()),
                "상품번호: " + singleLine(order.itemId()),
                "상품명: " + singleLine(order.itemName()),
                "결제금액: " + singleLine(order.price())) + LINE_BREAK;
        return new Receipt(applicantName + "_" + order.orderId() + ".txt", content);
    }

    public byte[] bytes() {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    private static String singleLine(String value) {
        if (value == null || value.isBlank()) {
            return MISSING;
        }
        return value.replaceAll("\\R+", " ").strip();
    }
}

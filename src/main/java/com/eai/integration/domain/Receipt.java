package com.eai.integration.domain;

import java.nio.charset.StandardCharsets;

public record Receipt(String fileName, String content) {

    private static final String LINE_BREAK = "\n";

    public static Receipt of(String applicantName, Order order) {
        String content = String.join(LINE_BREAK,
                "[영수증]",
                "주문번호: " + order.orderId(),
                "주문자: " + order.name(),
                "배송지: " + order.address(),
                "상품번호: " + order.itemId(),
                "상품명: " + order.itemName(),
                "결제금액: " + order.price()) + LINE_BREAK;
        return new Receipt(applicantName + "_" + order.orderId() + ".txt", content);
    }

    public byte[] bytes() {
        return content.getBytes(StandardCharsets.UTF_8);
    }
}

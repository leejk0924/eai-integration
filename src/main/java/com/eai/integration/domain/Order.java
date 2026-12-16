package com.eai.integration.domain;

public record Order(
        String orderId,
        String userId,
        String itemId,
        String name,
        String address,
        String itemName,
        String price,
        OrderStatus status) {
}

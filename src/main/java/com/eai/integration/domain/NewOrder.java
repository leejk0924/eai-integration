package com.eai.integration.domain;

public record NewOrder(
        String userId,
        String itemId,
        String name,
        String address,
        String itemName,
        String price,
        OrderStatus status) {
}

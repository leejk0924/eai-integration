package com.eai.integration.domain;

import java.util.regex.Pattern;

public record NewOrder(
        String userId,
        String itemId,
        String name,
        String address,
        String itemName,
        String price,
        OrderStatus status) {

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    public NewOrder {
        userId = ColumnValue.fit(userId);
        itemId = ColumnValue.fit(itemId);
        name = ColumnValue.fit(name);
        address = ColumnValue.fit(address);
        itemName = ColumnValue.fit(itemName);
        price = ColumnValue.fit(price);
    }

    public static NewOrder from(OrderItem item, OrderHeader header) {
        String name = header == null ? null : header.name();
        String address = header == null ? null : header.address();
        return new NewOrder(item.userId(), item.itemId(), name, address, item.itemName(), item.price(), statusOf(item, header));
    }

    private static OrderStatus statusOf(OrderItem item, OrderHeader header) {
        if (item.userId() != null && !ColumnValue.fits(item.userId())) {
            return OrderStatus.INVALID_ITEM;
        }
        if (item.itemId() == null || item.itemName() == null || item.price() == null || !NUMBER.matcher(item.price()).matches()
                || !ColumnValue.fits(item.price())) {
            return OrderStatus.INVALID_ITEM;
        }
        return header == null ? OrderStatus.CUSTOMER_NOT_FOUND : OrderStatus.RECEIVED;
    }
}

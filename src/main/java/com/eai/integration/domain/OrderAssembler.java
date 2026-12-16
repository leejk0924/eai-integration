package com.eai.integration.domain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class OrderAssembler {

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private OrderAssembler() {
    }

    public static List<NewOrder> assemble(ParsedOrderFile file) {
        Map<String, OrderHeader> headers = new HashMap<>();
        for (OrderHeader header : file.headers()) {
            if (header.userId() != null) {
                headers.putIfAbsent(header.userId(), header);
            }
        }
        return file.items().stream().map(item -> assemble(item, headers.get(item.userId()))).toList();
    }

    private static NewOrder assemble(OrderItem item, OrderHeader header) {
        String name = header == null ? null : header.name();
        String address = header == null ? null : header.address();
        return new NewOrder(
                ColumnValue.fit(item.userId()),
                ColumnValue.fit(item.itemId()),
                ColumnValue.fit(name),
                ColumnValue.fit(address),
                ColumnValue.fit(item.itemName()),
                ColumnValue.fit(item.price()),
                statusOf(item, header));
    }

    private static OrderStatus statusOf(OrderItem item, OrderHeader header) {
        if (item.itemId() == null || item.itemName() == null || item.price() == null || !NUMBER.matcher(item.price()).matches()
                || !ColumnValue.fits(item.price())) {
            return OrderStatus.INVALID_ITEM;
        }
        return header == null ? OrderStatus.CUSTOMER_NOT_FOUND : OrderStatus.RECEIVED;
    }
}

package com.eai.integration.domain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class OrderAssembler {

    private OrderAssembler() {
    }

    public static List<NewOrder> assemble(ParsedOrderFile file) {
        Map<String, OrderHeader> headers = new HashMap<>();
        for (OrderHeader header : file.headers()) {
            if (header.userId() != null) {
                headers.putIfAbsent(header.userId(), header);
            }
        }
        return file.items().stream().map(item -> NewOrder.from(item, headers.get(item.userId()))).toList();
    }
}

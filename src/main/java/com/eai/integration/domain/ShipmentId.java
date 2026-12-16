package com.eai.integration.domain;

public final class ShipmentId {

    private ShipmentId() {
    }

    public static String next(String current) {
        return OrderId.next(current);
    }
}

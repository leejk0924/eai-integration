package com.eai.integration.domain;

public final class ShipmentId {

    private ShipmentId() {
    }

    public static String next(String current) {
        try {
            return OrderId.next(current);
        } catch (IllegalStateException e) {
            throw new IllegalStateException("발급 가능한 SHIPMENT_ID를 모두 사용했다: " + current, e);
        }
    }
}

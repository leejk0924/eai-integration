package com.eai.integration.application.port.out;

import com.eai.integration.domain.Order;

public interface ShipmentRepository {

    boolean register(Order order);
}

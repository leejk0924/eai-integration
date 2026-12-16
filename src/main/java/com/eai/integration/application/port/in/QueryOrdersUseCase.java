package com.eai.integration.application.port.in;

import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import java.util.List;
import java.util.Optional;

public interface QueryOrdersUseCase {

    Optional<Order> find(String orderId);

    List<Order> findByStatus(OrderStatus status, int limit);
}

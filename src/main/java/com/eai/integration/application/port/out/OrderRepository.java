package com.eai.integration.application.port.out;

import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import java.util.List;

public interface OrderRepository {

    List<String> saveAll(List<NewOrder> orders);

    List<Order> findByStatus(OrderStatus status, int limit);

    boolean updateStatus(String orderId, OrderStatus from, OrderStatus to);
}

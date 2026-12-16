package com.eai.integration.application.port.out;

import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderHeader;
import com.eai.integration.domain.OrderStatus;
import java.util.List;
import java.util.Optional;

public interface OrderRepository {

    List<String> saveAll(List<NewOrder> orders);

    Optional<Order> find(String orderId);

    List<Order> findByStatus(OrderStatus status, int limit);

    List<Order> findByStatusAfter(OrderStatus status, String afterOrderId, int limit);

    List<String> resolveCustomer(OrderHeader header);

    boolean updateStatus(String orderId, OrderStatus from, OrderStatus to);
}

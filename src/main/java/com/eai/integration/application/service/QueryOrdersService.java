package com.eai.integration.application.service;

import com.eai.integration.application.port.in.QueryOrdersUseCase;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class QueryOrdersService implements QueryOrdersUseCase {

    private final OrderRepository orders;

    @Override
    public Optional<Order> find(String orderId) {
        return orders.find(orderId);
    }

    @Override
    public OrderPage findByStatus(OrderStatus status, String afterOrderId, int limit) {
        List<Order> found = orders.findByStatusAfter(status, afterOrderId, limit + 1);
        boolean hasMore = found.size() > limit;
        return new OrderPage(hasMore ? found.subList(0, limit) : found, hasMore);
    }
}

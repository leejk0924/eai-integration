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
    public List<Order> findByStatus(OrderStatus status, int limit) {
        return orders.findByStatus(status, limit);
    }
}

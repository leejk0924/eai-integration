package com.eai.integration.application.service;

import com.eai.integration.application.port.in.RetryOrderUseCase;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RetryOrderService implements RetryOrderUseCase {

    private static final Logger log = LoggerFactory.getLogger(RetryOrderService.class);
    private static final String RETRY_STEP = "retry-order";
    private static final Map<OrderStatus, OrderStatus> RETRY_TARGETS = Map.of(
            OrderStatus.RECEIPT_FAILED, OrderStatus.RECEIVED,
            OrderStatus.SHIPMENT_FAILED, OrderStatus.RECEIPT_UPLOADED);

    private final OrderRepository orders;

    @Override
    public RetryResult retry(String orderId) {
        Optional<Order> found = orders.find(orderId);
        if (found.isEmpty()) {
            return new RetryResult.NotFound();
        }
        OrderStatus from = found.get().status();
        OrderStatus to = RETRY_TARGETS.get(from);
        if (to == null) {
            return new RetryResult.NotRetryable(from);
        }
        String traceId = UUID.randomUUID().toString();
        boolean updated;
        try {
            updated = orders.updateStatus(orderId, from, to);
        } catch (RuntimeException e) {
            log.error(StageLog.failure(traceId, orderId, RETRY_STEP, from.name(), to.name(), e), e);
            throw e;
        }
        if (!updated) {
            log.warn(StageLog.failure(traceId, orderId, RETRY_STEP, from.name(), to.name(), new IllegalStateException("상태가 이미 바뀌어 재처리하지 않았다")));
            return new RetryResult.Conflict();
        }
        log.info(StageLog.success(traceId, orderId, RETRY_STEP, from.name(), to.name()));
        return new RetryResult.Retried(from, to);
    }
}

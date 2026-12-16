package com.eai.integration.application.service;

import com.eai.integration.application.port.in.RegisterShipmentsUseCase;
import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ShipmentRepository;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RegisterShipmentsService implements RegisterShipmentsUseCase {

    private static final Logger log = LoggerFactory.getLogger(RegisterShipmentsService.class);
    private static final String REGISTER_STEP = "register-shipment";
    private static final String FAILURE_STEP = "record-shipment-failure";
    private static final String UPLOADED = OrderStatus.RECEIPT_UPLOADED.name();

    private final OrderRepository orders;
    private final ShipmentRepository shipments;
    private final AdminNotifier notifier;

    @Override
    public synchronized void registerShipments(int limit) {
        List<String> failed = new ArrayList<>();
        for (Order order : orders.findByStatus(OrderStatus.RECEIPT_UPLOADED, limit)) {
            register(order, failed);
        }
        if (!failed.isEmpty()) {
            notifier.notify(new Notice("배송 등록 실패 " + failed.size() + "건", failed.stream().map(id -> "orderId=" + id).toList()));
        }
    }

    private void register(Order order, List<String> failed) {
        String traceId = UUID.randomUUID().toString();
        String shipped = OrderStatus.SHIPPED.name();
        try {
            if (shipments.register(order)) {
                log.info(StageLog.success(traceId, order.orderId(), REGISTER_STEP, UPLOADED, shipped));
            } else {
                log.warn(StageLog.failure(traceId, order.orderId(), REGISTER_STEP, UPLOADED, shipped, new IllegalStateException("상태가 이미 바뀌어 등록하지 않았다")));
            }
        } catch (RuntimeException e) {
            log.error(StageLog.failure(traceId, order.orderId(), REGISTER_STEP, UPLOADED, shipped, e), e);
            recordFailure(traceId, order);
            failed.add(order.orderId());
        }
    }

    private void recordFailure(String traceId, Order order) {
        String failed = OrderStatus.SHIPMENT_FAILED.name();
        try {
            if (orders.updateStatus(order.orderId(), OrderStatus.RECEIPT_UPLOADED, OrderStatus.SHIPMENT_FAILED)) {
                log.info(StageLog.success(traceId, order.orderId(), FAILURE_STEP, UPLOADED, failed));
            } else {
                log.warn(StageLog.failure(traceId, order.orderId(), FAILURE_STEP, UPLOADED, failed, new IllegalStateException("상태가 이미 바뀌어 실패를 기록하지 않았다")));
            }
        } catch (RuntimeException e) {
            log.error(StageLog.failure(traceId, order.orderId(), FAILURE_STEP, UPLOADED, failed, e), e);
        }
    }
}

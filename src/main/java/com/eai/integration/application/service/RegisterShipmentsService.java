package com.eai.integration.application.service;

import com.eai.integration.application.port.in.RegisterShipmentsUseCase;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ShipmentRepository;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RequiredArgsConstructor
public class RegisterShipmentsService implements RegisterShipmentsUseCase {

    private static final Logger log = LoggerFactory.getLogger(RegisterShipmentsService.class);
    private static final String REGISTER_STEP = "register-shipment";

    private final OrderRepository orders;
    private final ShipmentRepository shipments;

    @Override
    public synchronized void registerShipments(int limit) {
        for (Order order : orders.findByStatus(OrderStatus.RECEIPT_UPLOADED, limit)) {
            register(order);
        }
    }

    private void register(Order order) {
        String from = OrderStatus.RECEIPT_UPLOADED.name();
        try {
            if (shipments.register(order)) {
                log.info(StageLog.success(order.orderId(), REGISTER_STEP, from, OrderStatus.SHIPPED.name()));
            } else {
                log.warn(StageLog.failure(order.orderId(), REGISTER_STEP, from, OrderStatus.SHIPPED.name(), new IllegalStateException("상태가 이미 바뀌어 등록하지 않았다")));
            }
        } catch (RuntimeException e) {
            log.error(StageLog.failure(order.orderId(), REGISTER_STEP, from, OrderStatus.SHIPPED.name(), e), e);
            recordFailure(order);
        }
    }

    private void recordFailure(Order order) {
        String from = OrderStatus.RECEIPT_UPLOADED.name();
        String to = OrderStatus.SHIPMENT_FAILED.name();
        try {
            if (orders.updateStatus(order.orderId(), OrderStatus.RECEIPT_UPLOADED, OrderStatus.SHIPMENT_FAILED)) {
                log.info(StageLog.success(order.orderId(), "record-shipment-failure", from, to));
            }
        } catch (RuntimeException e) {
            log.error(StageLog.failure(order.orderId(), "record-shipment-failure", from, to, e), e);
        }
    }
}

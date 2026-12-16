package com.eai.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.application.port.in.RetryOrderUseCase.RetryResult;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderHeader;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.support.LogCapture;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RetryOrderServiceTest {

    final Map<String, Order> store = new LinkedHashMap<>();
    boolean changeBeforeUpdate;
    boolean failUpdate;

    final OrderRepository repository = new OrderRepository() {
        @Override
        public List<String> saveAll(List<NewOrder> orders) {
            return List.of();
        }

        @Override
        public Optional<Order> find(String orderId) {
            return Optional.ofNullable(store.get(orderId));
        }

        @Override
        public List<Order> findByStatus(OrderStatus status, int limit) {
            return store.values().stream().filter(o -> o.status() == status).limit(limit).toList();
        }

        @Override
        public List<Order> findByStatusAfter(OrderStatus status, String afterOrderId, int limit) {
            return store.values().stream().filter(o -> o.status() == status && o.orderId().compareTo(afterOrderId) > 0).limit(limit).toList();
        }

        @Override

        public List<String> resolveCustomer(OrderHeader header) {

            return List.of();

        }

        @Override
        public boolean updateStatus(String orderId, OrderStatus from, OrderStatus to) {
            if (failUpdate) {
                throw new IllegalStateException("DB 장애");
            }
            if (changeBeforeUpdate) {
                put(orderId, OrderStatus.SHIPPED);
            }
            Order o = store.get(orderId);
            if (o.status() != from) {
                return false;
            }
            put(orderId, to);
            return true;
        }
    };

    final RetryOrderService service = new RetryOrderService(repository);

    void put(String id, OrderStatus status) {
        store.put(id, new Order(id, "U1", "I1", "김철수", "서울", "셔츠", "1000", status));
    }

    @Test
    void RECEIPT_FAILED는_RECEIVED로_되돌린다() {
        put("A001", OrderStatus.RECEIPT_FAILED);

        assertThat(service.retry("A001")).isEqualTo(new RetryResult.Retried(OrderStatus.RECEIPT_FAILED, OrderStatus.RECEIVED));
        assertThat(store.get("A001").status()).isEqualTo(OrderStatus.RECEIVED);
    }

    @Test
    void SHIPMENT_FAILED는_RECEIPT_UPLOADED로_되돌린다() {
        put("A001", OrderStatus.SHIPMENT_FAILED);

        assertThat(service.retry("A001")).isEqualTo(new RetryResult.Retried(OrderStatus.SHIPMENT_FAILED, OrderStatus.RECEIPT_UPLOADED));
        assertThat(store.get("A001").status()).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
    }

    @Test
    void 실패_상태가_아닌_주문은_바꾸지_않는다() {
        for (OrderStatus status : List.of(OrderStatus.RECEIVED, OrderStatus.RECEIPT_UPLOADING, OrderStatus.RECEIPT_UPLOADED,
                OrderStatus.SHIPPED, OrderStatus.CUSTOMER_NOT_FOUND, OrderStatus.INVALID_ITEM)) {
            put("A001", status);

            assertThat(service.retry("A001")).isEqualTo(new RetryResult.NotRetryable(status));
            assertThat(store.get("A001").status()).isEqualTo(status);
        }
    }

    @Test
    void 없는_주문은_NotFound다() {
        assertThat(service.retry("Z999")).isInstanceOf(RetryResult.NotFound.class);
    }

    @Test
    void 조회_뒤_상태가_바뀌면_Conflict이고_실패_로그만_남긴다() {
        put("A001", OrderStatus.RECEIPT_FAILED);
        changeBeforeUpdate = true;

        try (LogCapture capture = new LogCapture(RetryOrderService.class)) {
            assertThat(service.retry("A001")).isInstanceOf(RetryResult.Conflict.class);

            assertThat(capture.messages()).hasSize(1);
            assertThat(capture.messages().get(0)).contains("\"orderId\":\"A001\"", "\"result\":\"failed\"");
        }
        assertThat(store.get("A001").status()).isEqualTo(OrderStatus.SHIPPED);
    }

    @Test
    void 재처리하면_orderId와_from_to를_담은_성공_로그를_남긴다() {
        put("A001", OrderStatus.RECEIPT_FAILED);

        try (LogCapture capture = new LogCapture(RetryOrderService.class)) {
            service.retry("A001");

            assertThat(capture.messages()).hasSize(1);
            assertThat(capture.messages().get(0)).contains("\"orderId\":\"A001\"", "\"step\":\"retry-order\"",
                    "\"from\":\"RECEIPT_FAILED\"", "\"to\":\"RECEIVED\"", "\"result\":\"success\"");
        }
    }

    @Test
    void 갱신이_예외로_실패하면_실패_로그를_남기고_예외를_다시_던진다() {
        put("A001", OrderStatus.RECEIPT_FAILED);
        failUpdate = true;

        try (LogCapture capture = new LogCapture(RetryOrderService.class)) {
            assertThatThrownBy(() -> service.retry("A001")).isInstanceOf(IllegalStateException.class);

            assertThat(capture.messages()).hasSize(1);
            assertThat(capture.messages().get(0)).contains("\"orderId\":\"A001\"", "\"step\":\"retry-order\"",
                    "\"from\":\"RECEIPT_FAILED\"", "\"to\":\"RECEIVED\"", "\"result\":\"failed\"", "DB 장애");
        }
        assertThat(store.get("A001").status()).isEqualTo(OrderStatus.RECEIPT_FAILED);
    }
}

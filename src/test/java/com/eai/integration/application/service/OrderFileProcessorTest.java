package com.eai.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderItem;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.ParsedOrderFile;
import com.eai.integration.support.LogCapture;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OrderFileProcessorTest {

    final OrderRepository failingRepository = new OrderRepository() {
        @Override
        public List<String> saveAll(List<NewOrder> orders) {
            throw new IllegalStateException("DB 장애");
        }

        @Override
        public Optional<Order> find(String orderId) {
            return Optional.empty();
        }

        @Override
        public List<Order> findByStatus(OrderStatus status, int limit) {
            return List.of();
        }

        @Override
        public List<Order> findByStatusAfter(OrderStatus status, String afterOrderId, int limit) {
            return List.of();
        }

        @Override
        public boolean updateStatus(String orderId, OrderStatus from, OrderStatus to) {
            return false;
        }
    };

    @Test
    void 저장이_실패하면_save_order_로그를_남기지_않는다() {
        OrderFileProcessor processor = new OrderFileProcessor(file -> new ParsedOrderFile(List.of(),
                List.of(new OrderItem("U1", "I1", "셔츠", "1000"))), failingRepository);

        try (LogCapture capture = new LogCapture(OrderFileProcessor.class)) {
            assertThatThrownBy(() -> processor.process("T1", Path.of("T1.xml"))).isInstanceOf(IllegalStateException.class);

            assertThat(capture.messages()).isEmpty();
        }
    }
}

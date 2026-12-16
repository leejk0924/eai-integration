package com.eai.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderHeader;
import com.eai.integration.domain.OrderItem;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.ParsedOrderFile;
import com.eai.integration.support.LogCapture;
import java.nio.file.Path;
import java.util.ArrayList;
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

        public List<String> resolveCustomer(OrderHeader header) {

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
                List.of(new OrderItem("U1", "I1", "셔츠", "1000"))), failingRepository, notice -> {});

        try (LogCapture capture = new LogCapture(OrderFileProcessor.class)) {
            assertThatThrownBy(() -> processor.process("T1", Path.of("T1.xml"))).isInstanceOf(IllegalStateException.class);

            assertThat(capture.messages()).isEmpty();
        }
    }

    @Test
    void 보류와_제외_주문은_파일_단위로_한_번에_알린다() {
        List<Notice> notices = new ArrayList<>();
        OrderRepository savingRepository = new OrderRepository() {
            @Override
            public List<String> saveAll(List<NewOrder> orders) {
                return List.of("A001", "A002", "A003");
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

            public List<String> resolveCustomer(OrderHeader header) {

                return List.of();

            }

            @Override
            public boolean updateStatus(String orderId, OrderStatus from, OrderStatus to) {
                return false;
            }
        };
        OrderFileProcessor processor = new OrderFileProcessor(file -> new ParsedOrderFile(
                List.of(new OrderHeader("U1", "김철수", "서울")),
                List.of(new OrderItem("U1", "I1", "셔츠", "1000"),
                        new OrderItem("U2", "I2", "바지", "2000"),
                        new OrderItem("U1", "I3", "모자", null))), savingRepository, notices::add);

        processor.process("T1", Path.of("T1.xml"));

        assertThat(notices).hasSize(1);
        assertThat(notices.get(0).title()).isEqualTo("보류·제외 주문 2건 (fileId=T1)");
        assertThat(notices.get(0).lines()).containsExactly("orderId=A002 status=CUSTOMER_NOT_FOUND", "orderId=A003 status=INVALID_ITEM");
    }

    @Test
    void 정상_주문만_있으면_알리지_않는다() {
        List<Notice> notices = new ArrayList<>();
        OrderRepository repo = new OrderRepository() {
            @Override
            public List<String> saveAll(List<NewOrder> orders) {
                return List.of("A001");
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

            public List<String> resolveCustomer(OrderHeader header) {

                return List.of();

            }

            @Override
            public boolean updateStatus(String orderId, OrderStatus from, OrderStatus to) {
                return false;
            }
        };
        OrderFileProcessor processor = new OrderFileProcessor(file -> new ParsedOrderFile(
                List.of(new OrderHeader("U1", "김철수", "서울")),
                List.of(new OrderItem("U1", "I1", "셔츠", "1000"))), repo, notices::add);

        processor.process("T1", Path.of("T1.xml"));

        assertThat(notices).isEmpty();
    }
}

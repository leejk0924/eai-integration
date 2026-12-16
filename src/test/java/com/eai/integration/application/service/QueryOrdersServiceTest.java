package com.eai.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.application.port.in.QueryOrdersUseCase.OrderPage;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderHeader;
import com.eai.integration.domain.OrderStatus;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class QueryOrdersServiceTest {

    final List<Order> store = IntStream.rangeClosed(1, 5)
            .mapToObj(i -> new Order("A00" + i, "U1", "I1", "김철수", "서울", "셔츠", "1000", OrderStatus.RECEIPT_FAILED))
            .toList();

    final OrderRepository repository = new OrderRepository() {
        @Override
        public List<String> saveAll(List<NewOrder> orders) {
            return List.of();
        }

        @Override
        public Optional<Order> find(String orderId) {
            return store.stream().filter(o -> o.orderId().equals(orderId)).findFirst();
        }

        @Override
        public List<Order> findByStatus(OrderStatus status, int limit) {
            return List.of();
        }

        @Override
        public List<Order> findByStatusAfter(OrderStatus status, String afterOrderId, int limit) {
            return store.stream().filter(o -> o.status() == status && o.orderId().compareTo(afterOrderId) > 0).limit(limit).toList();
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

    final QueryOrdersService service = new QueryOrdersService(repository);

    @Test
    void 건수보다_남은_주문이_많으면_hasMore이고_건수만_돌려준다() {
        OrderPage page = service.findByStatus(OrderStatus.RECEIPT_FAILED, "", 2);

        assertThat(page.orders()).extracting(Order::orderId).containsExactly("A001", "A002");
        assertThat(page.hasMore()).isTrue();
    }

    @Test
    void 마지막_orderId_이후부터_이어_읽어_합치면_중복과_누락이_없다() {
        OrderPage first = service.findByStatus(OrderStatus.RECEIPT_FAILED, "", 2);
        OrderPage second = service.findByStatus(OrderStatus.RECEIPT_FAILED, "A002", 2);
        OrderPage third = service.findByStatus(OrderStatus.RECEIPT_FAILED, "A004", 2);

        assertThat(second.hasMore()).isTrue();
        assertThat(third.hasMore()).isFalse();
        assertThat(List.of(first, second, third)).flatExtracting(OrderPage::orders).extracting(Order::orderId)
                .containsExactly("A001", "A002", "A003", "A004", "A005");
    }

    @Test
    void 정확히_건수만큼_남았으면_hasMore가_아니다() {
        OrderPage page = service.findByStatus(OrderStatus.RECEIPT_FAILED, "A003", 2);

        assertThat(page.orders()).extracting(Order::orderId).containsExactly("A004", "A005");
        assertThat(page.hasMore()).isFalse();
    }
}

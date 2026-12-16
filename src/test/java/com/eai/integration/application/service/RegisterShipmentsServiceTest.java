package com.eai.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ShipmentRepository;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderHeader;
import com.eai.integration.domain.OrderStatus;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RegisterShipmentsServiceTest {

    final Map<String, Order> store = new LinkedHashMap<>();
    final List<String> registered = new ArrayList<>();
    final List<String> failing = new ArrayList<>();
    final List<Notice> notices = new ArrayList<>();
    volatile OrderStatus failUpdateTo;

    final OrderRepository orders = new OrderRepository() {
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
            Order o = store.get(orderId);
            if (to == failUpdateTo) {
                throw new IllegalStateException("DB 장애");
            }
            if (o.status() != from) {
                return false;
            }
            set(orderId, to);
            return true;
        }
    };

    final ShipmentRepository shipments = order -> {
        if (failing.contains(order.orderId())) {
            throw new IllegalStateException("DB 장애");
        }
        if (store.get(order.orderId()).status() != OrderStatus.RECEIPT_UPLOADED) {
            return false;
        }
        registered.add(order.orderId());
        set(order.orderId(), OrderStatus.SHIPPED);
        return true;
    };

    final RegisterShipmentsService service = new RegisterShipmentsService(orders, shipments, notices::add);

    void put(String id, OrderStatus status) {
        store.put(id, new Order(id, "U1", "I1", "김철수", "서울", "셔츠", "1000", status));
    }

    void set(String id, OrderStatus status) {
        Order o = store.get(id);
        store.put(id, new Order(o.orderId(), o.userId(), o.itemId(), o.name(), o.address(), o.itemName(), o.price(), status));
    }

    OrderStatus status(String id) {
        return store.get(id).status();
    }

    @Test
    void RECEIPT_UPLOADED_주문은_배송_등록되고_SHIPPED가_된다() {
        put("A001", OrderStatus.RECEIPT_UPLOADED);

        service.registerShipments(10);

        assertThat(registered).containsExactly("A001");
        assertThat(status("A001")).isEqualTo(OrderStatus.SHIPPED);
    }

    @Test
    void 등록이_실패하면_SHIPMENT_FAILED가_되고_다음_주문은_계속_처리한다() {
        put("A001", OrderStatus.RECEIPT_UPLOADED);
        put("A002", OrderStatus.RECEIPT_UPLOADED);
        failing.add("A001");

        service.registerShipments(10);

        assertThat(status("A001")).isEqualTo(OrderStatus.SHIPMENT_FAILED);
        assertThat(status("A002")).isEqualTo(OrderStatus.SHIPPED);
    }

    @Test
    void 실패_기록이_예외여도_다음_주문은_계속_처리한다() {
        put("A001", OrderStatus.RECEIPT_UPLOADED);
        put("A002", OrderStatus.RECEIPT_UPLOADED);
        failing.add("A001");
        failUpdateTo = OrderStatus.SHIPMENT_FAILED;

        service.registerShipments(10);

        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
        assertThat(status("A002")).isEqualTo(OrderStatus.SHIPPED);
    }

    @Test
    void 다른_상태의_주문과_건수_제한_밖의_주문은_건드리지_않는다() {
        put("A001", OrderStatus.RECEIPT_UPLOADED);
        put("A002", OrderStatus.RECEIPT_UPLOADED);
        put("A003", OrderStatus.RECEIVED);
        put("A004", OrderStatus.SHIPMENT_FAILED);

        service.registerShipments(1);

        assertThat(status("A001")).isEqualTo(OrderStatus.SHIPPED);
        assertThat(status("A002")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
        assertThat(status("A003")).isEqualTo(OrderStatus.RECEIVED);
        assertThat(status("A004")).isEqualTo(OrderStatus.SHIPMENT_FAILED);
    }

    @Test
    void 한_회차의_등록_실패는_모아서_한_번만_알린다() {
        put("A001", OrderStatus.RECEIPT_UPLOADED);
        put("A002", OrderStatus.RECEIPT_UPLOADED);
        put("A003", OrderStatus.RECEIPT_UPLOADED);
        failing.add("A001");
        failing.add("A003");

        service.registerShipments(10);

        assertThat(notices).hasSize(1);
        assertThat(notices.get(0).title()).isEqualTo("배송 등록 실패 2건");
        assertThat(notices.get(0).lines()).containsExactly("orderId=A001", "orderId=A003");
    }

    @Test
    void 실패가_없으면_알리지_않는다() {
        put("A001", OrderStatus.RECEIPT_UPLOADED);

        service.registerShipments(10);

        assertThat(notices).isEmpty();
    }
}

package com.eai.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ReceiptUploadException;
import com.eai.integration.application.port.out.ReceiptUploader;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.Receipt;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UploadReceiptsServiceTest {

    final Map<String, Order> store = new LinkedHashMap<>();
    final List<String> uploaded = new ArrayList<>();
    final List<String> failing = new ArrayList<>();
    ReceiptUploader.UploadResult result = ReceiptUploader.UploadResult.UPLOADED;
    volatile OrderStatus failUpdateTo;

    final OrderRepository repository = new OrderRepository() {
        @Override
        public List<String> saveAll(List<NewOrder> orders) {
            return List.of();
        }

        @Override
        public List<Order> findByStatus(OrderStatus status, int limit) {
            return store.values().stream().filter(o -> o.status() == status).limit(limit).toList();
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
            store.put(orderId, new Order(o.orderId(), o.userId(), o.itemId(), o.name(), o.address(), o.itemName(), o.price(), to));
            return true;
        }
    };

    final ReceiptUploader uploader = receipt -> {
        if (failing.contains(receipt.fileName())) {
            throw new ReceiptUploadException("실패");
        }
        uploaded.add(receipt.fileName());
        return result;
    };

    final UploadReceiptsService service = new UploadReceiptsService(repository, uploader, "홍길동");

    void put(String id, OrderStatus status) {
        store.put(id, new Order(id, "U1", "I1", "김철수", "서울", "셔츠", "1000", status));
    }

    OrderStatus status(String id) {
        return store.get(id).status();
    }

    @Test
    void RECEIVED_주문은_업로드되고_RECEIPT_UPLOADED가_된다() {
        put("A001", OrderStatus.RECEIVED);

        service.uploadReceipts(10);

        assertThat(uploaded).containsExactly("홍길동_A001.txt");
        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
    }

    @Test
    void 이미_있는_파일도_완료로_처리한다() {
        put("A001", OrderStatus.RECEIVED);
        result = ReceiptUploader.UploadResult.ALREADY_EXISTS;

        service.uploadReceipts(10);

        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
    }

    @Test
    void 업로드가_실패하면_RECEIPT_FAILED가_되고_다음_주문은_계속_처리한다() {
        put("A001", OrderStatus.RECEIVED);
        put("A002", OrderStatus.RECEIVED);
        failing.add("홍길동_A001.txt");

        service.uploadReceipts(10);

        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_FAILED);
        assertThat(status("A002")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
    }

    @Test
    void RECEIVED가_아닌_주문과_건수_제한_밖의_주문은_건드리지_않는다() {
        put("A001", OrderStatus.RECEIVED);
        put("A002", OrderStatus.RECEIVED);
        put("A003", OrderStatus.CUSTOMER_NOT_FOUND);
        put("A004", OrderStatus.INVALID_ITEM);

        service.uploadReceipts(1);

        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
        assertThat(status("A002")).isEqualTo(OrderStatus.RECEIVED);
        assertThat(status("A003")).isEqualTo(OrderStatus.CUSTOMER_NOT_FOUND);
        assertThat(status("A004")).isEqualTo(OrderStatus.INVALID_ITEM);
    }

    @Test
    void 배치는_이전에_남은_RECEIPT_UPLOADING_주문도_재시작_없이_마무리한다() {
        put("A001", OrderStatus.RECEIPT_UPLOADING);
        put("A002", OrderStatus.RECEIVED);

        service.uploadReceipts(10);

        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
        assertThat(status("A002")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
    }

    @Test
    void 잔류_주문도_회차_건수_안에서_처리하고_남는_건수만_신규에_쓴다() {
        put("A001", OrderStatus.RECEIPT_UPLOADING);
        put("A002", OrderStatus.RECEIPT_UPLOADING);
        put("A003", OrderStatus.RECEIPT_UPLOADING);
        put("A004", OrderStatus.RECEIVED);
        put("A005", OrderStatus.RECEIVED);

        service.uploadReceipts(4);

        assertThat(uploaded).hasSize(4);
        assertThat(status("A004")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
        assertThat(status("A005")).isEqualTo(OrderStatus.RECEIVED);
    }

    @Test
    void 잔류_주문이_건수보다_많으면_신규_주문은_다음_회차로_넘긴다() {
        put("A001", OrderStatus.RECEIPT_UPLOADING);
        put("A002", OrderStatus.RECEIPT_UPLOADING);
        put("A003", OrderStatus.RECEIVED);

        service.uploadReceipts(1);

        assertThat(uploaded).hasSize(1);
        assertThat(status("A002")).isEqualTo(OrderStatus.RECEIPT_UPLOADING);
        assertThat(status("A003")).isEqualTo(OrderStatus.RECEIVED);
    }

    @Test
    void 완료_갱신이_한_번_실패해도_다음_회차에_저장_없이_완료한다() {
        put("A001", OrderStatus.RECEIVED);
        failUpdateTo = OrderStatus.RECEIPT_UPLOADED;
        result = ReceiptUploader.UploadResult.UPLOADED;

        service.uploadReceipts(10);
        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_UPLOADING);

        failUpdateTo = null;
        result = ReceiptUploader.UploadResult.ALREADY_EXISTS;
        service.uploadReceipts(10);

        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
        assertThat(uploaded).hasSize(2);
    }

    @Test
    void 선점에_실패한_주문은_업로드하지_않는다() {
        put("A001", OrderStatus.RECEIVED);
        failUpdateTo = OrderStatus.RECEIPT_UPLOADING;

        service.uploadReceipts(10);

        assertThat(uploaded).isEmpty();
        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIVED);
    }

    @Test
    void 기동_복구는_RECEIPT_UPLOADING_주문을_다시_업로드한다() {
        put("A001", OrderStatus.RECEIPT_UPLOADING);
        put("A002", OrderStatus.RECEIVED);

        service.recoverUploading();

        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_UPLOADED);
        assertThat(status("A002")).isEqualTo(OrderStatus.RECEIVED);
    }

    @Test
    void 복구_중_업로드가_실패하면_RECEIPT_FAILED가_된다() {
        put("A001", OrderStatus.RECEIPT_UPLOADING);
        failing.add("홍길동_A001.txt");

        service.recoverUploading();

        assertThat(status("A001")).isEqualTo(OrderStatus.RECEIPT_FAILED);
    }
}

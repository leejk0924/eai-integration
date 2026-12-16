package com.eai.integration.application.service;

import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ReceiptUploader;
import com.eai.integration.application.port.out.ReceiptUploader.UploadResult;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.Receipt;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RequiredArgsConstructor
public class UploadReceiptsService implements UploadReceiptsUseCase {

    private static final Logger log = LoggerFactory.getLogger(UploadReceiptsService.class);
    private static final String CLAIM_STEP = "claim-receipt";
    private static final String UPLOAD_STEP = "upload-receipt";

    private final OrderRepository orders;
    private final ReceiptUploader uploader;
    private final String applicantName;

    @Override
    public synchronized void uploadReceipts(int limit) {
        List<Order> stuck = orders.findByStatus(OrderStatus.RECEIPT_UPLOADING, limit);
        stuck.forEach(order -> upload(order, newTraceId()));
        int remaining = limit - stuck.size();
        if (remaining <= 0) {
            return;
        }
        for (Order order : orders.findByStatus(OrderStatus.RECEIVED, remaining)) {
            String traceId = newTraceId();
            if (transition(traceId, order, OrderStatus.RECEIVED, OrderStatus.RECEIPT_UPLOADING, CLAIM_STEP)) {
                upload(order, traceId);
            }
        }
    }

    @Override
    public synchronized void recoverUploading() {
        for (Order order : orders.findByStatus(OrderStatus.RECEIPT_UPLOADING, Integer.MAX_VALUE)) {
            upload(order, newTraceId());
        }
    }

    private static String newTraceId() {
        return UUID.randomUUID().toString();
    }

    private void upload(Order order, String traceId) {
        UploadResult result;
        try {
            result = uploader.upload(Receipt.of(applicantName, order));
        } catch (RuntimeException e) {
            log.error(StageLog.failure(traceId, order.orderId(), UPLOAD_STEP, OrderStatus.RECEIPT_UPLOADING.name(), OrderStatus.RECEIPT_FAILED.name(), e), e);
            transition(traceId, order, OrderStatus.RECEIPT_UPLOADING, OrderStatus.RECEIPT_FAILED, "record-receipt-failure");
            return;
        }
        transition(traceId, order, OrderStatus.RECEIPT_UPLOADING, OrderStatus.RECEIPT_UPLOADED, UPLOAD_STEP + "(" + result + ")");
    }

    private boolean transition(String traceId, Order order, OrderStatus from, OrderStatus to, String step) {
        boolean updated;
        try {
            updated = orders.updateStatus(order.orderId(), from, to);
        } catch (RuntimeException e) {
            log.error(StageLog.failure(traceId, order.orderId(), step, from.name(), to.name(), e), e);
            return false;
        }
        if (updated) {
            log.info(StageLog.success(traceId, order.orderId(), step, from.name(), to.name()));
        } else {
            log.warn(StageLog.failure(traceId, order.orderId(), step, from.name(), to.name(), new IllegalStateException("상태가 이미 바뀌어 갱신하지 않았다")));
        }
        return updated;
    }
}

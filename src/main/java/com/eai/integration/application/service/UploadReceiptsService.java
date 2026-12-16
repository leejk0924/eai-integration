package com.eai.integration.application.service;

import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ReceiptUploader;
import com.eai.integration.application.port.out.ReceiptUploader.UploadResult;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.Receipt;
import java.util.ArrayList;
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
    private final AdminNotifier notifier;

    @Override
    public synchronized void uploadReceipts(int limit) {
        List<String> failed = new ArrayList<>();
        try {
            List<Order> stuck = orders.findByStatus(OrderStatus.RECEIPT_UPLOADING, limit);
            stuck.forEach(order -> upload(order, newTraceId(), failed));
            int remaining = limit - stuck.size();
            if (remaining > 0) {
                claimAndUpload(remaining, failed);
            }
        } finally {
            notifyFailures(failed);
        }
    }

    private void claimAndUpload(int remaining, List<String> failed) {
        for (Order order : orders.findByStatus(OrderStatus.RECEIVED, remaining)) {
            String traceId = newTraceId();
            if (transition(traceId, order, OrderStatus.RECEIVED, OrderStatus.RECEIPT_UPLOADING, CLAIM_STEP)) {
                upload(order, traceId, failed);
            }
        }
    }

    @Override
    public synchronized void recoverUploading() {
        List<String> failed = new ArrayList<>();
        try {
            for (Order order : orders.findByStatus(OrderStatus.RECEIPT_UPLOADING, Integer.MAX_VALUE)) {
                upload(order, newTraceId(), failed);
            }
        } finally {
            notifyFailures(failed);
        }
    }

    private static String newTraceId() {
        return UUID.randomUUID().toString();
    }

    private void notifyFailures(List<String> failed) {
        if (!failed.isEmpty()) {
            notifier.notify(new Notice("영수증 업로드 실패 " + failed.size() + "건", failed.stream().map(id -> "orderId=" + id).toList()));
        }
    }

    private void upload(Order order, String traceId, List<String> failed) {
        UploadResult result;
        try {
            result = uploader.upload(Receipt.of(applicantName, order));
        } catch (RuntimeException e) {
            log.error(StageLog.failure(traceId, order.orderId(), UPLOAD_STEP, OrderStatus.RECEIPT_UPLOADING.name(), OrderStatus.RECEIPT_FAILED.name(), e), e);
            transition(traceId, order, OrderStatus.RECEIPT_UPLOADING, OrderStatus.RECEIPT_FAILED, "record-receipt-failure");
            failed.add(order.orderId());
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

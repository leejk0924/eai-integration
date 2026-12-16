package com.eai.integration.application.service;

import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ReceiptUploader;
import com.eai.integration.application.port.out.ReceiptUploader.UploadResult;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.Receipt;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RequiredArgsConstructor
public class UploadReceiptsService implements UploadReceiptsUseCase {

    private static final Logger log = LoggerFactory.getLogger(UploadReceiptsService.class);
    private static final String STEP = "upload-receipt";

    private final OrderRepository orders;
    private final ReceiptUploader uploader;
    private final String applicantName;

    @Override
    public synchronized void uploadReceipts(int limit) {
        for (Order order : orders.findByStatus(OrderStatus.RECEIVED, limit)) {
            try {
                if (orders.updateStatus(order.orderId(), OrderStatus.RECEIVED, OrderStatus.RECEIPT_UPLOADING)) {
                    upload(order);
                }
            } catch (RuntimeException e) {
                log.error(StageLog.failure(order.orderId(), STEP, OrderStatus.RECEIVED.name(), OrderStatus.RECEIPT_UPLOADING.name(), e), e);
            }
        }
    }

    @Override
    public synchronized void recoverUploading() {
        for (Order order : orders.findByStatus(OrderStatus.RECEIPT_UPLOADING, Integer.MAX_VALUE)) {
            try {
                upload(order);
            } catch (RuntimeException e) {
                log.error(StageLog.failure(order.orderId(), STEP, OrderStatus.RECEIPT_UPLOADING.name(), OrderStatus.RECEIPT_UPLOADING.name(), e), e);
            }
        }
    }

    private void upload(Order order) {
        OrderStatus from = OrderStatus.RECEIPT_UPLOADING;
        UploadResult result;
        try {
            result = uploader.upload(Receipt.of(applicantName, order));
        } catch (RuntimeException e) {
            orders.updateStatus(order.orderId(), from, OrderStatus.RECEIPT_FAILED);
            log.error(StageLog.failure(order.orderId(), STEP, from.name(), OrderStatus.RECEIPT_FAILED.name(), e), e);
            return;
        }
        orders.updateStatus(order.orderId(), from, OrderStatus.RECEIPT_UPLOADED);
        log.info(StageLog.success(order.orderId(), STEP + "(" + result + ")", from.name(), OrderStatus.RECEIPT_UPLOADED.name()));
    }
}

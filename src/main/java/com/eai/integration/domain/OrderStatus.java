package com.eai.integration.domain;

public enum OrderStatus {
    RECEIVED,
    RECEIPT_UPLOADING,
    RECEIPT_UPLOADED,
    SHIPPED,
    RECEIPT_FAILED,
    SHIPMENT_FAILED,
    CUSTOMER_NOT_FOUND,
    INVALID_ITEM
}

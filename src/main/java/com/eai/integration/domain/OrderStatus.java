package com.eai.integration.domain;

public enum OrderStatus {
    RECEIVED,
    RECEIPT_UPLOADING,
    RECEIPT_UPLOADED,
    RECEIPT_FAILED,
    CUSTOMER_NOT_FOUND,
    INVALID_ITEM
}

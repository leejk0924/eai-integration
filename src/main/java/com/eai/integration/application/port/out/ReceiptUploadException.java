package com.eai.integration.application.port.out;

public class ReceiptUploadException extends RuntimeException {

    public ReceiptUploadException(String message) {
        super(message);
    }

    public ReceiptUploadException(String message, Throwable cause) {
        super(message, cause);
    }
}

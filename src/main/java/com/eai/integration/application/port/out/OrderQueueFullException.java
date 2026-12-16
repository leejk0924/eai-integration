package com.eai.integration.application.port.out;

public class OrderQueueFullException extends RuntimeException {

    public OrderQueueFullException(Throwable cause) {
        super(cause);
    }
}

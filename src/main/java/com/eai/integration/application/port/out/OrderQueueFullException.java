package com.eai.integration.application.port.out;

public class OrderQueueFullException extends RuntimeException {

    private final boolean shutdown;

    public OrderQueueFullException(Throwable cause, boolean shutdown) {
        super(cause);
        this.shutdown = shutdown;
    }

    public boolean shutdown() {
        return shutdown;
    }
}

package com.eai.integration.application.port.out;

public interface OrderFileEventPublisher {

    void publish(String fileId);
}

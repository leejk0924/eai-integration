package com.eai.integration.application.port.in;

public sealed interface ReceiveResult {

    record Accepted(String fileId) implements ReceiveResult {
    }

    enum InvalidXml implements ReceiveResult {
        INSTANCE
    }

    enum QueueFull implements ReceiveResult {
        INSTANCE
    }
}

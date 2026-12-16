package com.eai.integration.application.port.in;

public interface ReceiveOrderFileUseCase {

    ReceiveResult receive(byte[] content);
}

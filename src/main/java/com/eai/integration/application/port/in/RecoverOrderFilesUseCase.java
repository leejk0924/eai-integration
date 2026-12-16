package com.eai.integration.application.port.in;

public interface RecoverOrderFilesUseCase {

    void collectSnapshot();

    void recover() throws InterruptedException;
}

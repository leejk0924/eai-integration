package com.eai.integration.adapter.in.startup;

import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReceiptRecoveryRunner implements ApplicationRunner {

    private final UploadReceiptsUseCase useCase;

    @Override
    public void run(ApplicationArguments args) {
        useCase.recoverUploading();
    }
}

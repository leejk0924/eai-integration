package com.eai.integration.adapter.in.startup;

import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReceiptRecoveryRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ReceiptRecoveryRunner.class);

    private final UploadReceiptsUseCase useCase;

    @Override
    public void run(ApplicationArguments args) {
        try {
            useCase.recoverUploading();
        } catch (RuntimeException e) {
            log.error("기동 시 영수증 업로드 복구에 실패했다. 정기 배치 회차에서 다시 복구한다", e);
        }
    }
}

package com.eai.integration.adapter.in.startup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ReceiptRecoveryRunnerTest {

    @Test
    void 기동_복구를_호출한다() {
        AtomicInteger calls = new AtomicInteger();

        new ReceiptRecoveryRunner(useCase(calls, false)).run(null);

        assertThat(calls).hasValue(1);
    }

    @Test
    void 복구가_실패해도_예외를_밖으로_내보내지_않아_기동을_막지_않는다() {
        AtomicInteger calls = new AtomicInteger();

        assertThatCode(() -> new ReceiptRecoveryRunner(useCase(calls, true)).run(null)).doesNotThrowAnyException();
        assertThat(calls).hasValue(1);
    }

    private UploadReceiptsUseCase useCase(AtomicInteger calls, boolean fail) {
        return new UploadReceiptsUseCase() {
            @Override
            public void uploadReceipts(int limit) {
            }

            @Override
            public void recoverUploading() {
                calls.incrementAndGet();
                if (fail) {
                    throw new IllegalStateException("DB 연결 실패");
                }
            }
        };
    }
}

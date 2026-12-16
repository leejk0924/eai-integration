package com.eai.integration.adapter.in.scheduler;

import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import com.eai.integration.config.ReceiptBatchProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.TriggerContext;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
public class ReceiptBatchScheduler implements SchedulingConfigurer {

    private final UploadReceiptsUseCase useCase;
    private final ReceiptBatchProperties properties;
    private final Clock clock;

    @Autowired
    public ReceiptBatchScheduler(UploadReceiptsUseCase useCase, ReceiptBatchProperties properties) {
        this(useCase, properties, Clock.systemDefaultZone());
    }

    ReceiptBatchScheduler(UploadReceiptsUseCase useCase, ReceiptBatchProperties properties, Clock clock) {
        this.useCase = useCase;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addTriggerTask(this::run, this::nextExecution);
    }

    void run() {
        useCase.uploadReceipts(properties.at(LocalTime.now(clock)).size());
    }

    Instant nextExecution(TriggerContext context) {
        Instant last = context.lastCompletion();
        Instant base = last == null ? clock.instant() : last;
        return base.plus(properties.at(LocalTime.now(clock)).interval());
    }
}

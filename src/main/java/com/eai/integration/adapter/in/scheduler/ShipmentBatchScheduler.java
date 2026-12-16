package com.eai.integration.adapter.in.scheduler;

import com.eai.integration.application.port.in.RegisterShipmentsUseCase;
import com.eai.integration.config.ShipmentBatchProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import org.springframework.scheduling.TriggerContext;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

@Component
public class ShipmentBatchScheduler implements SchedulingConfigurer {

    private final RegisterShipmentsUseCase useCase;
    private final ShipmentBatchProperties properties;
    private final Clock clock;

    public ShipmentBatchScheduler(RegisterShipmentsUseCase useCase, ShipmentBatchProperties properties, Clock clock) {
        this.useCase = useCase;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addTriggerTask(this::run, this::nextExecution);
    }

    void run() {
        useCase.registerShipments(properties.at(LocalTime.now(clock)).size());
    }

    Instant nextExecution(TriggerContext context) {
        Instant last = context.lastCompletion();
        Instant base = last == null ? clock.instant() : last;
        return base.plus(properties.at(LocalTime.now(clock)).interval());
    }
}

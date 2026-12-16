package com.eai.integration.adapter.out.event;

import com.eai.integration.application.port.out.OrderFileEventPublisher;
import com.eai.integration.application.port.out.OrderQueueFullException;
import com.eai.integration.config.AsyncConfig;
import com.eai.integration.domain.OrderFileReceivedEvent;
import java.util.function.BooleanSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

@Component
public class SpringOrderFileEventPublisher implements OrderFileEventPublisher {

    private final ApplicationEventPublisher publisher;
    private final BooleanSupplier executorShutdown;

    @Autowired
    public SpringOrderFileEventPublisher(
            ApplicationEventPublisher publisher,
            @Qualifier(AsyncConfig.ORDER_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this(publisher, () -> executor.getThreadPoolExecutor().isShutdown());
    }

    SpringOrderFileEventPublisher(ApplicationEventPublisher publisher, BooleanSupplier executorShutdown) {
        this.publisher = publisher;
        this.executorShutdown = executorShutdown;
    }

    @Override
    public void publish(String fileId) {
        try {
            publisher.publishEvent(new OrderFileReceivedEvent(fileId));
        } catch (TaskRejectedException e) {
            throw new OrderQueueFullException(e, executorShutdown.getAsBoolean());
        }
    }
}

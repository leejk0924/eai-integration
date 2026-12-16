package com.eai.integration.adapter.out.event;

import com.eai.integration.application.port.out.OrderFileEventPublisher;
import com.eai.integration.application.port.out.OrderQueueFullException;
import com.eai.integration.domain.OrderFileReceivedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SpringOrderFileEventPublisher implements OrderFileEventPublisher {

    private final ApplicationEventPublisher publisher;

    @Override
    public void publish(String fileId) {
        try {
            publisher.publishEvent(new OrderFileReceivedEvent(fileId));
        } catch (TaskRejectedException e) {
            throw new OrderQueueFullException(e);
        }
    }
}

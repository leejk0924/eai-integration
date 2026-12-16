package com.eai.integration.adapter.in.event;

import com.eai.integration.application.port.in.ProcessOrderFileUseCase;
import com.eai.integration.domain.OrderFileReceivedEvent;
import com.eai.integration.receive.AsyncConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OrderFileEventListener {

    private final ProcessOrderFileUseCase useCase;

    @Async(AsyncConfig.ORDER_EXECUTOR)
    @EventListener
    public void handle(OrderFileReceivedEvent event) {
        useCase.process(event.fileId());
    }
}

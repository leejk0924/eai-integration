package com.eai.integration.receive;

import com.eai.integration.receive.OrderFileStore.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
public class OrderFileListener {

    private static final Logger log = LoggerFactory.getLogger(OrderFileListener.class);

    private final OrderFileStore store;
    private final OrderFileProcessor processor;

    public OrderFileListener(OrderFileStore store, OrderFileProcessor processor) {
        this.store = store;
        this.processor = processor;
    }

    @Async(AsyncConfig.ORDER_EXECUTOR)
    @EventListener
    public void handle(OrderFileReceivedEvent event) {
        String fileId = event.fileId();
        try {
            store.move(fileId, Stage.INBOX, Stage.PROCESSING);
        } catch (RuntimeException e) {
            log.error("fileId={} step=inbox-to-processing result=failed", fileId, e);
            return;
        }
        try {
            processor.process(store.path(Stage.PROCESSING, fileId));
            store.move(fileId, Stage.PROCESSING, Stage.DONE);
            log.info("fileId={} step=processing-to-done result=success", fileId);
        } catch (RuntimeException e) {
            log.error("fileId={} step=processing-to-error result=failed", fileId, e);
            store.move(fileId, Stage.PROCESSING, Stage.ERROR);
        }
    }
}

package com.eai.integration.receive;

import com.eai.integration.receive.OrderFileStore.Stage;
import java.util.Locale;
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
        if (!move(fileId, "start-processing", Stage.INBOX, Stage.PROCESSING)) {
            return;
        }
        try {
            processor.process(store.path(Stage.PROCESSING, fileId));
        } catch (RuntimeException e) {
            log.error(StageLog.failure(fileId, "process", name(Stage.PROCESSING), name(Stage.PROCESSING), e), e);
            move(fileId, "fail-processing", Stage.PROCESSING, Stage.ERROR);
            return;
        }
        move(fileId, "complete-processing", Stage.PROCESSING, Stage.DONE);
    }

    private boolean move(String fileId, String step, Stage from, Stage to) {
        try {
            store.move(fileId, from, to);
        } catch (RuntimeException e) {
            log.error(StageLog.failure(fileId, step, name(from), name(to), e), e);
            return false;
        }
        log.info(StageLog.success(fileId, step, name(from), name(to)));
        return true;
    }

    private static String name(Stage stage) {
        return stage.name().toLowerCase(Locale.ROOT);
    }
}

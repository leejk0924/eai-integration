package com.eai.integration.receive;

import com.eai.integration.receive.OrderFileStore.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

@Component
public class StartupRecovery implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupRecovery.class);
    private static final long RETRY_INTERVAL_MILLIS = 100;

    private final OrderFileStore store;
    private final ApplicationEventPublisher publisher;

    public StartupRecovery(OrderFileStore store, ApplicationEventPublisher publisher) {
        this.store = store;
        this.publisher = publisher;
    }

    @Override
    public void run(ApplicationArguments args) throws InterruptedException {
        for (String fileId : store.list(Stage.PROCESSING)) {
            log.warn("fileId={} step=recovery result=needs-admin-check reason=left-in-processing", fileId);
        }
        for (String fileId : store.list(Stage.INBOX)) {
            publishUntilAccepted(fileId);
            log.info("fileId={} step=recovery result=requeued", fileId);
        }
    }

    private void publishUntilAccepted(String fileId) throws InterruptedException {
        while (true) {
            try {
                publisher.publishEvent(new OrderFileReceivedEvent(fileId));
                return;
            } catch (TaskRejectedException e) {
                Thread.sleep(RETRY_INTERVAL_MILLIS);
            }
        }
    }
}

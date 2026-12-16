package com.eai.integration.receive;

import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.domain.FileStage;
import com.eai.integration.domain.OrderFileReceivedEvent;
import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

@Component
public class StartupRecovery implements SmartInitializingSingleton, ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupRecovery.class);
    private static final Duration RETRY_INTERVAL = Duration.ofMillis(100);
    private static final Duration WARN_INTERVAL = Duration.ofSeconds(10);
    private static final Duration MAX_WAIT = Duration.ofMinutes(5);

    private final OrderFileStorage store;
    private final ApplicationEventPublisher publisher;
    private final BooleanSupplier executorShutdown;
    private final Duration retryInterval;
    private final Duration maxWait;

    private volatile List<String> inboxSnapshot = List.of();
    private volatile List<String> processingSnapshot = List.of();

    @Autowired
    public StartupRecovery(
            OrderFileStorage store,
            ApplicationEventPublisher publisher,
            @Qualifier(AsyncConfig.ORDER_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this(store, publisher, () -> executor.getThreadPoolExecutor().isShutdown(), RETRY_INTERVAL, MAX_WAIT);
    }

    StartupRecovery(
            OrderFileStorage store,
            ApplicationEventPublisher publisher,
            BooleanSupplier executorShutdown,
            Duration retryInterval,
            Duration maxWait) {
        this.store = store;
        this.publisher = publisher;
        this.executorShutdown = executorShutdown;
        this.retryInterval = retryInterval;
        this.maxWait = maxWait;
    }

    @Override
    public void afterSingletonsInstantiated() {
        processingSnapshot = store.list(FileStage.PROCESSING);
        inboxSnapshot = store.list(FileStage.INBOX);
    }

    @Override
    public void run(ApplicationArguments args) throws InterruptedException {
        for (String fileId : processingSnapshot) {
            log.warn("fileId={} step=recovery result=needs-admin-check reason=left-in-processing", fileId);
        }
        List<String> targets = inboxSnapshot;
        for (int i = 0; i < targets.size(); i++) {
            String fileId = targets.get(i);
            if (!publishUntilAccepted(fileId)) {
                log.error("step=recovery result=aborted remaining={} fileIds={}", targets.size() - i, targets.subList(i, targets.size()));
                return;
            }
            log.info("fileId={} step=recovery result=requeued", fileId);
        }
    }

    private boolean publishUntilAccepted(String fileId) throws InterruptedException {
        long start = System.nanoTime();
        long lastWarn = start;
        while (true) {
            try {
                publisher.publishEvent(new OrderFileReceivedEvent(fileId));
                return true;
            } catch (TaskRejectedException e) {
                if (executorShutdown.getAsBoolean()) {
                    log.error("fileId={} step=recovery result=failed reason=executor-shutdown", fileId);
                    return false;
                }
                long now = System.nanoTime();
                if (now - start >= maxWait.toNanos()) {
                    log.error("fileId={} step=recovery result=failed reason=queue-full-timeout waitedSeconds={}", fileId, Duration.ofNanos(now - start).toSeconds());
                    return false;
                }
                if (now - lastWarn >= WARN_INTERVAL.toNanos()) {
                    log.warn("fileId={} step=recovery result=waiting reason=queue-full waitedSeconds={}", fileId, Duration.ofNanos(now - start).toSeconds());
                    lastWarn = now;
                }
                Thread.sleep(retryInterval.toMillis());
            }
        }
    }
}

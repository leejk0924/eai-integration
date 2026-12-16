package com.eai.integration.application.service;

import com.eai.integration.application.port.in.RecoverOrderFilesUseCase;
import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.application.port.out.OrderFileEventPublisher;
import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.application.port.out.OrderQueueFullException;
import com.eai.integration.domain.FileStage;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RecoverOrderFilesService implements RecoverOrderFilesUseCase {

    public static final Duration DEFAULT_RETRY_INTERVAL = Duration.ofMillis(100);
    public static final Duration DEFAULT_MAX_WAIT = Duration.ofMinutes(5);

    private static final Logger log = LoggerFactory.getLogger(RecoverOrderFilesService.class);
    private static final Duration WARN_INTERVAL = Duration.ofSeconds(10);

    private final OrderFileStorage storage;
    private final OrderFileEventPublisher publisher;
    private final Duration retryInterval;
    private final Duration maxWait;
    private final AdminNotifier notifier;

    private volatile List<String> inboxSnapshot = List.of();
    private volatile List<String> processingSnapshot = List.of();

    public RecoverOrderFilesService(
            OrderFileStorage storage,
            OrderFileEventPublisher publisher,
            Duration retryInterval,
            Duration maxWait,
            AdminNotifier notifier) {
        this.storage = storage;
        this.publisher = publisher;
        this.retryInterval = retryInterval;
        this.maxWait = maxWait;
        this.notifier = notifier;
    }

    @Override
    public void collectSnapshot() {
        processingSnapshot = storage.list(FileStage.PROCESSING);
        inboxSnapshot = storage.list(FileStage.INBOX);
    }

    @Override
    public void recover() throws InterruptedException {
        for (String fileId : processingSnapshot) {
            log.warn("fileId={} step=recovery result=needs-admin-check reason=left-in-processing", fileId);
        }
        if (!processingSnapshot.isEmpty()) {
            notifier.notify(new Notice("processing에 남은 파일 " + processingSnapshot.size() + "건 확인 필요", processingSnapshot.stream().map(id -> "fileId=" + id).toList()));
        }
        List<String> targets = inboxSnapshot;
        for (int i = 0; i < targets.size(); i++) {
            String fileId = targets.get(i);
            if (!publishUntilAccepted(fileId)) {
                log.error("step=recovery result=aborted remaining={} fileIds={}", targets.size() - i, targets.subList(i, targets.size()));
                notifier.notify(new Notice("기동 복구 중단: inbox 파일 " + (targets.size() - i) + "건 미처리", targets.subList(i, targets.size()).stream().map(id -> "fileId=" + id).toList()));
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
                publisher.publish(fileId);
                return true;
            } catch (OrderQueueFullException e) {
                if (e.shutdown()) {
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

package com.eai.integration.receive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.eai.integration.adapter.in.event.OrderFileEventListener;
import com.eai.integration.adapter.out.event.SpringOrderFileEventPublisher;
import com.eai.integration.adapter.out.file.FileSystemOrderFileStorage;
import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.application.service.OrderFileProcessor;
import com.eai.integration.application.service.ProcessOrderFileService;
import com.eai.integration.domain.FileStage;
import com.eai.integration.domain.OrderFileReceivedEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.task.TaskRejectedException;

class StartupRecoveryTest {

    @TempDir
    Path baseDir;

    OrderFileStorage store;

    ListAppender<ILoggingEvent> logs = new ListAppender<>();

    AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        store = new FileSystemOrderFileStorage(new StorageProperties(baseDir));
        logs.start();
        ((Logger) LoggerFactory.getLogger(StartupRecovery.class)).addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(StartupRecovery.class)).detachAppender(logs);
        if (context != null) {
            context.close();
        }
    }

    private void put(String stage, String name, long modifiedMillis) throws Exception {
        Path file = baseDir.resolve(stage).resolve(name);
        Files.write(file, "<ITEM/>".getBytes(StandardCharsets.UTF_8));
        Files.setLastModifiedTime(file, FileTime.fromMillis(modifiedMillis));
    }

    private StartupRecovery recovery(java.util.function.Consumer<Object> publisher, boolean shutdown, Duration maxWait) {
        return new StartupRecovery(store, publisher::accept, () -> shutdown, Duration.ofMillis(10), maxWait);
    }

    private String fileId(Object event) {
        return ((OrderFileReceivedEvent) event).fileId();
    }

    @Test
    void inbox에_남은_파일은_오래된_순서로_발행하고_tmp와_디렉터리는_무시한다() throws Exception {
        put("inbox", "newest.xml", 3000);
        put("inbox", "oldest.xml", 1000);
        put("inbox", "middle.xml", 2000);
        put("inbox", "c.xml.tmp", 500);
        Files.createDirectory(baseDir.resolve("inbox").resolve("dir.xml"));
        List<String> published = new ArrayList<>();
        StartupRecovery recovery = recovery(event -> published.add(fileId(event)), false, Duration.ofSeconds(5));

        recovery.afterSingletonsInstantiated();
        recovery.run(null);

        assertThat(published).containsExactly("oldest", "middle", "newest");
    }

    @Test
    void 확장자는_마지막_것만_제거한다() throws Exception {
        put("inbox", "a.xml.xml", 1000);

        assertThat(store.list(FileStage.INBOX)).containsExactly("a.xml");
    }

    @Test
    void 목록_조회_중_사라진_파일은_건너뛴다() throws Exception {
        put("inbox", "a.xml", 1000);
        Files.createSymbolicLink(baseDir.resolve("inbox").resolve("gone.xml"), baseDir.resolve("missing-target"));

        assertThat(store.list(FileStage.INBOX)).containsExactly("a");
    }

    @Test
    void 확정_이후_새로_들어온_파일은_복구가_다시_발행하지_않는다() throws Exception {
        put("inbox", "old.xml", 1000);
        List<String> published = new ArrayList<>();
        StartupRecovery recovery = recovery(event -> published.add(fileId(event)), false, Duration.ofSeconds(5));
        recovery.afterSingletonsInstantiated();

        put("inbox", "fresh.xml", 2000);
        recovery.run(null);

        assertThat(published).containsExactly("old");
    }

    @Test
    void 대기열이_가득_차면_받아줄_때까지_다시_시도한다() throws Exception {
        put("inbox", "a.xml", 1000);
        int[] attempts = {0};
        List<String> published = new ArrayList<>();
        StartupRecovery recovery = recovery(event -> {
            if (attempts[0]++ < 2) {
                throw new TaskRejectedException("full");
            }
            published.add(fileId(event));
        }, false, Duration.ofSeconds(5));

        recovery.afterSingletonsInstantiated();
        recovery.run(null);

        assertThat(published).containsExactly("a");
        assertThat(attempts[0]).isEqualTo(3);
    }

    @Test
    void executor가_종료됐으면_재시도하지_않고_중단하며_파일을_남긴다() throws Exception {
        put("inbox", "a.xml", 1000);
        put("inbox", "b.xml", 2000);
        int[] attempts = {0};
        StartupRecovery recovery = recovery(event -> {
            attempts[0]++;
            throw new TaskRejectedException("shutdown");
        }, true, Duration.ofSeconds(5));

        recovery.afterSingletonsInstantiated();
        recovery.run(null);

        assertThat(attempts[0]).isEqualTo(1);
        assertThat(store.list(FileStage.INBOX)).containsExactly("a", "b");
        assertThat(logs.list).anyMatch(e -> e.getLevel() == Level.ERROR && e.getFormattedMessage().contains("aborted"));
    }

    @Test
    void 거절이_상한_시간을_넘으면_ERROR를_남기고_중단한다() throws Exception {
        put("inbox", "a.xml", 1000);
        StartupRecovery recovery = recovery(event -> {
            throw new TaskRejectedException("full");
        }, false, Duration.ofMillis(100));

        recovery.afterSingletonsInstantiated();
        recovery.run(null);

        assertThat(store.list(FileStage.INBOX)).containsExactly("a");
        assertThat(logs.list).anyMatch(e -> e.getLevel() == Level.ERROR && e.getFormattedMessage().contains("queue-full-timeout"));
    }

    @Test
    void processing에_남은_파일은_재처리하지_않고_fileId와_함께_WARN을_남긴다() throws Exception {
        put("processing", "p.xml", 1000);
        List<String> published = new ArrayList<>();
        StartupRecovery recovery = recovery(event -> published.add("x"), false, Duration.ofSeconds(5));

        recovery.afterSingletonsInstantiated();
        recovery.run(null);

        assertThat(published).isEmpty();
        assertThat(store.list(FileStage.PROCESSING)).containsExactly("p");
        assertThat(logs.list).anyMatch(e -> e.getLevel() == Level.WARN && e.getFormattedMessage().contains("fileId=p "));
    }

    @Test
    void 실제_executor로_대기열보다_많은_파일을_오래된_순서로_모두_done으로_옮긴다() throws Exception {
        for (int i = 0; i < 8; i++) {
            put("inbox", "f" + i + ".xml", 1000L * (8 - i));
        }
        List<String> processed = Collections.synchronizedList(new ArrayList<>());
        OrderFileProcessor processor = new OrderFileProcessor() {
            @Override
            public void process(Path file) {
                processed.add(file.getFileName().toString().replace(".xml", ""));
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        context = new AnnotationConfigApplicationContext();
        TestPropertyValues.of("eai.executor.threads=1", "eai.executor.queue-capacity=1").applyTo(context);
        context.registerBean(OrderFileStorage.class, () -> store);
        context.registerBean(OrderFileProcessor.class, () -> processor);
        context.register(AsyncConfig.class, OrderFileEventListener.class, ProcessOrderFileService.class, StartupRecovery.class);
        context.refresh();

        context.getBean(StartupRecovery.class).run(null);

        await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> assertThat(store.list(FileStage.DONE)).hasSize(8));
        assertThat(store.list(FileStage.INBOX)).isEmpty();
        assertThat(processed).containsExactly("f7", "f6", "f5", "f4", "f3", "f2", "f1", "f0");
    }

    @Test
    void 복구_중_들어온_새_파일은_한_번만_처리한다() throws Exception {
        put("inbox", "old.xml", 1000);
        List<String> processed = Collections.synchronizedList(new ArrayList<>());
        OrderFileProcessor processor = new OrderFileProcessor() {
            @Override
            public void process(Path file) {
                processed.add(file.getFileName().toString().replace(".xml", ""));
            }
        };
        context = new AnnotationConfigApplicationContext();
        TestPropertyValues.of("eai.executor.threads=1", "eai.executor.queue-capacity=5").applyTo(context);
        context.registerBean(OrderFileStorage.class, () -> store);
        context.registerBean(OrderFileProcessor.class, () -> processor);
        context.register(AsyncConfig.class, OrderFileEventListener.class, ProcessOrderFileService.class, StartupRecovery.class);
        context.refresh();

        String freshId = store.saveToInbox("<ITEM/>".getBytes(StandardCharsets.UTF_8));
        context.publishEvent(new OrderFileReceivedEvent(freshId));
        context.getBean(StartupRecovery.class).run(null);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(store.list(FileStage.DONE)).hasSize(2));
        assertThat(processed).containsExactlyInAnyOrder("old", freshId);
        assertThat(logs.list).noneMatch(e -> e.getLevel().isGreaterOrEqual(Level.WARN));
    }
}

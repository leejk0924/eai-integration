package com.eai.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.eai.integration.adapter.in.event.OrderFileEventListener;
import com.eai.integration.adapter.in.startup.StartupRecoveryRunner;
import com.eai.integration.adapter.out.event.SpringOrderFileEventPublisher;
import com.eai.integration.adapter.out.file.FileSystemOrderFileStorage;
import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.application.service.OrderFileProcessor;
import com.eai.integration.application.service.ProcessOrderFileService;
import com.eai.integration.application.service.RecoverOrderFilesService;
import com.eai.integration.config.AsyncConfig;
import com.eai.integration.config.RecoveryConfig;
import com.eai.integration.config.StorageProperties;
import com.eai.integration.domain.FileStage;
import com.eai.integration.domain.OrderFileReceivedEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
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

class StartupRecoveryFlowTest {

    @TempDir
    Path baseDir;

    OrderFileStorage store;

    ListAppender<ILoggingEvent> logs = new ListAppender<>();

    AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        store = new FileSystemOrderFileStorage(new StorageProperties(baseDir));
        logs.start();
        ((Logger) LoggerFactory.getLogger(RecoverOrderFilesService.class)).addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(RecoverOrderFilesService.class)).detachAppender(logs);
        if (context != null) {
            context.close();
        }
    }

    private void put(String stage, String name, long modifiedMillis) throws Exception {
        Path file = baseDir.resolve(stage).resolve(name);
        Files.write(file, "<ITEM/>".getBytes(StandardCharsets.UTF_8));
        Files.setLastModifiedTime(file, FileTime.fromMillis(modifiedMillis));
    }

    @Test
    void 실제_executor로_대기열보다_많은_파일을_오래된_순서로_모두_done으로_옮긴다() throws Exception {
        for (int i = 0; i < 8; i++) {
            put("inbox", "f" + i + ".xml", 1000L * (8 - i));
        }
        List<String> processed = Collections.synchronizedList(new ArrayList<>());
        OrderFileProcessor processor = new OrderFileProcessor(null, null, null) {
            @Override
            public void process(String fileId, Path file) {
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
        context.registerBean(AdminNotifier.class, () -> notice -> {});
        context.register(AsyncConfig.class, RecoveryConfig.class, OrderFileEventListener.class, ProcessOrderFileService.class,
                SpringOrderFileEventPublisher.class, StartupRecoveryRunner.class);
        context.refresh();

        context.getBean(StartupRecoveryRunner.class).run(null);

        await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> assertThat(store.list(FileStage.DONE)).hasSize(8));
        assertThat(store.list(FileStage.INBOX)).isEmpty();
        assertThat(processed).containsExactly("f7", "f6", "f5", "f4", "f3", "f2", "f1", "f0");
    }

    @Test
    void 복구_중_들어온_새_파일은_한_번만_처리한다() throws Exception {
        put("inbox", "old.xml", 1000);
        List<String> processed = Collections.synchronizedList(new ArrayList<>());
        OrderFileProcessor processor = new OrderFileProcessor(null, null, null) {
            @Override
            public void process(String fileId, Path file) {
                processed.add(file.getFileName().toString().replace(".xml", ""));
            }
        };
        context = new AnnotationConfigApplicationContext();
        TestPropertyValues.of("eai.executor.threads=1", "eai.executor.queue-capacity=5").applyTo(context);
        context.registerBean(OrderFileStorage.class, () -> store);
        context.registerBean(OrderFileProcessor.class, () -> processor);
        context.registerBean(AdminNotifier.class, () -> notice -> {});
        context.register(AsyncConfig.class, RecoveryConfig.class, OrderFileEventListener.class, ProcessOrderFileService.class,
                SpringOrderFileEventPublisher.class, StartupRecoveryRunner.class);
        context.refresh();

        String freshId = store.saveToInbox("<ITEM/>".getBytes(StandardCharsets.UTF_8));
        context.publishEvent(new OrderFileReceivedEvent(freshId));
        context.getBean(StartupRecoveryRunner.class).run(null);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(store.list(FileStage.DONE)).hasSize(2));
        assertThat(processed).containsExactlyInAnyOrder("old", freshId);
        assertThat(logs.list).noneMatch(e -> e.getLevel().isGreaterOrEqual(Level.WARN));
    }
}

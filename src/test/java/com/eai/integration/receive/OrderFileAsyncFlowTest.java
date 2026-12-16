package com.eai.integration.receive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;

class OrderFileAsyncFlowTest {

    static volatile CountDownLatch release = new CountDownLatch(1);
    static volatile boolean failProcessing;

    @TempDir
    Path baseDir;

    AnnotationConfigApplicationContext context;

    @Configuration
    @Import({AsyncConfig.class, OrderFileListener.class, OrderController.class, XmlWellFormedValidator.class})
    static class TestConfig {

        static StorageProperties storage;

        @Bean
        StorageProperties storageProperties() {
            return storage;
        }

        @Bean
        OrderFileStore orderFileStore(StorageProperties properties) {
            return new OrderFileStore(properties);
        }

        @Bean
        OrderFileProcessor orderFileProcessor() {
            return new OrderFileProcessor() {
                @Override
                public void process(Path file) {
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    if (failProcessing) {
                        throw new IllegalStateException("처리 실패");
                    }
                }
            };
        }
    }

    OrderController start() {
        TestConfig.storage = new StorageProperties(baseDir);
        context = new AnnotationConfigApplicationContext();
        TestPropertyValues.of("eai.executor.threads=1", "eai.executor.queue-capacity=1").applyTo(context);
        context.register(TestConfig.class);
        context.refresh();
        return context.getBean(OrderController.class);
    }

    @BeforeEach
    void resetLatch() {
        release = new CountDownLatch(1);
    }

    @AfterEach
    void tearDown() {
        release.countDown();
        if (context != null) {
            context.close();
        }
    }

    private long count(String stage) throws Exception {
        try (Stream<Path> files = Files.list(baseDir.resolve(stage))) {
            return files.count();
        }
    }

    private static final byte[] XML = "<ITEM><ITEM_ID>I1</ITEM_ID></ITEM>".getBytes(StandardCharsets.UTF_8);

    @Test
    void 정상_파일은_done으로_이동한다() throws Exception {
        release.countDown();
        failProcessing = false;
        OrderController controller = start();

        var response = controller.receive(XML);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(count("done")).isEqualTo(1));
        assertThat(count("inbox")).isZero();
        assertThat(count("processing")).isZero();
    }

    @Test
    void 대기열이_가득_차면_파일을_지우고_503을_돌려준다() throws Exception {
        failProcessing = false;
        OrderController controller = start();

        controller.receive(XML);
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(count("processing")).isEqualTo(1));
        var queued = controller.receive(XML);
        var rejected = controller.receive(XML);

        assertThat(queued.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(count("inbox")).isEqualTo(1);

        release.countDown();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(count("done")).isEqualTo(2));
        assertThat(count("inbox")).isZero();
    }

    @Test
    void 처리_실패한_파일은_error로_이동한다() throws Exception {
        release.countDown();
        failProcessing = true;
        OrderController controller = start();

        controller.receive(XML);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(count("error")).isEqualTo(1));
        assertThat(count("done")).isZero();
        failProcessing = false;
    }
}

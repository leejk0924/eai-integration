package com.eai.integration.receive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.eai.integration.receive.OrderFileStore.Stage;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.HttpStatus;

class OrderFileAsyncFlowTest {

    @TempDir
    Path baseDir;

    AnnotationConfigApplicationContext context;

    final CountDownLatch release = new CountDownLatch(1);

    class ControlledProcessor extends OrderFileProcessor {

        volatile boolean fail;

        @Override
        public void process(Path file) {
            try {
                if (!release.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("release 대기 시간 초과");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            if (fail) {
                throw new IllegalStateException("처리 실패");
            }
        }
    }

    static class FaultyStore extends OrderFileStore {

        volatile Stage failMoveTo;
        volatile boolean failDelete;

        FaultyStore(StorageProperties properties) {
            super(properties);
        }

        @Override
        public void move(String fileId, Stage from, Stage to) {
            if (to == failMoveTo) {
                throw new UncheckedIOException(new java.io.IOException("이동 실패"));
            }
            super.move(fileId, from, to);
        }

        @Override
        public void delete(Stage stage, String fileId) {
            if (failDelete) {
                throw new UncheckedIOException(new java.io.IOException("삭제 실패"));
            }
            super.delete(stage, fileId);
        }
    }

    ControlledProcessor processor = new ControlledProcessor();
    FaultyStore store;

    OrderController start() {
        store = new FaultyStore(new StorageProperties(baseDir));
        context = new AnnotationConfigApplicationContext();
        TestPropertyValues.of("eai.executor.threads=1", "eai.executor.queue-capacity=1").applyTo(context);
        context.registerBean(OrderFileStore.class, () -> store);
        context.registerBean(OrderFileProcessor.class, () -> processor);
        context.register(AsyncConfig.class, OrderFileListener.class, OrderController.class, XmlWellFormedValidator.class);
        context.refresh();
        return context.getBean(OrderController.class);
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

    private static byte[] xml(int n) {
        return ("<ITEM><ITEM_ID>I" + n + "</ITEM_ID></ITEM>").getBytes(StandardCharsets.UTF_8);
    }

    private Path file(String stage, String fileId) {
        return baseDir.resolve(stage).resolve(fileId + ".xml");
    }

    @Test
    void 정상_파일은_done으로_이동한다() throws Exception {
        release.countDown();
        OrderController controller = start();

        var response = controller.receive(xml(1));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        String fileId = response.getBody().get("fileId");
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(file("done", fileId)).exists());
        assertThat(Files.readAllBytes(file("done", fileId))).isEqualTo(xml(1));
        assertThat(count("inbox")).isZero();
        assertThat(count("processing")).isZero();
    }

    @Test
    void 대기열이_가득_차면_거절된_파일만_지우고_503을_돌려준다() throws Exception {
        OrderController controller = start();

        var first = controller.receive(xml(1));
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(count("processing")).isEqualTo(1));
        var queued = controller.receive(xml(2));
        var rejected = controller.receive(xml(3));

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(queued.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        String firstId = first.getBody().get("fileId");
        String queuedId = queued.getBody().get("fileId");
        assertThat(file("processing", firstId)).exists();
        assertThat(file("inbox", queuedId)).exists();
        assertThat(count("inbox")).isEqualTo(1);

        release.countDown();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(count("done")).isEqualTo(2));
        assertThat(Files.readAllBytes(file("done", firstId))).isEqualTo(xml(1));
        assertThat(Files.readAllBytes(file("done", queuedId))).isEqualTo(xml(2));
        assertThat(count("inbox")).isZero();
        assertThat(count("error")).isZero();
    }

    @Test
    void 포화_시_삭제가_실패해도_503을_유지하고_파일을_error로_격리한다() throws Exception {
        OrderController controller = start();
        controller.receive(xml(1));
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(count("processing")).isEqualTo(1));
        controller.receive(xml(2));
        store.failDelete = true;

        var rejected = controller.receive(xml(3));

        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(count("error")).isEqualTo(1);
        assertThat(count("inbox")).isEqualTo(1);
    }

    @Test
    void 포화_시_삭제와_격리가_모두_실패해도_503을_유지한다() throws Exception {
        OrderController controller = start();
        controller.receive(xml(1));
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(count("processing")).isEqualTo(1));
        controller.receive(xml(2));
        store.failDelete = true;
        store.failMoveTo = Stage.ERROR;

        var rejected = controller.receive(xml(3));

        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(count("inbox")).isEqualTo(2);
    }

    @Test
    void 처리_실패한_파일은_error로_이동한다() throws Exception {
        release.countDown();
        processor.fail = true;
        OrderController controller = start();

        String fileId = controller.receive(xml(1)).getBody().get("fileId");

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(file("error", fileId)).exists());
        assertThat(count("done")).isZero();
        assertThat(count("processing")).isZero();
    }

    @Test
    void done_이동이_실패하면_error로_옮기지_않고_processing에_남긴다() throws Exception {
        release.countDown();
        OrderController controller = start();
        store.failMoveTo = Stage.DONE;

        String fileId = controller.receive(xml(1)).getBody().get("fileId");

        await().during(500, TimeUnit.MILLISECONDS).atMost(5, TimeUnit.SECONDS)
                .untilAsserted(() -> assertThat(file("processing", fileId)).exists());
        assertThat(count("error")).isZero();
        assertThat(count("done")).isZero();
    }

    @Test
    void inbox에서_processing_이동이_실패하면_inbox에_남기고_처리하지_않는다() throws Exception {
        release.countDown();
        OrderController controller = start();
        store.failMoveTo = Stage.PROCESSING;

        String fileId = controller.receive(xml(1)).getBody().get("fileId");

        await().during(500, TimeUnit.MILLISECONDS).atMost(5, TimeUnit.SECONDS)
                .untilAsserted(() -> assertThat(file("inbox", fileId)).exists());
        assertThat(count("processing")).isZero();
        assertThat(count("done")).isZero();
        assertThat(count("error")).isZero();
    }

    @Test
    void 처리_스레드는_1개만_허용한다() {
        assertThatThrownBy(() -> new ExecutorProperties(2, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExecutorProperties(1, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}

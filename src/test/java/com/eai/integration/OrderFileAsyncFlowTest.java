package com.eai.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.eai.integration.adapter.in.event.OrderFileEventListener;
import com.eai.integration.adapter.in.web.OrderController;
import com.eai.integration.adapter.out.event.SpringOrderFileEventPublisher;
import com.eai.integration.adapter.out.file.FileSystemOrderFileStorage;
import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.application.service.OrderFileProcessor;
import com.eai.integration.application.service.ProcessOrderFileService;
import com.eai.integration.application.service.ReceiveOrderFileService;
import com.eai.integration.application.service.XmlWellFormedValidator;
import com.eai.integration.config.AsyncConfig;
import com.eai.integration.config.ExecutorProperties;
import com.eai.integration.config.StorageProperties;
import com.eai.integration.domain.FileStage;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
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
    final List<Notice> notices = new CopyOnWriteArrayList<>();

    class ControlledProcessor extends OrderFileProcessor {

        ControlledProcessor() {
            super(null, null, null);
        }


        volatile boolean fail;

        @Override
        public void process(String fileId, Path file) {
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

    static class FaultyStorage extends FileSystemOrderFileStorage {

        volatile FileStage failMoveTo;
        volatile boolean failDelete;

        FaultyStorage(StorageProperties properties) {
            super(properties);
        }

        @Override
        public void move(String fileId, FileStage from, FileStage to) {
            if (to == failMoveTo) {
                throw new UncheckedIOException(new java.io.IOException("이동 실패"));
            }
            super.move(fileId, from, to);
        }

        @Override
        public void delete(FileStage stage, String fileId) {
            if (failDelete) {
                throw new UncheckedIOException(new java.io.IOException("삭제 실패"));
            }
            super.delete(stage, fileId);
        }
    }

    ControlledProcessor processor = new ControlledProcessor();
    FaultyStorage store;

    OrderController start() {
        store = new FaultyStorage(new StorageProperties(baseDir));
        context = new AnnotationConfigApplicationContext();
        TestPropertyValues.of("eai.executor.threads=1", "eai.executor.queue-capacity=1").applyTo(context);
        context.registerBean(OrderFileStorage.class, () -> store);
        context.registerBean(OrderFileProcessor.class, () -> processor);
        context.registerBean(AdminNotifier.class, () -> notices::add);
        context.register(AsyncConfig.class, OrderFileEventListener.class, OrderController.class, ReceiveOrderFileService.class,
                ProcessOrderFileService.class, SpringOrderFileEventPublisher.class, XmlWellFormedValidator.class);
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
        store.failMoveTo = FileStage.ERROR;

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
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> assertThat(notices).hasSize(1));
        assertThat(notices.get(0).title()).isEqualTo("주문 파일 처리 실패");
        assertThat(notices.get(0).lines()).containsExactly("fileId=" + fileId, "error=IllegalStateException");
    }

    @Test
    void done_이동이_실패하면_error로_옮기지_않고_processing에_남긴다() throws Exception {
        release.countDown();
        OrderController controller = start();
        store.failMoveTo = FileStage.DONE;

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
        store.failMoveTo = FileStage.PROCESSING;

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

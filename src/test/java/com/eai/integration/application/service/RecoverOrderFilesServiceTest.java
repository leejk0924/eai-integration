package com.eai.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.application.port.out.OrderFileEventPublisher;
import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.application.port.out.OrderQueueFullException;
import com.eai.integration.domain.FileStage;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskRejectedException;

class RecoverOrderFilesServiceTest {

    static class FakeStorage implements OrderFileStorage {

        final Map<FileStage, List<String>> files = new EnumMap<>(FileStage.class);

        List<String> in(FileStage stage) {
            return files.computeIfAbsent(stage, key -> new ArrayList<>());
        }

        @Override
        public List<String> list(FileStage stage) {
            return List.copyOf(in(stage));
        }

        @Override
        public String saveToInbox(byte[] content) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void move(String fileId, FileStage from, FileStage to) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(FileStage stage, String fileId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Path path(FileStage stage, String fileId) {
            throw new UnsupportedOperationException();
        }
    }

    FakeStorage storage = new FakeStorage();

    List<Notice> notices = new ArrayList<>();

    ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void setUp() {
        logs.start();
        ((Logger) LoggerFactory.getLogger(RecoverOrderFilesService.class)).addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(RecoverOrderFilesService.class)).detachAppender(logs);
    }

    private RecoverOrderFilesService recovery(OrderFileEventPublisher publisher, Duration maxWait) {
        return new RecoverOrderFilesService(storage, publisher, Duration.ofMillis(10), maxWait, notices::add);
    }

    @Test
    void inbox_목록_순서대로_발행한다() throws Exception {
        storage.in(FileStage.INBOX).addAll(List.of("oldest", "middle", "newest"));
        List<String> published = new ArrayList<>();
        RecoverOrderFilesService recovery = recovery(published::add, Duration.ofSeconds(5));

        recovery.collectSnapshot();
        recovery.recover();

        assertThat(published).containsExactly("oldest", "middle", "newest");
    }

    @Test
    void 확정_이후_새로_들어온_파일은_복구가_다시_발행하지_않는다() throws Exception {
        storage.in(FileStage.INBOX).add("old");
        List<String> published = new ArrayList<>();
        RecoverOrderFilesService recovery = recovery(published::add, Duration.ofSeconds(5));
        recovery.collectSnapshot();

        storage.in(FileStage.INBOX).add("fresh");
        recovery.recover();

        assertThat(published).containsExactly("old");
    }

    @Test
    void 대기열이_가득_차면_받아줄_때까지_다시_시도한다() throws Exception {
        storage.in(FileStage.INBOX).add("a");
        int[] attempts = {0};
        List<String> published = new ArrayList<>();
        RecoverOrderFilesService recovery = recovery(fileId -> {
            if (attempts[0]++ < 2) {
                throw new OrderQueueFullException(new TaskRejectedException("full"), false);
            }
            published.add(fileId);
        }, Duration.ofSeconds(5));

        recovery.collectSnapshot();
        recovery.recover();

        assertThat(published).containsExactly("a");
        assertThat(attempts[0]).isEqualTo(3);
    }

    @Test
    void executor가_종료됐으면_재시도하지_않고_중단하며_파일을_남긴다() throws Exception {
        storage.in(FileStage.INBOX).addAll(List.of("a", "b"));
        int[] attempts = {0};
        RecoverOrderFilesService recovery = recovery(fileId -> {
            attempts[0]++;
            throw new OrderQueueFullException(new TaskRejectedException("shutdown"), true);
        }, Duration.ofSeconds(5));

        recovery.collectSnapshot();
        recovery.recover();

        assertThat(attempts[0]).isEqualTo(1);
        assertThat(storage.list(FileStage.INBOX)).containsExactly("a", "b");
        assertThat(logs.list).anyMatch(e -> e.getLevel() == Level.ERROR && e.getFormattedMessage().contains("executor-shutdown"));
        assertThat(logs.list).anyMatch(e -> e.getLevel() == Level.ERROR && e.getFormattedMessage().contains("aborted"));
    }

    @Test
    void 거절이_상한_시간을_넘으면_ERROR를_남기고_중단한다() throws Exception {
        storage.in(FileStage.INBOX).add("a");
        RecoverOrderFilesService recovery = recovery(fileId -> {
            throw new OrderQueueFullException(new TaskRejectedException("full"), false);
        }, Duration.ofMillis(100));

        recovery.collectSnapshot();
        recovery.recover();

        assertThat(storage.list(FileStage.INBOX)).containsExactly("a");
        assertThat(logs.list).anyMatch(e -> e.getLevel() == Level.ERROR && e.getFormattedMessage().contains("queue-full-timeout"));
        assertThat(notices).extracting(Notice::title).containsExactly("기동 복구 중단: inbox 파일 1건 미처리");
    }

    @Test
    void processing에_남은_파일은_재처리하지_않고_fileId와_함께_WARN을_남긴다() throws Exception {
        storage.in(FileStage.PROCESSING).add("p");
        List<String> published = new ArrayList<>();
        RecoverOrderFilesService recovery = recovery(published::add, Duration.ofSeconds(5));

        recovery.collectSnapshot();
        recovery.recover();

        assertThat(published).isEmpty();
        assertThat(storage.list(FileStage.PROCESSING)).containsExactly("p");
        assertThat(logs.list).anyMatch(e -> e.getLevel() == Level.WARN && e.getFormattedMessage().contains("fileId=p "));
        assertThat(notices).hasSize(1);
        assertThat(notices.get(0).title()).isEqualTo("processing에 남은 파일 1건 확인 필요");
        assertThat(notices.get(0).lines()).containsExactly("fileId=p");
    }
}

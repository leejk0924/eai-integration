package com.eai.integration.receive;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.receive.OrderFileStore.Stage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.task.TaskRejectedException;

class StartupRecoveryTest {

    @TempDir
    Path baseDir;

    OrderFileStore store;

    @BeforeEach
    void setUp() {
        store = new OrderFileStore(new StorageProperties(baseDir));
    }

    private void put(String stage, String name) throws Exception {
        Files.write(baseDir.resolve(stage).resolve(name), "<ITEM/>".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void inbox에_남은_파일은_모두_다시_발행한다() throws Exception {
        put("inbox", "a.xml");
        put("inbox", "b.xml");
        put("inbox", "c.xml.tmp");
        List<String> published = new ArrayList<>();
        StartupRecovery recovery = new StartupRecovery(store,
                event -> published.add(((OrderFileReceivedEvent) event).fileId()));

        recovery.run(null);

        assertThat(published).containsExactlyInAnyOrder("a", "b");
    }

    @Test
    void 대기열이_가득_차면_받아줄_때까지_다시_시도한다() throws Exception {
        put("inbox", "a.xml");
        int[] attempts = {0};
        List<String> published = new ArrayList<>();
        StartupRecovery recovery = new StartupRecovery(store, event -> {
            if (attempts[0]++ < 2) {
                throw new TaskRejectedException("full");
            }
            published.add(((OrderFileReceivedEvent) event).fileId());
        });

        recovery.run(null);

        assertThat(published).containsExactly("a");
        assertThat(attempts[0]).isEqualTo(3);
    }

    @Test
    void processing에_남은_파일은_재처리하지_않고_그대로_둔다() throws Exception {
        put("processing", "p.xml");
        List<String> published = new ArrayList<>();
        StartupRecovery recovery = new StartupRecovery(store, event -> published.add("x"));

        recovery.run(null);

        assertThat(published).isEmpty();
        assertThat(store.list(Stage.PROCESSING)).containsExactly("p");
    }
}

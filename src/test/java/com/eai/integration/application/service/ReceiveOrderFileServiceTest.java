package com.eai.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.adapter.out.file.FileSystemOrderFileStorage;
import com.eai.integration.application.port.in.ReceiveResult;
import com.eai.integration.application.port.out.OrderQueueFullException;
import com.eai.integration.config.StorageProperties;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.task.TaskRejectedException;

class ReceiveOrderFileServiceTest {

    @TempDir
    Path baseDir;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void 발행이_거절되면_executor_종료_여부와_무관하게_QueueFull을_돌려주고_inbox_파일을_지운다(boolean shutdown) throws Exception {
        var storage = new FileSystemOrderFileStorage(new StorageProperties(baseDir));
        var service = new ReceiveOrderFileService(new XmlWellFormedValidator(), storage, fileId -> {
            throw new OrderQueueFullException(new TaskRejectedException("rejected"), shutdown);
        });

        ReceiveResult result = service.receive("<ITEM/>".getBytes(StandardCharsets.UTF_8));

        assertThat(result).isSameAs(ReceiveResult.QueueFull.INSTANCE);
        try (Stream<Path> files = Files.list(baseDir.resolve("inbox"))) {
            assertThat(files).isEmpty();
        }
    }
}

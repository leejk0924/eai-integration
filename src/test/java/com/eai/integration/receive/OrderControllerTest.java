package com.eai.integration.receive;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;

class OrderControllerTest {

    @TempDir
    Path baseDir;

    OrderController controller;

    @BeforeEach
    void setUp() {
        OrderFileStore store = new OrderFileStore(new StorageProperties(baseDir));
        controller = new OrderController(new XmlWellFormedValidator(), store);
    }

    private long inboxFileCount() throws Exception {
        try (Stream<Path> files = Files.list(baseDir.resolve("inbox"))) {
            return files.count();
        }
    }

    @Test
    void 정상_XML은_202와_fileId를_돌려주고_inbox에_저장한다() throws Exception {
        byte[] xml = "<ITEM><ITEM_ID>I1</ITEM_ID></ITEM>".getBytes(StandardCharsets.UTF_8);

        var response = controller.receive(xml);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        String fileId = response.getBody().get("fileId");
        assertThat(Files.readAllBytes(baseDir.resolve("inbox").resolve(fileId + ".xml"))).isEqualTo(xml);
        assertThat(inboxFileCount()).isEqualTo(1);
    }

    @Test
    void 깨진_XML은_400이고_파일을_남기지_않는다() throws Exception {
        var response = controller.receive("<ITEM><ITEM_ID>I1</ITEM>".getBytes(StandardCharsets.UTF_8));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(inboxFileCount()).isZero();
    }
}

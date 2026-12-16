package com.eai.integration.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.adapter.out.file.FileSystemOrderFileStorage;
import com.eai.integration.application.service.ReceiveOrderFileService;
import com.eai.integration.application.service.XmlWellFormedValidator;
import com.eai.integration.receive.StorageProperties;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderControllerTest {

    @TempDir
    Path baseDir;

    OrderController controller;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        var storage = new FileSystemOrderFileStorage(new StorageProperties(baseDir));
        controller = new OrderController(new ReceiveOrderFileService(new XmlWellFormedValidator(), storage, fileId -> {}));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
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
        assertThat(response.getBody()).containsEntry("error", "XML 형식이 올바르지 않습니다");
        assertThat(inboxFileCount()).isZero();
    }

    @Test
    void HTTP로_정상_XML을_보내면_202이고_다중_루트와_선언을_원본_그대로_저장한다() throws Exception {
        byte[] xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><HEADER><USER_ID>U1</USER_ID></HEADER>\n<ITEM/>".getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_XML).content(xml))
                .andExpect(status().isAccepted());

        try (Stream<Path> files = Files.list(baseDir.resolve("inbox"))) {
            Path saved = files.findFirst().orElseThrow();
            assertThat(Files.readAllBytes(saved)).isEqualTo(xml);
        }
    }

    @Test
    void HTTP로_일반_문자열을_보내면_400이고_파일을_남기지_않는다() throws Exception {
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_XML).content("hello"))
                .andExpect(status().isBadRequest());

        assertThat(inboxFileCount()).isZero();
    }

    @Test
    void XML을_응답으로_요구하면_파일을_저장하기_전에_406이다() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_XML)
                        .accept(MediaType.APPLICATION_XML)
                        .content("<ITEM/>"))
                .andExpect(status().isNotAcceptable());

        assertThat(inboxFileCount()).isZero();
    }

    @Test
    void XML이_아닌_콘텐츠_타입은_415이고_파일을_남기지_않는다() throws Exception {
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType());

        assertThat(inboxFileCount()).isZero();
    }

    @Test
    void 저장에_실패하면_예외를_던지고_임시_파일을_남기지_않는다() throws Exception {
        Files.delete(baseDir.resolve("inbox"));
        Files.createFile(baseDir.resolve("inbox"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> controller.receive("<ITEM/>".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(java.io.UncheckedIOException.class);

        assertThat(Files.isRegularFile(baseDir.resolve("inbox"))).isTrue();
        try (Stream<Path> files = Files.walk(baseDir)) {
            assertThat(files.filter(p -> p.toString().endsWith(".tmp"))).isEmpty();
        }
    }
}

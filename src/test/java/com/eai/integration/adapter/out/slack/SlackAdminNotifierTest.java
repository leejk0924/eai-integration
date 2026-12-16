package com.eai.integration.adapter.out.slack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.config.SlackProperties;
import com.eai.integration.support.LogCapture;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SlackAdminNotifierTest {

    final List<String> bodies = new CopyOnWriteArrayList<>();
    final List<String> contentTypes = new CopyOnWriteArrayList<>();
    volatile int responseStatus = 200;
    final CountDownLatch releaseStalled = new CountDownLatch(1);
    HttpServer server;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/hook", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            contentTypes.add(exchange.getRequestHeaders().getFirst("Content-Type"));
            exchange.sendResponseHeaders(responseStatus, -1);
            exchange.close();
        });
        server.createContext("/stall", exchange -> {
            exchange.sendResponseHeaders(200, 100);
            try {
                releaseStalled.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        releaseStalled.countDown();
        server.stop(0);
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort() + "/hook";
    }

    final Notice notice = new Notice("영수증 업로드 실패 2건", List.of("orderId=A001", "orderId=A003"));

    @Test
    void URL이_있으면_제목과_항목을_한_메시지로_묶어_보낸다() {
        new SlackAdminNotifier(new SlackProperties(url())).notify(notice);

        assertThat(bodies).hasSize(1);
        assertThat(bodies.get(0)).isEqualTo("{\"text\":\"영수증 업로드 실패 2건\\norderId=A001\\norderId=A003\"}");
        assertThat(contentTypes.get(0)).startsWith("application/json");
    }

    @Test
    void URL이_없으면_전송하지_않고_로그로만_남긴다() {
        try (LogCapture capture = new LogCapture(SlackAdminNotifier.class)) {
            new SlackAdminNotifier(new SlackProperties("")).notify(notice);
            new SlackAdminNotifier(new SlackProperties(null)).notify(notice);

            assertThat(bodies).isEmpty();
            assertThat(capture.messages()).hasSize(2);
            assertThat(capture.messages().get(0)).contains("영수증 업로드 실패 2건", "orderId=A001");
        }
    }

    @Test
    void URL이_있어도_알림_내용은_로그에도_남긴다() {
        try (LogCapture capture = new LogCapture(SlackAdminNotifier.class)) {
            new SlackAdminNotifier(new SlackProperties(url())).notify(notice);

            assertThat(capture.messages()).anyMatch(m -> m.contains("영수증 업로드 실패 2건"));
        }
    }

    @Test
    void 전송이_실패해도_예외를_던지지_않고_로그를_남긴다() {
        responseStatus = 500;
        try (LogCapture capture = new LogCapture(SlackAdminNotifier.class)) {
            assertThatCode(() -> new SlackAdminNotifier(new SlackProperties(url())).notify(notice)).doesNotThrowAnyException();

            assertThat(capture.messages()).anyMatch(m -> m.contains("Slack 알림 전송 실패") && m.contains("500"));
        }
    }

    @Test
    void 연결할_수_없어도_예외를_던지지_않는다() {
        server.stop(0);

        assertThatCode(() -> new SlackAdminNotifier(new SlackProperties(url())).notify(notice)).doesNotThrowAnyException();
    }

    @Test
    void 응답_본문이_멈춰도_제한_시간_안에_돌아온다() {
        String stalled = "http://localhost:" + server.getAddress().getPort() + "/stall";
        long start = System.nanoTime();

        try (LogCapture capture = new LogCapture(SlackAdminNotifier.class)) {
            new SlackAdminNotifier(new SlackProperties(stalled)).notify(notice);

            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(8));
            assertThat(capture.messages()).anyMatch(m -> m.contains("Slack 알림 전송 실패") && m.contains("TimeoutException"));
        }
    }

    @Test
    void 중단되면_중단_플래그를_복원하고_돌아온다() throws Exception {
        String stalled = "http://localhost:" + server.getAddress().getPort() + "/stall";
        boolean[] interrupted = new boolean[1];
        Thread thread = new Thread(() -> {
            new SlackAdminNotifier(new SlackProperties(stalled)).notify(notice);
            interrupted[0] = Thread.currentThread().isInterrupted();
        });

        thread.start();
        Thread.sleep(500);
        thread.interrupt();
        thread.join(3000);

        assertThat(thread.isAlive()).isFalse();
        assertThat(interrupted[0]).isTrue();
    }

    @Test
    void URL이_잘못되어도_토큰과_원인_예외를_로그에_남기지_않는다() {
        String broken = "http://localhost:1/services/SECRET-TOKEN ";

        try (LogCapture capture = new LogCapture(SlackAdminNotifier.class)) {
            assertThatCode(() -> new SlackAdminNotifier(new SlackProperties(broken)).notify(notice)).doesNotThrowAnyException();

            assertThat(capture.messages()).anyMatch(m -> m.contains("Slack 알림 전송 실패"));
            assertThat(capture.messages()).noneMatch(m -> m.contains("SECRET-TOKEN"));
            assertThat(capture.hasThrowable()).isFalse();
        }
    }

    @Test
    void 연결_실패_로그에도_URL을_남기지_않는다() {
        String refused = "http://localhost:1/services/SECRET-TOKEN";

        try (LogCapture capture = new LogCapture(SlackAdminNotifier.class)) {
            new SlackAdminNotifier(new SlackProperties(refused)).notify(notice);

            assertThat(capture.messages()).noneMatch(m -> m.contains("SECRET-TOKEN"));
            assertThat(capture.hasThrowable()).isFalse();
        }
    }
}

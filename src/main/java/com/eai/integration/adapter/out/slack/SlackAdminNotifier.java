package com.eai.integration.adapter.out.slack;

import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.config.SlackProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class SlackAdminNotifier implements AdminNotifier {

    private static final Logger log = LoggerFactory.getLogger(SlackAdminNotifier.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final SlackProperties properties;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Override
    public void notify(Notice notice) {
        String text = text(notice);
        log.warn("관리자 알림\n{}", text);
        if (!properties.enabled()) {
            return;
        }
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(properties.webhookUrl()))
                    .timeout(TIMEOUT)
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(Map.of("text", text))))
                    .build();
        } catch (RuntimeException e) {
            log.error("Slack 알림 전송 실패: Webhook URL 또는 요청을 만들 수 없다 ({}) title={}", e.getClass().getSimpleName(), notice.title());
            return;
        }
        send(request, notice);
    }

    private void send(HttpRequest request, Notice notice) {
        CompletableFuture<HttpResponse<Void>> future = client.sendAsync(request, HttpResponse.BodyHandlers.discarding());
        try {
            HttpResponse<Void> response = future.orTimeout(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS).get();
            if (response.statusCode() / 100 != 2) {
                log.error("Slack 알림 전송 실패: HTTP {} title={}", response.statusCode(), notice.title());
            }
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            log.error("Slack 알림 전송이 중단됐다: title={}", notice.title());
        } catch (ExecutionException e) {
            future.cancel(true);
            log.error("Slack 알림 전송 실패: {} title={}", e.getCause().getClass().getSimpleName(), notice.title());
        }
    }

    private static String text(Notice notice) {
        return notice.title() + "\n" + String.join("\n", notice.lines());
    }
}

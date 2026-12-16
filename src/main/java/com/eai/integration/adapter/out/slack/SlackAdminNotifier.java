package com.eai.integration.adapter.out.slack;

import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.config.SlackProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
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
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(properties.webhookUrl()))
                    .timeout(TIMEOUT)
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(Map.of("text", text))))
                    .build();
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() / 100 != 2) {
                log.error("Slack 알림 전송 실패: HTTP {} title={}", response.statusCode(), notice.title());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Slack 알림 전송이 중단됐다: title={}", notice.title());
        } catch (RuntimeException | java.io.IOException e) {
            log.error("Slack 알림 전송 실패: title={}", notice.title(), e);
        }
    }

    private static String text(Notice notice) {
        return notice.title() + "\n" + String.join("\n", notice.lines());
    }
}

package com.eai.integration.receive;

import com.eai.integration.receive.OrderFileStore.Stage;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    private final XmlWellFormedValidator validator;
    private final OrderFileStore store;
    private final ApplicationEventPublisher publisher;

    @PostMapping(
            consumes = {MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_XML_VALUE},
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> receive(@RequestBody byte[] content) {
        if (!validator.isWellFormed(content)) {
            return ResponseEntity.badRequest().body(Map.of("error", "XML 형식이 올바르지 않습니다"));
        }
        String fileId = store.saveToInbox(content);
        try {
            publisher.publishEvent(new OrderFileReceivedEvent(fileId));
        } catch (TaskRejectedException e) {
            discardRejected(fileId);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "처리 대기열이 가득 찼습니다. 잠시 후 다시 보내주세요"));
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("fileId", fileId));
    }

    private void discardRejected(String fileId) {
        try {
            store.delete(Stage.INBOX, fileId);
            return;
        } catch (RuntimeException deleteError) {
            log.error(StageLog.failure(fileId, "discard-rejected", "inbox", "deleted", deleteError), deleteError);
        }
        try {
            store.move(fileId, Stage.INBOX, Stage.ERROR);
            log.warn(StageLog.success(fileId, "isolate-rejected", "inbox", "error"));
        } catch (RuntimeException moveError) {
            log.error(StageLog.failure(fileId, "isolate-rejected", "inbox", "error", moveError), moveError);
        }
    }
}

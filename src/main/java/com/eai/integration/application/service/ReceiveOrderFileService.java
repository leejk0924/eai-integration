package com.eai.integration.application.service;

import com.eai.integration.application.port.in.ReceiveOrderFileUseCase;
import com.eai.integration.application.port.in.ReceiveResult;
import com.eai.integration.application.port.out.OrderFileEventPublisher;
import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.application.port.out.OrderQueueFullException;
import com.eai.integration.domain.FileStage;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReceiveOrderFileService implements ReceiveOrderFileUseCase {

    private static final Logger log = LoggerFactory.getLogger(ReceiveOrderFileService.class);

    private final XmlWellFormedValidator validator;
    private final OrderFileStorage storage;
    private final OrderFileEventPublisher publisher;

    @Override
    public ReceiveResult receive(byte[] content) {
        if (!validator.isWellFormed(content)) {
            return ReceiveResult.InvalidXml.INSTANCE;
        }
        String fileId = storage.saveToInbox(content);
        try {
            publisher.publish(fileId);
        } catch (OrderQueueFullException e) {
            discardRejected(fileId);
            return ReceiveResult.QueueFull.INSTANCE;
        }
        return new ReceiveResult.Accepted(fileId);
    }

    private void discardRejected(String fileId) {
        try {
            storage.delete(FileStage.INBOX, fileId);
            return;
        } catch (RuntimeException deleteError) {
            log.error(StageLog.failure(fileId, "discard-rejected", "inbox", "deleted", deleteError), deleteError);
        }
        try {
            storage.move(fileId, FileStage.INBOX, FileStage.ERROR);
            log.warn(StageLog.success(fileId, "isolate-rejected", "inbox", "error"));
        } catch (RuntimeException moveError) {
            log.error(StageLog.failure(fileId, "isolate-rejected", "inbox", "error", moveError), moveError);
        }
    }
}

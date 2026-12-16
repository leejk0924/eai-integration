package com.eai.integration.application.service;

import com.eai.integration.application.port.in.ProcessOrderFileUseCase;
import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.domain.FileStage;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProcessOrderFileService implements ProcessOrderFileUseCase {

    private static final Logger log = LoggerFactory.getLogger(ProcessOrderFileService.class);

    private final OrderFileStorage storage;
    private final OrderFileProcessor processor;
    private final AdminNotifier notifier;

    @Override
    public void process(String fileId) {
        if (!move(fileId, "start-processing", FileStage.INBOX, FileStage.PROCESSING)) {
            return;
        }
        try {
            processor.process(fileId, storage.path(FileStage.PROCESSING, fileId));
        } catch (RuntimeException e) {
            log.error(StageLog.failure(fileId, "process", name(FileStage.PROCESSING), name(FileStage.PROCESSING), e), e);
            move(fileId, "fail-processing", FileStage.PROCESSING, FileStage.ERROR);
            notifier.notify(new Notice("주문 파일 처리 실패", List.of("fileId=" + fileId, "error=" + e.getClass().getSimpleName())));
            return;
        }
        move(fileId, "complete-processing", FileStage.PROCESSING, FileStage.DONE);
    }

    private boolean move(String fileId, String step, FileStage from, FileStage to) {
        try {
            storage.move(fileId, from, to);
        } catch (RuntimeException e) {
            log.error(StageLog.failure(fileId, step, name(from), name(to), e), e);
            return false;
        }
        log.info(StageLog.success(fileId, step, name(from), name(to)));
        return true;
    }

    private static String name(FileStage stage) {
        return stage.name().toLowerCase(Locale.ROOT);
    }
}

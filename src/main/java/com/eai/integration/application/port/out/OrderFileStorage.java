package com.eai.integration.application.port.out;

import com.eai.integration.domain.FileStage;
import java.nio.file.Path;
import java.util.List;

public interface OrderFileStorage {

    String saveToInbox(byte[] content);

    void move(String fileId, FileStage from, FileStage to);

    void delete(FileStage stage, String fileId);

    List<String> list(FileStage stage);

    Path path(FileStage stage, String fileId);
}

package com.eai.integration.application.port.in;

public interface UploadReceiptsUseCase {

    void uploadReceipts(int limit);

    void recoverUploading();
}

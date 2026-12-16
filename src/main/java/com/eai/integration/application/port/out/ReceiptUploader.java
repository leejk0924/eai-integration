package com.eai.integration.application.port.out;

import com.eai.integration.domain.Receipt;

public interface ReceiptUploader {

    UploadResult upload(Receipt receipt);

    enum UploadResult {
        UPLOADED,
        ALREADY_EXISTS
    }
}

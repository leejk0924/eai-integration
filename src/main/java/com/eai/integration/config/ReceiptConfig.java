package com.eai.integration.config;

import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ReceiptUploader;
import com.eai.integration.application.service.UploadReceiptsService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ReceiptConfig {

    @Bean
    public UploadReceiptsUseCase uploadReceiptsUseCase(OrderRepository orders, ReceiptUploader uploader, ApplicantProperties applicant, AdminNotifier notifier) {
        return new UploadReceiptsService(orders, uploader, applicant.name(), notifier);
    }
}

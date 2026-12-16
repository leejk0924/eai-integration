package com.eai.integration.config;

import com.eai.integration.application.port.in.RecoverOrderFilesUseCase;
import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.application.port.out.OrderFileEventPublisher;
import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.application.service.RecoverOrderFilesService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RecoveryConfig {

    @Bean
    public RecoverOrderFilesUseCase recoverOrderFilesUseCase(OrderFileStorage storage, OrderFileEventPublisher publisher, AdminNotifier notifier) {
        return new RecoverOrderFilesService(
                storage,
                publisher,
                RecoverOrderFilesService.DEFAULT_RETRY_INTERVAL,
                RecoverOrderFilesService.DEFAULT_MAX_WAIT,
                notifier);
    }
}

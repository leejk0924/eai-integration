package com.eai.integration.adapter.in.startup;

import com.eai.integration.application.port.in.RecoverOrderFilesUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StartupRecoveryRunner implements SmartInitializingSingleton, ApplicationRunner {

    private final RecoverOrderFilesUseCase useCase;

    @Override
    public void afterSingletonsInstantiated() {
        useCase.collectSnapshot();
    }

    @Override
    public void run(ApplicationArguments args) throws InterruptedException {
        useCase.recover();
    }
}

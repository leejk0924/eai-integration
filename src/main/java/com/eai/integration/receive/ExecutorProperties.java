package com.eai.integration.receive;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai.executor")
public record ExecutorProperties(int threads, int queueCapacity) {

    public ExecutorProperties {
        if (threads != 1) {
            throw new IllegalArgumentException("eai.executor.threads는 1만 지원한다(ADR-0004, ADR-0005): " + threads);
        }
        if (queueCapacity < 0) {
            throw new IllegalArgumentException("eai.executor.queue-capacity는 0 이상이어야 한다: " + queueCapacity);
        }
    }
}

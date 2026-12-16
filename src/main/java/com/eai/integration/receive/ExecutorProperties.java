package com.eai.integration.receive;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai.executor")
public record ExecutorProperties(int threads, int queueCapacity) {
}

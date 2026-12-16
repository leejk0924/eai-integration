package com.eai.integration.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai.notify.slack")
public record SlackProperties(String webhookUrl) {

    public boolean enabled() {
        return webhookUrl != null && !webhookUrl.isBlank();
    }
}

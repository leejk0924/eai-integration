package com.eai.integration.config;

import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai")
public record TimeProperties(ZoneId timeZone) {

    public TimeProperties {
        if (timeZone == null) {
            throw new IllegalArgumentException("eai.time-zone이 비어 있다");
        }
    }
}

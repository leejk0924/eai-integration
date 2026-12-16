package com.eai.integration.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(TimeProperties properties) {
        return Clock.system(properties.timeZone());
    }
}

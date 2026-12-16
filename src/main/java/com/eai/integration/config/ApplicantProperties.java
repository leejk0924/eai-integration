package com.eai.integration.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai.applicant")
public record ApplicantProperties(String key, String name) {

    public ApplicantProperties {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("eai.applicant.name이 비어 있다");
        }
    }
}

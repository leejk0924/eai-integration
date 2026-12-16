package com.eai.integration.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai.applicant")
public record ApplicantProperties(String key, String name) {
}

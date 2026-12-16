package com.eai.integration.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai.ftp")
public record FtpProperties(String host, int port, String username, String password, String remoteDir) {
}

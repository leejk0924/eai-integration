package com.eai.integration.config;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai.storage")
public record StorageProperties(Path baseDir) {
}

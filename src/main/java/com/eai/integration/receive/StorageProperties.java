package com.eai.integration.receive;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai.storage")
public record StorageProperties(Path baseDir) {
}

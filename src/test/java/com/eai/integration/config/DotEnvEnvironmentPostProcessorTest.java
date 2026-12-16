package com.eai.integration.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.io.support.SpringFactoriesLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

class DotEnvEnvironmentPostProcessorTest {

    @TempDir
    Path dir;

    private static StandardEnvironment isolatedEnvironment() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        return environment;
    }

    private StandardEnvironment process(Path envFile) {
        StandardEnvironment environment = isolatedEnvironment();
        new DotEnvEnvironmentPostProcessor(envFile).postProcessEnvironment(environment, null);
        return environment;
    }

    @Test
    void 한글_값을_UTF8로_읽는다() throws Exception {
        Path file = dir.resolve(".env");
        Files.writeString(file, "# 주석\nAPPLICANT_NAME=이중권\nFTP_PORT=21\n", StandardCharsets.UTF_8);

        StandardEnvironment environment = process(file);

        assertThat(environment.getProperty("APPLICANT_NAME")).isEqualTo("이중권");
        assertThat(environment.getProperty("FTP_PORT")).isEqualTo("21");
    }

    @Test
    void 파일이_없으면_아무것도_추가하지_않는다() {
        StandardEnvironment environment = process(dir.resolve(".env"));

        assertThat(environment.getPropertySources().contains(DotEnvEnvironmentPostProcessor.PROPERTY_SOURCE_NAME)).isFalse();
    }

    @Test
    void spring_factories에_후처리기가_등록되어_있다() {
        assertThat(SpringFactoriesLoader.loadFactoryNames(EnvironmentPostProcessor.class, getClass().getClassLoader()))
                .contains(DotEnvEnvironmentPostProcessor.class.getName());
    }

    @Test
    void 환경변수가_env_파일보다_우선한다() throws Exception {
        Path file = dir.resolve(".env");
        Files.writeString(file, "DB_USERNAME=file\n", StandardCharsets.UTF_8);
        StandardEnvironment environment = isolatedEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("os", Map.of("DB_USERNAME", "os")));

        new DotEnvEnvironmentPostProcessor(file).postProcessEnvironment(environment, null);

        assertThat(environment.getProperty("DB_USERNAME")).isEqualTo("os");
    }
}

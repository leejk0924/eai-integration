package com.eai.integration.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class ConfigBindingTest {

    @Configuration
    @EnableConfigurationProperties({TimeProperties.class, ReceiptBatchProperties.class, ShipmentBatchProperties.class, SlackProperties.class})
    @Import(ClockConfig.class)
    static class TestConfig {
    }

    @Configuration
    @EnableScheduling
    static class SchedulingEnabled {
    }

    static void isolateFromMachine(ConfigurableApplicationContext context) {
        MutablePropertySources sources = context.getEnvironment().getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
    }

    final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(ConfigBindingTest::isolateFromMachine)
            .withPropertyValues("spring.config.import=")
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(TestConfig.class);

    @Test
    void Slack_URL을_지정하지_않으면_알림을_보내지_않고_지정하면_사용한다() {
        runner.run(context -> assertThat(context.getBean(SlackProperties.class).enabled()).isFalse());
        runner.withPropertyValues("SLACK_WEBHOOK_URL=http://localhost/hook")
                .run(context -> assertThat(context.getBean(SlackProperties.class).webhookUrl()).isEqualTo("http://localhost/hook"));
    }

    @Test
    void 시간대를_지정하지_않으면_Asia_Seoul을_쓴다() {
        runner.run(context -> assertThat(context.getBean(Clock.class).getZone()).isEqualTo(ZoneId.of("Asia/Seoul")));
    }

    @Test
    void TIME_ZONE_설정으로_시간대를_바꾼다() {
        runner.withPropertyValues("TIME_ZONE=UTC")
                .run(context -> assertThat(context.getBean(Clock.class).getZone()).isEqualTo(ZoneId.of("UTC")));
    }

    @Test
    void 잘못된_시간대면_기동에_실패한다() {
        runner.withPropertyValues("TIME_ZONE=Mars/Olympus")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 배치_기본값과_시간대별_설정을_바인딩한다() {
        runner.withPropertyValues(
                        "eai.batch.receipt.bands[0].from=09:00",
                        "eai.batch.receipt.bands[0].to=18:00",
                        "eai.batch.receipt.bands[0].interval=10s",
                        "eai.batch.receipt.bands[0].size=200")
                .run(context -> {
                    ReceiptBatchProperties properties = context.getBean(ReceiptBatchProperties.class);
                    assertThat(properties.at(LocalTime.of(20, 0)).interval()).isEqualTo(Duration.ofSeconds(30));
                    assertThat(properties.at(LocalTime.of(20, 0)).size()).isEqualTo(50);
                    assertThat(properties.at(LocalTime.of(10, 0)).interval()).isEqualTo(Duration.ofSeconds(10));
                    assertThat(properties.at(LocalTime.of(10, 0)).size()).isEqualTo(200);
                });
    }

    @Test
    void 스케줄러_스레드는_기본_2개이고_설정으로_바꾼다() {
        ApplicationContextRunner scheduling = runner.withUserConfiguration(SchedulingEnabled.class)
                .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class));
        scheduling.run(context -> assertThat(context.getBean(ThreadPoolTaskScheduler.class).getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(2));
        scheduling.withPropertyValues("SCHEDULER_THREADS=4")
                .run(context -> assertThat(context.getBean(ThreadPoolTaskScheduler.class).getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(4));
    }

    @Test
    void 배송_배치_기본값과_시간대별_설정을_바인딩한다() {
        runner.withPropertyValues(
                        "eai.batch.shipment.bands[0].from=09:00",
                        "eai.batch.shipment.bands[0].to=18:00",
                        "eai.batch.shipment.bands[0].interval=10s",
                        "eai.batch.shipment.bands[0].size=200")
                .run(context -> {
                    ShipmentBatchProperties properties = context.getBean(ShipmentBatchProperties.class);
                    assertThat(properties.at(LocalTime.of(20, 0)).interval()).isEqualTo(Duration.ofSeconds(30));
                    assertThat(properties.at(LocalTime.of(20, 0)).size()).isEqualTo(50);
                    assertThat(properties.at(LocalTime.of(10, 0)).interval()).isEqualTo(Duration.ofSeconds(10));
                    assertThat(properties.at(LocalTime.of(10, 0)).size()).isEqualTo(200);
                });
    }
}

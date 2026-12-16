package com.eai.integration.adapter.in.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import com.eai.integration.config.ReceiptBatchProperties;
import com.eai.integration.config.ReceiptBatchProperties.Band;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.SimpleTriggerContext;

class ReceiptBatchSchedulerTest {

    static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    final List<Integer> limits = new ArrayList<>();
    final UploadReceiptsUseCase useCase = new UploadReceiptsUseCase() {
        @Override
        public void uploadReceipts(int limit) {
            limits.add(limit);
        }

        @Override
        public void recoverUploading() {
        }
    };
    final ReceiptBatchProperties properties = new ReceiptBatchProperties(
            Duration.ofSeconds(30),
            50,
            List.of(new Band(LocalTime.of(9, 0), LocalTime.of(18, 0), Duration.ofSeconds(10), 200)));

    Clock clockAt(int hour) {
        return Clock.fixed(LocalDate.of(2026, 12, 16).atTime(hour, 0).atZone(ZONE).toInstant(), ZONE);
    }

    @Test
    void 트리거_작업을_하나_등록한다() {
        ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();

        new ReceiptBatchScheduler(useCase, properties, clockAt(10)).configureTasks(registrar);

        assertThat(registrar.getTriggerTaskList()).hasSize(1);
    }

    @Test
    void 첫_실행은_현재_시각에_시간대_간격을_더한다() {
        Clock clock = clockAt(10);
        ReceiptBatchScheduler scheduler = new ReceiptBatchScheduler(useCase, properties, clock);

        Instant next = scheduler.nextExecution(new SimpleTriggerContext(clock));

        assertThat(next).isEqualTo(clock.instant().plusSeconds(10));
    }

    @Test
    void 다음_실행은_직전_종료_시각에_간격을_더한다() {
        Clock clock = clockAt(10);
        ReceiptBatchScheduler scheduler = new ReceiptBatchScheduler(useCase, properties, clock);
        Instant completed = clock.instant().minusSeconds(3);
        SimpleTriggerContext context = new SimpleTriggerContext(clock);
        context.update(completed.minusSeconds(5), completed.minusSeconds(4), completed);

        Instant next = scheduler.nextExecution(context);

        assertThat(next).isEqualTo(completed.plusSeconds(10));
    }

    @Test
    void 시간대_밖에서는_기본_간격과_건수를_쓴다() {
        Clock clock = clockAt(20);
        ReceiptBatchScheduler scheduler = new ReceiptBatchScheduler(useCase, properties, clock);

        Instant next = scheduler.nextExecution(new SimpleTriggerContext(clock));
        scheduler.run();

        assertThat(next).isEqualTo(clock.instant().plusSeconds(30));
        assertThat(limits).containsExactly(50);
    }

    @Test
    void 실행할_때_현재_시간대의_건수를_쓴다() {
        new ReceiptBatchScheduler(useCase, properties, clockAt(10)).run();

        assertThat(limits).containsExactly(200);
    }
}

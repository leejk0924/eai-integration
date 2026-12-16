package com.eai.integration.adapter.out.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.application.port.out.OrderQueueFullException;
import com.eai.integration.domain.OrderFileReceivedEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;

class SpringOrderFileEventPublisherTest {

    @Test
    void 도메인_이벤트를_발행한다() {
        List<Object> published = new ArrayList<>();
        SpringOrderFileEventPublisher publisher = new SpringOrderFileEventPublisher(published::add, () -> false);

        publisher.publish("f1");

        assertThat(published).containsExactly(new OrderFileReceivedEvent("f1"));
    }

    @Test
    void 대기열이_가득_차_거절되면_원인을_유지한_채_OrderQueueFullException으로_변환한다() {
        TaskRejectedException rejected = new TaskRejectedException("full");
        SpringOrderFileEventPublisher publisher = new SpringOrderFileEventPublisher(event -> {
            throw rejected;
        }, () -> false);

        assertThatThrownBy(() -> publisher.publish("f1"))
                .isInstanceOf(OrderQueueFullException.class)
                .hasCause(rejected)
                .satisfies(e -> assertThat(((OrderQueueFullException) e).shutdown()).isFalse());
    }

    @Test
    void executor가_종료된_상태에서_거절되면_종료_여부를_담아_변환한다() {
        SpringOrderFileEventPublisher publisher = new SpringOrderFileEventPublisher(event -> {
            throw new TaskRejectedException("shutdown");
        }, () -> true);

        assertThatThrownBy(() -> publisher.publish("f1"))
                .isInstanceOf(OrderQueueFullException.class)
                .satisfies(e -> assertThat(((OrderQueueFullException) e).shutdown()).isTrue());
    }

    @Test
    void 거절이_아닌_발행_실패는_변환하지_않고_그대로_전파한다() {
        IllegalStateException failure = new IllegalStateException("boom");
        SpringOrderFileEventPublisher publisher = new SpringOrderFileEventPublisher(event -> {
            throw failure;
        }, () -> false);

        assertThatThrownBy(() -> publisher.publish("f1")).isSameAs(failure);
    }
}

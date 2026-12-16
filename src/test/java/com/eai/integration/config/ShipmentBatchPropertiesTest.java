package com.eai.integration.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.config.ShipmentBatchProperties.Band;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShipmentBatchPropertiesTest {

    final ShipmentBatchProperties properties = new ShipmentBatchProperties(
            Duration.ofSeconds(30),
            50,
            List.of(
                    new Band(LocalTime.of(9, 0), LocalTime.of(18, 0), Duration.ofSeconds(10), 200),
                    new Band(LocalTime.of(22, 0), LocalTime.of(6, 0), Duration.ofMinutes(5), 10)));

    @Test
    void 시간대에_맞는_간격과_건수를_고른다() {
        assertThat(properties.at(LocalTime.of(9, 0)).size()).isEqualTo(200);
        assertThat(properties.at(LocalTime.of(17, 59)).interval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void 자정을_넘는_시간대도_처리한다() {
        assertThat(properties.at(LocalTime.of(23, 0)).size()).isEqualTo(10);
        assertThat(properties.at(LocalTime.of(3, 0)).size()).isEqualTo(10);
    }

    @Test
    void 어느_시간대에도_없으면_기본값을_쓴다() {
        assertThat(properties.at(LocalTime.of(18, 0)).size()).isEqualTo(50);
        assertThat(properties.at(LocalTime.of(18, 0)).interval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void 시간대의_경계가_없거나_같으면_거부한다() {
        assertThatThrownBy(() -> new Band(null, LocalTime.of(6, 0), Duration.ofSeconds(1), 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Band(LocalTime.of(6, 0), null, Duration.ofSeconds(1), 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Band(LocalTime.of(9, 0), LocalTime.of(9, 0), Duration.ofSeconds(1), 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 간격이나_건수가_잘못되면_거부한다() {
        assertThatThrownBy(() -> new ShipmentBatchProperties(Duration.ZERO, 1, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ShipmentBatchProperties(Duration.ofSeconds(1), 0, null)).isInstanceOf(IllegalArgumentException.class);
    }
}

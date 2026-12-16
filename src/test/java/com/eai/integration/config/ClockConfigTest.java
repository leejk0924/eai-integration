package com.eai.integration.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class ClockConfigTest {

    @Test
    void 설정한_시간대의_Clock을_만든다() {
        Clock clock = new ClockConfig().clock(new TimeProperties(ZoneId.of("Asia/Seoul")));

        assertThat(clock.getZone()).isEqualTo(ZoneId.of("Asia/Seoul"));
    }

    @Test
    void 시간대가_없으면_거부한다() {
        assertThatThrownBy(() -> new TimeProperties(null)).isInstanceOf(IllegalArgumentException.class);
    }
}

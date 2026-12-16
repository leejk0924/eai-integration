package com.eai.integration.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OrderIdTest {

    @Test
    void 첫_ID는_A001이다() {
        assertThat(OrderId.next(null)).isEqualTo("A001");
    }

    @Test
    void 숫자를_1_올린다() {
        assertThat(OrderId.next("A009")).isEqualTo("A010");
    }

    @Test
    void 숫자가_999면_다음_글자로_넘어간다() {
        assertThat(OrderId.next("A999")).isEqualTo("B001");
    }

    @Test
    void Z999_다음은_발급할_수_없다() {
        assertThatThrownBy(() -> OrderId.next("Z999")).isInstanceOf(IllegalStateException.class);
    }
}

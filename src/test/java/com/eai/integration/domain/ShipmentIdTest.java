package com.eai.integration.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ShipmentIdTest {

    @Test
    void 첫_ID는_A001이고_999_다음은_다음_글자다() {
        assertThat(ShipmentId.next(null)).isEqualTo("A001");
        assertThat(ShipmentId.next("A999")).isEqualTo("B001");
    }
}

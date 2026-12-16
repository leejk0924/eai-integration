package com.eai.integration.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ShipmentIdTest {

    @Test
    void 첫_ID는_A001이고_999_다음은_다음_글자다() {
        assertThat(ShipmentId.next(null)).isEqualTo("A001");
        assertThat(ShipmentId.next("A999")).isEqualTo("B001");
    }

    @Test
    void Z999_다음은_SHIPMENT_ID_소진으로_알린다() {
        assertThatThrownBy(() -> ShipmentId.next("Z999"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SHIPMENT_ID")
                .hasMessageNotContaining("ORDER_ID");
    }
}

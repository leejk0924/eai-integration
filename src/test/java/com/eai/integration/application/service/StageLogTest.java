package com.eai.integration.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StageLogTest {

    @Test
    void 주문_로그는_traceId와_orderId를_각각_담는다() {
        assertThat(StageLog.success("T1", "A001", "step", "X", "Y"))
                .isEqualTo("{\"traceId\":\"T1\",\"orderId\":\"A001\",\"step\":\"step\",\"from\":\"X\",\"to\":\"Y\",\"result\":\"success\"}");
        assertThat(StageLog.failure("T1", "A001", "step", "X", "Y", new IllegalStateException("e")))
                .contains("\"orderId\":\"A001\"", "\"result\":\"failed\"", "\"error\"");
    }

    @Test
    void orderId가_없는_기존_로그_형식은_그대로다() {
        assertThat(StageLog.success("A001", "step", "X", "Y"))
                .isEqualTo("{\"traceId\":\"A001\",\"step\":\"step\",\"from\":\"X\",\"to\":\"Y\",\"result\":\"success\"}");
    }
}

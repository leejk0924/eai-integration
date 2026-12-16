package com.eai.integration.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;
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
    void 기본_로케일과_무관하게_ASCII_숫자로_발급한다() {
        Locale original = Locale.getDefault(Locale.Category.FORMAT);
        Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("ar-EG"));
        try {
            assertThat(OrderId.next("A001")).isEqualTo("A002");
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, original);
        }
    }

    @Test
    void Z999_다음은_발급할_수_없다() {
        assertThatThrownBy(() -> OrderId.next("Z999")).isInstanceOf(IllegalStateException.class);
    }
}

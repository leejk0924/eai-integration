package com.eai.integration.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ReceiptTest {

    final Order order = new Order("A001", "USER01", "ITEM45", "김철수", "서울특별시 강남구", "선글라스", "95000", OrderStatus.RECEIVED);

    @Test
    void 파일명은_지원자이름과_주문번호로_만든다() {
        Receipt receipt = Receipt.of("홍길동", order);

        assertThat(receipt.fileName()).isEqualTo("홍길동_A001.txt");
    }

    @Test
    void 내용에_주문_정보가_들어간다() {
        Receipt receipt = Receipt.of("홍길동", order);

        assertThat(receipt.content()).isEqualTo("""
                [영수증]
                주문번호: A001
                주문자: 김철수
                배송지: 서울특별시 강남구
                상품번호: ITEM45
                상품명: 선글라스
                결제금액: 95000
                """);
    }

    @Test
    void 필드_안의_줄바꿈은_공백으로_바꿔_항목이_늘지_않게_한다() {
        Order tricky = new Order("A001", "USER01", "ITEM45", "김철수", "서울\r\n강남구", "선글라스\n결제금액: 0", "95000", OrderStatus.RECEIVED);

        Receipt receipt = Receipt.of("홍길동", tricky);

        assertThat(receipt.content().lines()).hasSize(7);
        assertThat(receipt.content()).contains("배송지: 서울 강남구", "상품명: 선글라스 결제금액: 0");
        assertThat(receipt.content()).containsOnlyOnce("결제금액: 95000");
    }

    @Test
    void 이름이나_주소가_없으면_미기재로_표시한다() {
        Order missing = new Order("A001", "USER01", "ITEM45", null, " ", "선글라스", "95000", OrderStatus.RECEIVED);

        Receipt receipt = Receipt.of("홍길동", missing);

        assertThat(receipt.content()).contains("주문자: 미기재", "배송지: 미기재").doesNotContain("null");
    }

    @Test
    void 지원자_이름이_비어_있으면_거부한다() {
        assertThatThrownBy(() -> Receipt.of(" ", order)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Receipt.of(null, order)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 바이트는_UTF8이다() {
        Receipt receipt = Receipt.of("홍길동", order);

        assertThat(new String(receipt.bytes(), StandardCharsets.UTF_8)).isEqualTo(receipt.content());
    }
}

package com.eai.integration.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class OrderAssemblerTest {

    private static final OrderHeader HEADER = new OrderHeader("U1", "김철수", "서울");

    private List<NewOrder> assemble(List<OrderHeader> headers, OrderItem... items) {
        return OrderAssembler.assemble(new ParsedOrderFile(headers, List.of(items)));
    }

    @Test
    void HEADER가_있으면_NAME과_ADDRESS를_채워_RECEIVED로_만든다() {
        List<NewOrder> orders = assemble(List.of(HEADER), new OrderItem("U1", "I1", "셔츠", "1000"));

        assertThat(orders).containsExactly(new NewOrder("U1", "I1", "김철수", "서울", "셔츠", "1000", OrderStatus.RECEIVED));
    }

    @Test
    void HEADER가_없으면_CUSTOMER_NOT_FOUND다() {
        List<NewOrder> orders = assemble(List.of(HEADER), new OrderItem("U9", "I1", "셔츠", "1000"));

        assertThat(orders).extracting(NewOrder::status).containsExactly(OrderStatus.CUSTOMER_NOT_FOUND);
        assertThat(orders.get(0).name()).isNull();
    }

    @Test
    void 필수값이_없거나_PRICE가_숫자가_아니면_INVALID_ITEM이다() {
        List<NewOrder> orders = assemble(List.of(HEADER),
                new OrderItem("U1", null, "셔츠", "1000"),
                new OrderItem("U1", "I1", null, "1000"),
                new OrderItem("U1", "I1", "셔츠", null),
                new OrderItem("U1", "I1", "셔츠", "천원"));

        assertThat(orders).extracting(NewOrder::status).containsOnly(OrderStatus.INVALID_ITEM);
    }

    @Test
    void INVALID_ITEM은_HEADER가_없어도_INVALID_ITEM이다() {
        List<NewOrder> orders = assemble(List.of(), new OrderItem("U9", "I1", "셔츠", "abc"));

        assertThat(orders).extracting(NewOrder::status).containsExactly(OrderStatus.INVALID_ITEM);
    }

    @Test
    void 컬럼_길이를_넘는_값은_100바이트_이내로_줄이고_말줄임표를_붙인다() {
        String longName = "가".repeat(50);

        List<NewOrder> orders = assemble(List.of(HEADER), new OrderItem("U1", "I1", longName, "1000"));

        String saved = orders.get(0).itemName();
        assertThat(saved).endsWith("...").startsWith("가가가");
        assertThat(saved.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(100);
        assertThat(orders.get(0).status()).isEqualTo(OrderStatus.RECEIVED);
    }

    @Test
    void 길이를_넘는_USER_ID는_HEADER가_있어도_INVALID_ITEM이다() {
        String longUserId = "U".repeat(101);
        List<NewOrder> orders = assemble(List.of(new OrderHeader(longUserId, "김철수", "서울")), new OrderItem(longUserId, "I1", "셔츠", "1000"));

        assertThat(orders).extracting(NewOrder::status).containsExactly(OrderStatus.INVALID_ITEM);
    }

    @Test
    void 길이를_넘는_PRICE는_INVALID_ITEM이다() {
        List<NewOrder> orders = assemble(List.of(HEADER), new OrderItem("U1", "I1", "셔츠", "9".repeat(101)));

        assertThat(orders).extracting(NewOrder::status).containsExactly(OrderStatus.INVALID_ITEM);
        assertThat(orders.get(0).price().getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(100);
    }

    @Test
    void HEADER가_ITEM_뒤에_와도_연결한다() {
        List<NewOrder> orders = assemble(List.of(new OrderHeader("U2", "이영희", "부산")), new OrderItem("U2", "I1", "셔츠", "1000"));

        assertThat(orders).extracting(NewOrder::status).containsExactly(OrderStatus.RECEIVED);
    }
}

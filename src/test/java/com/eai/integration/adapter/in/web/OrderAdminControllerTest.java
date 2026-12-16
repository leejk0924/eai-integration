package com.eai.integration.adapter.in.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eai.integration.application.port.in.QueryOrdersUseCase;
import com.eai.integration.application.port.in.RetryOrderUseCase;
import com.eai.integration.application.port.in.RetryOrderUseCase.RetryResult;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class OrderAdminControllerTest {

    final Order order = new Order("A001", "U1", "I1", "김철수", "서울", "셔츠", "1000", OrderStatus.RECEIPT_FAILED);
    final List<Integer> requestedLimits = new ArrayList<>();
    final List<String> requestedAfters = new ArrayList<>();
    RetryResult retryResult;
    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        QueryOrdersUseCase queries = new QueryOrdersUseCase() {
            @Override
            public Optional<Order> find(String orderId) {
                return orderId.equals("A001") ? Optional.of(order) : Optional.empty();
            }

            @Override
            public OrderPage findByStatus(OrderStatus status, String afterOrderId, int limit) {
                requestedLimits.add(limit);
                requestedAfters.add(afterOrderId);
                return new OrderPage(status == OrderStatus.RECEIPT_FAILED ? List.of(order) : List.of(), status == OrderStatus.INVALID_ITEM);
            }
        };
        RetryOrderUseCase retries = orderId -> retryResult;
        mockMvc = MockMvcBuilders.standaloneSetup(new OrderAdminController(queries, retries)).build();
    }

    @Test
    void 주문을_조회하면_상태를_포함한_주문을_돌려준다() throws Exception {
        mockMvc.perform(get("/api/orders/A001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("A001"))
                .andExpect(jsonPath("$.status").value("RECEIPT_FAILED"))
                .andExpect(jsonPath("$.itemName").value("셔츠"));
    }

    @Test
    void 없는_주문은_404다() throws Exception {
        mockMvc.perform(get("/api/orders/Z999")).andExpect(status().isNotFound());
    }

    @Test
    void 상태별_목록을_돌려준다() throws Exception {
        mockMvc.perform(get("/api/orders").param("status", "RECEIPT_FAILED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].orderId").value("A001"));
        mockMvc.perform(get("/api/orders").param("status", "SHIPPED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void after를_넘기고_남은_주문이_있으면_X_Has_More가_true다() throws Exception {
        mockMvc.perform(get("/api/orders").param("status", "RECEIPT_FAILED").param("after", "A005"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Has-More", "false"));
        mockMvc.perform(get("/api/orders").param("status", "INVALID_ITEM"))
                .andExpect(header().string("X-Has-More", "true"));

        org.assertj.core.api.Assertions.assertThat(requestedAfters).containsExactly("A005", "");
    }

    @Test
    void 알_수_없는_상태나_누락된_상태는_400이다() throws Exception {
        mockMvc.perform(get("/api/orders").param("status", "UNKNOWN")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/orders")).andExpect(status().isBadRequest());
    }

    @Test
    void limit은_기본_100이고_1에서_1000_사이로_보정한다() throws Exception {
        mockMvc.perform(get("/api/orders").param("status", "SHIPPED"));
        mockMvc.perform(get("/api/orders").param("status", "SHIPPED").param("limit", "100000"));
        mockMvc.perform(get("/api/orders").param("status", "SHIPPED").param("limit", "0"));

        org.assertj.core.api.Assertions.assertThat(requestedLimits).containsExactly(100, 1000, 1);
    }

    @Test
    void 재처리가_성공하면_이전_상태와_새_상태를_돌려준다() throws Exception {
        retryResult = new RetryResult.Retried(OrderStatus.RECEIPT_FAILED, OrderStatus.RECEIVED);

        mockMvc.perform(post("/api/orders/A001/retry"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("RECEIPT_FAILED"))
                .andExpect(jsonPath("$.to").value("RECEIVED"));
    }

    @Test
    void 재처리_결과에_따라_404와_409를_돌려준다() throws Exception {
        retryResult = new RetryResult.NotFound();
        mockMvc.perform(post("/api/orders/Z999/retry")).andExpect(status().isNotFound());

        retryResult = new RetryResult.NotRetryable(OrderStatus.SHIPPED);
        mockMvc.perform(post("/api/orders/A001/retry")).andExpect(status().isConflict());

        retryResult = new RetryResult.Conflict();
        mockMvc.perform(post("/api/orders/A001/retry")).andExpect(status().isConflict());
    }
}

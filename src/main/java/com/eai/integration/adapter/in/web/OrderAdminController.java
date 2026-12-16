package com.eai.integration.adapter.in.web;

import com.eai.integration.application.port.in.QueryOrdersUseCase;
import com.eai.integration.application.port.in.QueryOrdersUseCase.OrderPage;
import com.eai.integration.application.port.in.RetryOrderUseCase;
import com.eai.integration.application.port.in.RetryOrderUseCase.RetryResult;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/orders", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class OrderAdminController {

    private static final int MAX_LIMIT = 1000;
    private static final String HAS_MORE_HEADER = "X-Has-More";

    private final QueryOrdersUseCase queries;
    private final RetryOrderUseCase retries;

    @GetMapping("/{orderId}")
    public ResponseEntity<?> find(@PathVariable String orderId) {
        return queries.find(orderId)
                .<ResponseEntity<?>>map(order -> ResponseEntity.ok(OrderResponse.from(order)))
                .orElseGet(OrderAdminController::notFound);
    }

    @GetMapping
    public ResponseEntity<List<OrderResponse>> findByStatus(
            @RequestParam OrderStatus status,
            @RequestParam(defaultValue = "") String after,
            @RequestParam(defaultValue = "100") int limit) {
        OrderPage page = queries.findByStatus(status, after, Math.clamp(limit, 1, MAX_LIMIT));
        return ResponseEntity.ok()
                .header(HAS_MORE_HEADER, String.valueOf(page.hasMore()))
                .body(page.orders().stream().map(OrderResponse::from).toList());
    }

    @PostMapping("/{orderId}/retry")
    public ResponseEntity<Map<String, String>> retry(@PathVariable String orderId) {
        return switch (retries.retry(orderId)) {
            case RetryResult.Retried retried -> ResponseEntity.ok(Map.of("orderId", orderId, "from", retried.from().name(), "to", retried.to().name()));
            case RetryResult.NotFound notFound -> notFound();
            case RetryResult.NotRetryable notRetryable -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "재처리할 수 없는 상태입니다: " + notRetryable.status()));
            case RetryResult.Conflict conflict -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "상태가 이미 바뀌었습니다. 다시 조회해주세요"));
        };
    }

    private static <T> ResponseEntity<T> notFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
    }

    public record OrderResponse(String orderId, String userId, String itemId, String name, String address, String itemName, String price, String status) {

        static OrderResponse from(Order order) {
            return new OrderResponse(order.orderId(), order.userId(), order.itemId(), order.name(), order.address(), order.itemName(), order.price(), order.status().name());
        }
    }
}

package com.eai.integration.application.port.in;

import com.eai.integration.domain.OrderStatus;

public interface RetryOrderUseCase {

    RetryResult retry(String orderId);

    sealed interface RetryResult {

        record Retried(OrderStatus from, OrderStatus to) implements RetryResult {
        }

        record NotFound() implements RetryResult {
        }

        record NotRetryable(OrderStatus status) implements RetryResult {
        }

        record Conflict() implements RetryResult {
        }
    }
}

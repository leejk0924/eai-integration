package com.eai.integration.domain;

import java.util.List;

public record ParsedOrderFile(List<OrderHeader> headers, List<OrderItem> items) {
}

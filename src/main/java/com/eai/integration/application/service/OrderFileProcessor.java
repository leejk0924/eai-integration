package com.eai.integration.application.service;

import com.eai.integration.application.port.out.AdminNotifier;
import com.eai.integration.application.port.out.AdminNotifier.Notice;
import com.eai.integration.application.port.out.OrderFileParser;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.OrderAssembler;
import com.eai.integration.domain.OrderHeader;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.ParsedOrderFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OrderFileProcessor {

    private static final Logger log = LoggerFactory.getLogger(OrderFileProcessor.class);
    private static final String SAVE_STEP = "save-order";
    private static final String RESOLVE_STEP = "resolve-customer";
    private static final String NEW = "NEW";

    private final OrderFileParser parser;
    private final OrderRepository repository;
    private final AdminNotifier notifier;

    public void process(String fileId, Path file) {
        ParsedOrderFile parsed = parser.parse(file);
        List<NewOrder> orders = OrderAssembler.assemble(parsed);
        List<String> orderIds = repository.saveAll(orders);
        List<String> held = new ArrayList<>();
        for (int i = 0; i < orderIds.size(); i++) {
            OrderStatus status = orders.get(i).status();
            log.info(StageLog.success(fileId, orderIds.get(i), SAVE_STEP, NEW, status.name()));
            if (status == OrderStatus.CUSTOMER_NOT_FOUND || status == OrderStatus.INVALID_ITEM) {
                held.add("orderId=" + orderIds.get(i) + " status=" + status);
            }
        }
        if (!held.isEmpty()) {
            notifier.notify(new Notice("보류·제외 주문 " + held.size() + "건 (fileId=" + fileId + ")", held));
        }
        resolveHeldOrders(fileId, parsed);
    }

    private void resolveHeldOrders(String fileId, ParsedOrderFile parsed) {
        Set<String> seen = new HashSet<>();
        for (OrderHeader header : parsed.headers()) {
            if (header.userId() == null || !seen.add(header.userId())) {
                continue;
            }
            for (String orderId : repository.resolveCustomer(header)) {
                log.info(StageLog.success(fileId, orderId, RESOLVE_STEP, OrderStatus.CUSTOMER_NOT_FOUND.name(), OrderStatus.RECEIVED.name()));
            }
        }
    }
}

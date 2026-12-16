package com.eai.integration.application.service;

import com.eai.integration.application.port.out.OrderFileParser;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.OrderAssembler;
import java.nio.file.Path;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OrderFileProcessor {

    private static final Logger log = LoggerFactory.getLogger(OrderFileProcessor.class);
    private static final String SAVE_STEP = "save-order";
    private static final String NEW = "NEW";

    private final OrderFileParser parser;
    private final OrderRepository repository;

    public void process(Path file) {
        List<NewOrder> orders = OrderAssembler.assemble(parser.parse(file));
        List<String> orderIds = repository.saveAll(orders);
        String traceId = file.getFileName().toString();
        for (int i = 0; i < orderIds.size(); i++) {
            log.info(StageLog.success(traceId, orderIds.get(i), SAVE_STEP, NEW, orders.get(i).status().name()));
        }
    }
}

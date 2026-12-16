package com.eai.integration.application.service;

import com.eai.integration.application.port.out.OrderFileParser;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.domain.OrderAssembler;
import java.nio.file.Path;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OrderFileProcessor {

    private final OrderFileParser parser;
    private final OrderRepository repository;

    public void process(Path file) {
        repository.saveAll(OrderAssembler.assemble(parser.parse(file)));
    }
}

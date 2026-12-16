package com.eai.integration.config;

import com.eai.integration.application.port.in.RegisterShipmentsUseCase;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ShipmentRepository;
import com.eai.integration.application.service.RegisterShipmentsService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ShipmentConfig {

    @Bean
    public RegisterShipmentsUseCase registerShipmentsUseCase(OrderRepository orders, ShipmentRepository shipments) {
        return new RegisterShipmentsService(orders, shipments);
    }
}

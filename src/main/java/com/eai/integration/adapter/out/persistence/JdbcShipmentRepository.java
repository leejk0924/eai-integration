package com.eai.integration.adapter.out.persistence;

import com.eai.integration.application.port.out.ShipmentRepository;
import com.eai.integration.config.ApplicantProperties;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.domain.ShipmentId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcShipmentRepository implements ShipmentRepository {

    private final JdbcClient jdbc;
    private final String applicantKey;

    public JdbcShipmentRepository(JdbcClient jdbc, ApplicantProperties applicant) {
        this.jdbc = jdbc;
        this.applicantKey = applicant.key();
    }

    @Override
    @Transactional
    public boolean register(Order order) {
        int updated = jdbc.sql("UPDATE ORDER_TB SET STATUS = :to WHERE ORDER_ID = :orderId AND APPLICANT_KEY = :key AND STATUS = :from")
                .param("to", OrderStatus.SHIPPED.name())
                .param("orderId", order.orderId())
                .param("key", applicantKey)
                .param("from", OrderStatus.RECEIPT_UPLOADED.name())
                .update();
        if (updated != 1) {
            return false;
        }
        String last = jdbc.sql("SELECT MAX(SHIPMENT_ID) FROM SHIPMENT_TB WHERE APPLICANT_KEY = :key")
                .param("key", applicantKey)
                .query(String.class)
                .optional()
                .orElse(null);
        jdbc.sql("INSERT INTO SHIPMENT_TB (SHIPMENT_ID, APPLICANT_KEY, ORDER_ID, ITEM_ID, ADDRESS) VALUES (:shipmentId, :key, :orderId, :itemId, :address)")
                .param("shipmentId", ShipmentId.next(last))
                .param("key", applicantKey)
                .param("orderId", order.orderId())
                .param("itemId", order.itemId())
                .param("address", order.address())
                .update();
        return true;
    }
}

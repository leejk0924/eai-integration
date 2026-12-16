package com.eai.integration.adapter.out.persistence;

import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.config.ApplicantProperties;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.OrderId;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcOrderRepository implements OrderRepository {

    private final JdbcClient jdbc;
    private final String applicantKey;

    public JdbcOrderRepository(JdbcClient jdbc, ApplicantProperties applicant) {
        this.jdbc = jdbc;
        this.applicantKey = applicant.key();
    }

    @Override
    @Transactional
    public void saveAll(List<NewOrder> orders) {
        String orderId = jdbc.sql("SELECT MAX(ORDER_ID) FROM ORDER_TB WHERE APPLICANT_KEY = :key")
                .param("key", applicantKey)
                .query(String.class)
                .optional()
                .orElse(null);
        for (NewOrder order : orders) {
            orderId = OrderId.next(orderId);
            insert(orderId, order);
        }
    }

    private void insert(String orderId, NewOrder order) {
        jdbc.sql("""
                        INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, USER_ID, ITEM_ID, NAME, ADDRESS, ITEM_NAME, PRICE, STATUS)
                        VALUES (:orderId, :key, :userId, :itemId, :name, :address, :itemName, :price, :status)""")
                .param("orderId", orderId)
                .param("key", applicantKey)
                .param("userId", order.userId())
                .param("itemId", order.itemId())
                .param("name", order.name())
                .param("address", order.address())
                .param("itemName", order.itemName())
                .param("price", order.price())
                .param("status", order.status().name())
                .update();
    }
}

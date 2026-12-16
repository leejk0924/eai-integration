package com.eai.integration.adapter.out.persistence;

import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.config.ApplicantProperties;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.ColumnValue;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderHeader;
import com.eai.integration.domain.OrderId;
import com.eai.integration.domain.OrderStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
    public List<String> saveAll(List<NewOrder> orders) {
        String orderId = jdbc.sql("SELECT MAX(ORDER_ID) FROM ORDER_TB WHERE APPLICANT_KEY = :key")
                .param("key", applicantKey)
                .query(String.class)
                .optional()
                .orElse(null);
        List<String> orderIds = new ArrayList<>();
        for (NewOrder order : orders) {
            orderId = OrderId.next(orderId);
            insert(orderId, order);
            orderIds.add(orderId);
        }
        return orderIds;
    }

    @Override
    public Optional<Order> find(String orderId) {
        return jdbc.sql("""
                        SELECT ORDER_ID, USER_ID, ITEM_ID, NAME, ADDRESS, ITEM_NAME, PRICE, STATUS
                        FROM ORDER_TB
                        WHERE APPLICANT_KEY = :key AND ORDER_ID = :orderId""")
                .param("key", applicantKey)
                .param("orderId", orderId)
                .query(JdbcOrderRepository::toOrder)
                .optional();
    }

    @Override
    public List<Order> findByStatus(OrderStatus status, int limit) {
        return jdbc.sql("""
                        SELECT ORDER_ID, USER_ID, ITEM_ID, NAME, ADDRESS, ITEM_NAME, PRICE, STATUS
                        FROM ORDER_TB
                        WHERE APPLICANT_KEY = :key AND STATUS = :status
                        ORDER BY ORDER_ID
                        FETCH FIRST :limit ROWS ONLY""")
                .param("key", applicantKey)
                .param("status", status.name())
                .param("limit", limit)
                .query(JdbcOrderRepository::toOrder)
                .list();
    }

    @Override
    public List<Order> findByStatusAfter(OrderStatus status, String afterOrderId, int limit) {
        return jdbc.sql("""
                        SELECT ORDER_ID, USER_ID, ITEM_ID, NAME, ADDRESS, ITEM_NAME, PRICE, STATUS
                        FROM ORDER_TB
                        WHERE APPLICANT_KEY = :key AND STATUS = :status AND (:after IS NULL OR ORDER_ID > :after)
                        ORDER BY ORDER_ID
                        FETCH FIRST :limit ROWS ONLY""")
                .param("key", applicantKey)
                .param("status", status.name())
                .param("after", afterOrderId)
                .param("limit", limit)
                .query(JdbcOrderRepository::toOrder)
                .list();
    }

    @Override
    public boolean updateStatus(String orderId, OrderStatus from, OrderStatus to) {
        return jdbc.sql("UPDATE ORDER_TB SET STATUS = :to WHERE ORDER_ID = :orderId AND APPLICANT_KEY = :key AND STATUS = :from")
                .param("to", to.name())
                .param("orderId", orderId)
                .param("key", applicantKey)
                .param("from", from.name())
                .update() == 1;
    }

    @Override
    @Transactional
    public List<String> resolveCustomer(OrderHeader header) {
        List<String> orderIds = jdbc.sql("""
                        SELECT ORDER_ID FROM ORDER_TB
                        WHERE APPLICANT_KEY = :key AND USER_ID = :userId AND STATUS = :status
                        ORDER BY ORDER_ID""")
                .param("key", applicantKey)
                .param("userId", header.userId())
                .param("status", OrderStatus.CUSTOMER_NOT_FOUND.name())
                .query(String.class)
                .list();
        List<String> resolved = new ArrayList<>();
        for (String orderId : orderIds) {
            int updated = jdbc.sql("""
                            UPDATE ORDER_TB SET NAME = :name, ADDRESS = :address, STATUS = :to
                            WHERE ORDER_ID = :orderId AND APPLICANT_KEY = :key AND STATUS = :from""")
                    .param("name", ColumnValue.fit(header.name()))
                    .param("address", ColumnValue.fit(header.address()))
                    .param("to", OrderStatus.RECEIVED.name())
                    .param("orderId", orderId)
                    .param("key", applicantKey)
                    .param("from", OrderStatus.CUSTOMER_NOT_FOUND.name())
                    .update();
            if (updated == 1) {
                resolved.add(orderId);
            }
        }
        return resolved;
    }

    private static Order toOrder(ResultSet rs, int rowNum) throws SQLException {
        return new Order(
                rs.getString("ORDER_ID"),
                rs.getString("USER_ID"),
                rs.getString("ITEM_ID"),
                rs.getString("NAME"),
                rs.getString("ADDRESS"),
                rs.getString("ITEM_NAME"),
                rs.getString("PRICE"),
                OrderStatus.valueOf(rs.getString("STATUS")));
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

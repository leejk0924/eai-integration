package com.eai.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.adapter.out.persistence.JdbcOrderRepository;
import com.eai.integration.adapter.out.persistence.JdbcShipmentRepository;
import com.eai.integration.application.port.in.RegisterShipmentsUseCase;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.port.out.ShipmentRepository;
import com.eai.integration.application.service.RegisterShipmentsService;
import com.eai.integration.config.ApplicantProperties;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

@Testcontainers
class ShipmentBatchFlowTest {

    @Container
    static final OracleContainer ORACLE = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Configuration
    @EnableTransactionManagement
    static class TransactionConfig {
    }

    AnnotationConfigApplicationContext context;
    JdbcClient jdbc;
    OrderRepository orders;
    RegisterShipmentsUseCase useCase;
    String key;

    @BeforeAll
    static void createSchema() throws Exception {
        JdbcClient client = JdbcClient.create(new DriverManagerDataSource(ORACLE.getJdbcUrl(), ORACLE.getUsername(), ORACLE.getPassword()));
        for (String sql : Files.readString(Path.of("docker/oracle/init/01-schema.sql")).split(";")) {
            String stmt = sql.replaceAll("(?m)^--.*$", "").strip();
            if (stmt.startsWith("CREATE TABLE")) {
                client.sql(stmt).update();
            }
        }
    }

    @BeforeEach
    void setUp() {
        key = "K" + UUID.randomUUID().toString().substring(0, 8);
        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> new DriverManagerDataSource(ORACLE.getJdbcUrl(), ORACLE.getUsername(), ORACLE.getPassword()));
        context.registerBean(PlatformTransactionManager.class, () -> new DataSourceTransactionManager(context.getBean(DataSource.class)));
        context.registerBean(JdbcClient.class, () -> JdbcClient.create(context.getBean(DataSource.class)));
        context.registerBean(ApplicantProperties.class, () -> new ApplicantProperties(key, "홍길동"));
        context.register(TransactionConfig.class, JdbcOrderRepository.class, JdbcShipmentRepository.class);
        context.refresh();
        jdbc = context.getBean(JdbcClient.class);
        orders = context.getBean(OrderRepository.class);
        useCase = new RegisterShipmentsService(orders, context.getBean(ShipmentRepository.class), notice -> {});
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private String status(String orderId) {
        return jdbc.sql("SELECT STATUS FROM ORDER_TB WHERE ORDER_ID = :id AND APPLICANT_KEY = :key")
                .param("id", orderId).param("key", key).query(String.class).single();
    }

    private List<String> shippedOrderIds() {
        return jdbc.sql("SELECT ORDER_ID FROM SHIPMENT_TB WHERE APPLICANT_KEY = :key ORDER BY SHIPMENT_ID")
                .param("key", key).query(String.class).list();
    }

    private NewOrder order(String itemId, OrderStatus status) {
        return new NewOrder("U1", itemId, "김철수", "서울", "셔츠", "1000", status);
    }

    @Test
    void RECEIPT_UPLOADED_주문만_SHIPPED가_되고_SHIPMENT_TB에_행이_생긴다() {
        orders.saveAll(List.of(order("I1", OrderStatus.RECEIPT_UPLOADED), order("I2", OrderStatus.RECEIVED), order("I3", OrderStatus.RECEIPT_UPLOADED)));

        useCase.registerShipments(10);

        assertThat(status("A001")).isEqualTo("SHIPPED");
        assertThat(status("A002")).isEqualTo("RECEIVED");
        assertThat(status("A003")).isEqualTo("SHIPPED");
        assertThat(shippedOrderIds()).containsExactly("A001", "A003");
    }

    @Test
    void 한_주문의_등록이_실패해도_롤백되고_다음_주문은_커밋된다() {
        orders.saveAll(List.of(order("I1", OrderStatus.RECEIPT_UPLOADED), order("I2", OrderStatus.RECEIPT_UPLOADED)));
        ShipmentRepository real = context.getBean(ShipmentRepository.class);
        ShipmentRepository oversizedFirst = o -> real.register("A001".equals(o.orderId())
                ? new Order(o.orderId(), o.userId(), "I".repeat(101), o.name(), o.address(), o.itemName(), o.price(), o.status())
                : o);

        new RegisterShipmentsService(orders, oversizedFirst, notice -> {}).registerShipments(10);

        assertThat(status("A001")).isEqualTo("SHIPMENT_FAILED");
        assertThat(status("A002")).isEqualTo("SHIPPED");
        assertThat(shippedOrderIds()).containsExactly("A002");
    }

    @Test
    void 건수_제한만큼만_처리하고_다시_실행해도_중복_등록하지_않는다() {
        orders.saveAll(List.of(order("I1", OrderStatus.RECEIPT_UPLOADED), order("I2", OrderStatus.RECEIPT_UPLOADED)));

        useCase.registerShipments(1);
        assertThat(shippedOrderIds()).containsExactly("A001");
        assertThat(status("A002")).isEqualTo("RECEIPT_UPLOADED");
        useCase.registerShipments(1);
        assertThat(shippedOrderIds()).containsExactly("A001", "A002");
        useCase.registerShipments(1);

        assertThat(shippedOrderIds()).containsExactly("A001", "A002");
    }
}

package com.eai.integration.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.application.port.out.ShipmentRepository;
import com.eai.integration.config.ApplicantProperties;
import com.eai.integration.domain.Order;
import com.eai.integration.domain.OrderStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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
class JdbcShipmentRepositoryTest {

    @Container
    static final OracleContainer ORACLE = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Configuration
    @EnableTransactionManagement
    static class TransactionConfig {
    }

    AnnotationConfigApplicationContext context;
    JdbcClient jdbc;
    ShipmentRepository repository;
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
        context.registerBean(ApplicantProperties.class, () -> new ApplicantProperties(key, "이름"));
        context.register(TransactionConfig.class, JdbcShipmentRepository.class);
        context.refresh();
        jdbc = context.getBean(JdbcClient.class);
        repository = context.getBean(ShipmentRepository.class);
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private Order order(String id, OrderStatus status) {
        jdbc.sql("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, ITEM_ID, ADDRESS, STATUS) VALUES (:id, :key, 'I1', '서울', :status)")
                .param("id", id).param("key", key).param("status", status.name()).update();
        return new Order(id, "U1", "I1", "김철수", "서울", "셔츠", "1000", status);
    }

    private List<Map<String, Object>> shipments() {
        return jdbc.sql("SELECT * FROM SHIPMENT_TB WHERE APPLICANT_KEY = :key ORDER BY SHIPMENT_ID")
                .param("key", key).query().listOfRows();
    }

    private String statusOf(String id) {
        return jdbc.sql("SELECT STATUS FROM ORDER_TB WHERE ORDER_ID = :id AND APPLICANT_KEY = :key")
                .param("id", id).param("key", key).query(String.class).single();
    }

    @Test
    void 배송을_등록하면_SHIPMENT_ID를_채번해_저장하고_SHIPPED가_된다() {
        assertThat(repository.register(order("A001", OrderStatus.RECEIPT_UPLOADED))).isTrue();
        assertThat(repository.register(order("A002", OrderStatus.RECEIPT_UPLOADED))).isTrue();

        assertThat(shipments()).extracting(r -> r.get("SHIPMENT_ID")).containsExactly("A001", "A002");
        assertThat(shipments()).extracting(r -> r.get("ORDER_ID")).containsExactly("A001", "A002");
        assertThat(shipments().get(0)).containsEntry("ITEM_ID", "I1").containsEntry("ADDRESS", "서울");
        assertThat(statusOf("A001")).isEqualTo("SHIPPED");
    }

    @Test
    void 채번은_내_지원자_키의_최댓값만_따르고_주문_번호와_독립이다() {
        jdbc.sql("INSERT INTO SHIPMENT_TB (SHIPMENT_ID, APPLICANT_KEY) VALUES ('A999', :key)").param("key", key).update();
        jdbc.sql("INSERT INTO SHIPMENT_TB (SHIPMENT_ID, APPLICANT_KEY) VALUES ('C010', :key)").param("key", "OTHER_" + key).update();
        Order mine = order("D007", OrderStatus.RECEIPT_UPLOADED);
        jdbc.sql("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, STATUS) VALUES ('D007', :key, 'RECEIPT_UPLOADED')")
                .param("key", "OTHER_" + key).update();

        assertThat(repository.register(mine)).isTrue();

        assertThat(shipments()).extracting(r -> r.get("SHIPMENT_ID")).containsExactly("A999", "B001");
        assertThat(shipments().get(1)).containsEntry("ORDER_ID", "D007");
        assertThat(jdbc.sql("SELECT STATUS FROM ORDER_TB WHERE ORDER_ID = 'D007' AND APPLICANT_KEY = :key")
                .param("key", "OTHER_" + key).query(String.class).single()).isEqualTo("RECEIPT_UPLOADED");
    }

    @Test
    void 상태가_이미_바뀐_주문은_등록하지_않는다() {
        assertThat(repository.register(order("A001", OrderStatus.SHIPPED))).isFalse();

        assertThat(shipments()).isEmpty();
    }

    @Test
    void INSERT가_실패하면_STATUS_갱신도_롤백된다() {
        Order broken = order("A001", OrderStatus.RECEIPT_UPLOADED);
        Order tooLong = new Order(broken.orderId(), "U1", "I".repeat(101), "김철수", "서울", "셔츠", "1000", broken.status());

        assertThatThrownBy(() -> repository.register(tooLong)).isInstanceOf(RuntimeException.class);

        assertThat(shipments()).isEmpty();
        assertThat(statusOf("A001")).isEqualTo("RECEIPT_UPLOADED");
    }
}

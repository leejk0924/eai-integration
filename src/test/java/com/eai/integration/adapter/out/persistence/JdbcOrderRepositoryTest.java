package com.eai.integration.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.adapter.out.xml.XmlOrderFileParser;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.service.OrderFileProcessor;
import com.eai.integration.config.ApplicantProperties;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.OrderStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.sql.DataSource;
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
class JdbcOrderRepositoryTest {

    @Container
    static final OracleContainer ORACLE = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @TempDir
    Path dir;

    @Configuration
    @EnableTransactionManagement
    static class TransactionConfig {
    }

    AnnotationConfigApplicationContext context;
    JdbcClient jdbc;
    OrderRepository repository;
    OrderFileProcessor processor;

    @BeforeEach
    void setUp() throws Exception {
        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> new DriverManagerDataSource(ORACLE.getJdbcUrl(), ORACLE.getUsername(), ORACLE.getPassword()));
        context.registerBean(PlatformTransactionManager.class, () -> new DataSourceTransactionManager(context.getBean(DataSource.class)));
        context.registerBean(JdbcClient.class, () -> JdbcClient.create(context.getBean(DataSource.class)));
        context.registerBean(ApplicantProperties.class, () -> new ApplicantProperties("K", "이름"));
        context.register(TransactionConfig.class, JdbcOrderRepository.class);
        context.refresh();
        jdbc = context.getBean(JdbcClient.class);
        boolean exists = jdbc.sql("SELECT COUNT(*) FROM USER_TABLES WHERE TABLE_NAME = 'ORDER_TB'").query(Integer.class).single() > 0;
        if (exists) {
            jdbc.sql("DELETE FROM ORDER_TB").update();
        } else {
            for (String sql : Files.readString(Path.of("docker/oracle/init/01-schema.sql")).split(";")) {
                String stmt = sql.replaceAll("(?m)^--.*$", "").strip();
                if (stmt.startsWith("CREATE TABLE ORDER_TB")) {
                    jdbc.sql(stmt).update();
                }
            }
        }
        repository = context.getBean(OrderRepository.class);
        processor = new OrderFileProcessor(new XmlOrderFileParser(), repository);
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private NewOrder order(String itemId, String price) {
        return new NewOrder("U1", itemId, "김철수", "서울", "셔츠", price, OrderStatus.RECEIVED);
    }

    private List<Map<String, Object>> rows() {
        return jdbc.sql("SELECT ORDER_ID, STATUS FROM ORDER_TB ORDER BY ORDER_ID").query().listOfRows();
    }

    @Test
    void ORDER_ID를_MAX_더하기_1로_채번해_저장한다() {
        repository.saveAll(List.of(order("I1", "1000"), order("I2", "2000")));
        repository.saveAll(List.of(order("I3", "3000")));

        assertThat(rows()).extracting(r -> r.get("ORDER_ID")).containsExactly("A001", "A002", "A003");
    }

    @Test
    void 다른_APPLICANT_KEY의_주문은_채번에_영향을_주지_않는다() {
        jdbc.sql("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, STATUS) VALUES ('B005', 'OTHER', 'RECEIVED')").update();

        repository.saveAll(List.of(order("I1", "1000")));

        assertThat(jdbc.sql("SELECT ORDER_ID FROM ORDER_TB WHERE APPLICANT_KEY = 'K'").query(String.class).single()).isEqualTo("A001");
    }

    @Test
    void 파일_하나가_실패하면_전체가_롤백된다() {
        String tooLong = "9".repeat(101);

        assertThatThrownBy(() -> repository.saveAll(List.of(order("I1", "1000"), order("I2", tooLong))))
                .isInstanceOf(RuntimeException.class);

        assertThat(rows()).isEmpty();
    }

    @Test
    void 파일을_처리하면_RECEIVED_CUSTOMER_NOT_FOUND_INVALID_ITEM으로_저장한다() throws Exception {
        StringBuilder xml = new StringBuilder("<HEADER><USER_ID>U1</USER_ID><NAME>김철수</NAME><ADDRESS>서울</ADDRESS></HEADER>");
        for (int i = 0; i < 63; i++) {
            xml.append("<ITEM><USER_ID>U1</USER_ID><ITEM_ID>I%d</ITEM_ID><ITEM_NAME>셔츠</ITEM_NAME><PRICE>1000</PRICE></ITEM>".formatted(i));
        }
        for (int i = 0; i < 7; i++) {
            xml.append("<ITEM><USER_ID>U9</USER_ID><ITEM_ID>X%d</ITEM_ID><ITEM_NAME>바지</ITEM_NAME><PRICE>2000</PRICE></ITEM>".formatted(i));
        }
        xml.append("<ITEM><USER_ID>U1</USER_ID><ITEM_NAME>모자</ITEM_NAME><PRICE>500</PRICE></ITEM>");
        Path file = dir.resolve("order.xml");
        Files.write(file, xml.toString().getBytes(StandardCharsets.UTF_8));

        processor.process(file);

        Map<String, Long> counts = new java.util.HashMap<>();
        rows().forEach(r -> counts.merge((String) r.get("STATUS"), 1L, Long::sum));
        assertThat(counts).containsEntry("RECEIVED", 63L).containsEntry("CUSTOMER_NOT_FOUND", 7L).containsEntry("INVALID_ITEM", 1L);
        assertThat(rows().get(70).get("ORDER_ID")).isEqualTo("A071");
    }
}

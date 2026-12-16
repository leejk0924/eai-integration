package com.eai.integration.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eai.integration.adapter.out.xml.XmlOrderFileParser;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.service.OrderFileProcessor;
import com.eai.integration.application.service.StageLog;
import com.eai.integration.config.ApplicantProperties;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.domain.OrderStatus;
import com.eai.integration.support.LogCapture;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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

    @Configuration
    @EnableTransactionManagement
    static class TransactionConfig {
    }

    @TempDir
    Path dir;

    AnnotationConfigApplicationContext context;
    JdbcClient jdbc;
    OrderRepository repository;
    OrderFileProcessor processor;
    String key;

    @BeforeAll
    static void createSchema() throws Exception {
        JdbcClient client = JdbcClient.create(new DriverManagerDataSource(ORACLE.getJdbcUrl(), ORACLE.getUsername(), ORACLE.getPassword()));
        for (String sql : Files.readString(Path.of("docker/oracle/init/01-schema.sql")).split(";")) {
            String stmt = sql.replaceAll("(?m)^--.*$", "").strip();
            if (stmt.startsWith("CREATE TABLE ORDER_TB")) {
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
        context.register(TransactionConfig.class, JdbcOrderRepository.class);
        context.refresh();
        jdbc = context.getBean(JdbcClient.class);
        repository = context.getBean(OrderRepository.class);
        processor = new OrderFileProcessor(new XmlOrderFileParser(), repository, notice -> {});
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    private NewOrder order(String itemId, String price) {
        return new NewOrder("U1", itemId, "김철수", "서울", "셔츠", price, OrderStatus.RECEIVED);
    }

    private List<Map<String, Object>> rows() {
        return jdbc.sql("SELECT * FROM ORDER_TB WHERE APPLICANT_KEY = :key ORDER BY ORDER_ID")
                .param("key", key)
                .query()
                .listOfRows();
    }

    private Path write(String xml) throws Exception {
        Path file = dir.resolve("order.xml");
        Files.write(file, xml.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    @Test
    void ORDER_ID를_MAX_더하기_1로_채번해_저장한다() {
        repository.saveAll(List.of(order("I1", "1000"), order("I2", "2000")));
        repository.saveAll(List.of(order("I3", "3000")));

        assertThat(rows()).extracting(r -> r.get("ORDER_ID")).containsExactly("A001", "A002", "A003");
    }

    @Test
    void 저장된_주문마다_파일_traceId와_실제_orderId_상태로_save_order_로그를_남긴다() throws Exception {
        try (LogCapture capture = new LogCapture(OrderFileProcessor.class)) {
            processor.process("T1", write("""
                    <ITEM><USER_ID>U1</USER_ID><ITEM_ID>I1</ITEM_ID><ITEM_NAME>셔츠</ITEM_NAME><PRICE>1000</PRICE></ITEM>
                    <ITEM><USER_ID>U1</USER_ID><ITEM_ID>I2</ITEM_ID><ITEM_NAME>바지</ITEM_NAME></ITEM>
                    <HEADER><USER_ID>U1</USER_ID><NAME>김철수</NAME><ADDRESS>서울</ADDRESS></HEADER>
                    """));

            assertThat(capture.messages()).containsExactly(
                    StageLog.success("T1", "A001", "save-order", "NEW", "RECEIVED"),
                    StageLog.success("T1", "A002", "save-order", "NEW", "INVALID_ITEM"));
        }
    }

    @Test
    void 주문_ID로_내_주문만_조회한다() {
        jdbc.sql("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, STATUS) VALUES ('A001', 'OTHER_" + key + "', 'RECEIVED')").update();
        repository.saveAll(List.of(order("I1", "1000")));

        assertThat(repository.find("A001")).get().extracting("itemId", "status").containsExactly("I1", OrderStatus.RECEIVED);
        assertThat(repository.find("A002")).isEmpty();
    }

    @Test
    void 상태_조건이_맞을_때만_갱신하고_다른_지원자_행은_건드리지_않는다() {
        String other = "OTHER_" + key;
        jdbc.sql("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, STATUS) VALUES ('A001', '" + other + "', 'RECEIPT_FAILED')").update();
        jdbc.sql("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, STATUS) VALUES ('A001', '" + key + "', 'RECEIPT_FAILED')").update();

        assertThat(repository.updateStatus("A001", OrderStatus.SHIPMENT_FAILED, OrderStatus.RECEIPT_UPLOADED)).isFalse();
        assertThat(repository.updateStatus("A001", OrderStatus.RECEIPT_FAILED, OrderStatus.RECEIVED)).isTrue();
        assertThat(repository.updateStatus("A001", OrderStatus.RECEIPT_FAILED, OrderStatus.RECEIVED)).isFalse();

        assertThat(statusOf("A001", key)).isEqualTo("RECEIVED");
        assertThat(statusOf("A001", other)).isEqualTo("RECEIPT_FAILED");
    }

    @Test
    void 배치가_상태를_진전시킨_뒤의_재처리_갱신은_덮어쓰지_않는다() {
        jdbc.sql("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, STATUS) VALUES ('A001', '" + key + "', 'SHIPPED')").update();

        assertThat(repository.updateStatus("A001", OrderStatus.SHIPMENT_FAILED, OrderStatus.RECEIPT_UPLOADED)).isFalse();

        assertThat(statusOf("A001", key)).isEqualTo("SHIPPED");
    }

    @Test
    void 상태별_목록은_마지막_orderId_이후를_ORDER_ID_순으로_읽는다() {
        repository.saveAll(List.of(order("I1", "1000"), order("I2", "2000"), order("I3", "3000")));

        assertThat(repository.findByStatusAfter(OrderStatus.RECEIVED, "", 2)).extracting("orderId").containsExactly("A001", "A002");
        assertThat(repository.findByStatusAfter(OrderStatus.RECEIVED, "A002", 2)).extracting("orderId").containsExactly("A003");
    }

    private String statusOf(String orderId, String applicantKey) {
        return jdbc.sql("SELECT STATUS FROM ORDER_TB WHERE ORDER_ID = :id AND APPLICANT_KEY = :key")
                .param("id", orderId).param("key", applicantKey).query(String.class).single();
    }

    @Test
    void 저장한_주문의_ORDER_ID를_입력_순서대로_돌려준다() {
        assertThat(repository.saveAll(List.of(order("I1", "1000"), order("I2", "2000")))).containsExactly("A001", "A002");
    }

    @Test
    void 다른_APPLICANT_KEY의_주문은_채번에_영향을_주지_않는다() {
        jdbc.sql("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, STATUS) VALUES ('B005', 'OTHER_" + key + "', 'RECEIVED')").update();

        repository.saveAll(List.of(order("I1", "1000")));

        assertThat(rows()).extracting(r -> r.get("ORDER_ID")).containsExactly("A001");
    }

    @Test
    void 파일_하나가_실패하면_전체가_롤백된다() {
        NewOrder broken = new NewOrder("U1", "I2", "김철수", "서울", "셔츠", "1000", null);

        assertThatThrownBy(() -> repository.saveAll(List.of(order("I1", "1000"), broken)))
                .isInstanceOf(RuntimeException.class);

        assertThat(rows()).isEmpty();
    }

    @Test
    void 고객별_NAME과_ADDRESS를_각_주문에_저장한다() throws Exception {
        processor.process("order", write("""
                <ITEM><USER_ID>U1</USER_ID><ITEM_ID>I1</ITEM_ID><ITEM_NAME>셔츠</ITEM_NAME><PRICE>1000</PRICE></ITEM>
                <HEADER><USER_ID>U2</USER_ID><NAME>이영희</NAME><ADDRESS>부산</ADDRESS></HEADER>
                <ITEM><USER_ID>U2</USER_ID><ITEM_ID>I2</ITEM_ID><ITEM_NAME>바지</ITEM_NAME><PRICE>2000</PRICE></ITEM>
                <HEADER><USER_ID>U1</USER_ID><NAME>김철수</NAME><ADDRESS>서울</ADDRESS></HEADER>
                <ITEM><USER_ID>U9</USER_ID><ITEM_ID>I3</ITEM_ID><ITEM_NAME>모자</ITEM_NAME><PRICE>3000</PRICE></ITEM>
                """));

        List<Map<String, Object>> rows = rows();
        assertThat(rows).extracting(r -> r.get("USER_ID")).containsExactly("U1", "U2", "U9");
        assertThat(rows).extracting(r -> r.get("NAME")).containsExactly("김철수", "이영희", null);
        assertThat(rows).extracting(r -> r.get("ADDRESS")).containsExactly("서울", "부산", null);
        assertThat(rows).extracting(r -> r.get("ITEM_ID")).containsExactly("I1", "I2", "I3");
        assertThat(rows).extracting(r -> r.get("ITEM_NAME")).containsExactly("셔츠", "바지", "모자");
        assertThat(rows).extracting(r -> r.get("PRICE")).containsExactly("1000", "2000", "3000");
        assertThat(rows).extracting(r -> r.get("STATUS")).containsExactly("RECEIVED", "RECEIVED", "CUSTOMER_NOT_FOUND");
    }

    @Test
    void 컬럼_길이를_넘는_값은_줄여서_저장하고_파일_전체를_저장한다() throws Exception {
        String longName = "가".repeat(60);
        processor.process("order", write("""
                <HEADER><USER_ID>U1</USER_ID><NAME>김철수</NAME><ADDRESS>서울</ADDRESS></HEADER>
                <ITEM><USER_ID>U1</USER_ID><ITEM_ID>I1</ITEM_ID><ITEM_NAME>%s</ITEM_NAME><PRICE>1000</PRICE></ITEM>
                <ITEM><USER_ID>U1</USER_ID><ITEM_NAME>모자</ITEM_NAME><PRICE>%s</PRICE></ITEM>
                """.formatted(longName, "a".repeat(150))));

        List<Map<String, Object>> rows = rows();
        assertThat(rows).extracting(r -> r.get("STATUS")).containsExactly("RECEIVED", "INVALID_ITEM");
        assertThat((String) rows.get(0).get("ITEM_NAME")).endsWith("...").startsWith("가가가");
        assertThat((String) rows.get(1).get("PRICE")).endsWith("...");
    }

    @Test
    void 나중에_HEADER가_들어오면_CUSTOMER_NOT_FOUND_주문을_RECEIVED로_바꾸고_고객정보를_채운다() throws Exception {
        processor.process("first", write("<ITEM><USER_ID>USER16</USER_ID><ITEM_ID>I1</ITEM_ID><ITEM_NAME>셔츠</ITEM_NAME><PRICE>1000</PRICE></ITEM>"
                + "<ITEM><USER_ID>USER17</USER_ID><ITEM_ID>I2</ITEM_ID><ITEM_NAME>바지</ITEM_NAME><PRICE>2000</PRICE></ITEM>"
                + "<ITEM><USER_ID>USER16</USER_ID><ITEM_NAME>모자</ITEM_NAME><PRICE>500</PRICE></ITEM>"));
        assertThat(rows()).extracting(r -> r.get("STATUS")).containsExactly("CUSTOMER_NOT_FOUND", "CUSTOMER_NOT_FOUND", "INVALID_ITEM");

        try (LogCapture capture = new LogCapture(OrderFileProcessor.class)) {
            processor.process("second", write("<HEADER><USER_ID>USER16</USER_ID><NAME>김철수</NAME><ADDRESS>서울</ADDRESS></HEADER>"));

            assertThat(capture.messages()).containsExactly(StageLog.success("second", "A001", "resolve-customer", "CUSTOMER_NOT_FOUND", "RECEIVED"));
        }

        List<Map<String, Object>> rows = rows();
        assertThat(rows).extracting(r -> r.get("STATUS")).containsExactly("RECEIVED", "CUSTOMER_NOT_FOUND", "INVALID_ITEM");
        assertThat(rows.get(0)).containsEntry("NAME", "김철수").containsEntry("ADDRESS", "서울");
        assertThat(rows.get(1).get("NAME")).isNull();
    }

    @Test
    void 같은_고객의_보류_주문_여러_건을_ORDER_ID_순으로_해소하고_중복_HEADER는_먼저_나온_값을_쓴다() throws Exception {
        processor.process("first", write("<ITEM><USER_ID>USER16</USER_ID><ITEM_ID>I1</ITEM_ID><ITEM_NAME>셔츠</ITEM_NAME><PRICE>1000</PRICE></ITEM>"
                + "<ITEM><USER_ID>USER16</USER_ID><ITEM_ID>I2</ITEM_ID><ITEM_NAME>바지</ITEM_NAME><PRICE>2000</PRICE></ITEM>"));
        String longAddress = "가".repeat(40);

        try (LogCapture capture = new LogCapture(OrderFileProcessor.class)) {
            processor.process("second", write("<HEADER><USER_ID>USER16</USER_ID><NAME>김철수</NAME><ADDRESS>" + longAddress + "</ADDRESS></HEADER>"
                    + "<HEADER><USER_ID>USER16</USER_ID><NAME>이영희</NAME><ADDRESS>부산</ADDRESS></HEADER>"));

            assertThat(capture.messages()).containsExactly(
                    StageLog.success("second", "A001", "resolve-customer", "CUSTOMER_NOT_FOUND", "RECEIVED"),
                    StageLog.success("second", "A002", "resolve-customer", "CUSTOMER_NOT_FOUND", "RECEIVED"));
        }

        List<Map<String, Object>> rows = rows();
        assertThat(rows).extracting(r -> r.get("NAME")).containsExactly("김철수", "김철수");
        assertThat((String) rows.get(0).get("ADDRESS")).endsWith("...").startsWith("가가가");

        try (LogCapture capture = new LogCapture(OrderFileProcessor.class)) {
            processor.process("third", write("<HEADER><USER_ID>USER16</USER_ID><NAME>박민수</NAME><ADDRESS>대구</ADDRESS></HEADER>"));

            assertThat(capture.messages()).isEmpty();
        }
        assertThat(rows()).extracting(r -> r.get("NAME")).containsExactly("김철수", "김철수");
    }

    @Test
    void 다른_지원자의_CUSTOMER_NOT_FOUND_주문은_바꾸지_않는다() throws Exception {
        String other = "OTHER_" + key;
        jdbc.sql("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, USER_ID, STATUS) VALUES ('A001', '" + other + "', 'USER16', 'CUSTOMER_NOT_FOUND')").update();

        processor.process("second", write("<HEADER><USER_ID>USER16</USER_ID><NAME>김철수</NAME><ADDRESS>서울</ADDRESS></HEADER>"));

        assertThat(statusOf("A001", other)).isEqualTo("CUSTOMER_NOT_FOUND");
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

        processor.process("order", write(xml.toString()));

        Map<String, Long> counts = new HashMap<>();
        rows().forEach(r -> counts.merge((String) r.get("STATUS"), 1L, Long::sum));
        assertThat(counts).containsEntry("RECEIVED", 63L).containsEntry("CUSTOMER_NOT_FOUND", 7L).containsEntry("INVALID_ITEM", 1L);
        assertThat(rows().get(70).get("ORDER_ID")).isEqualTo("A071");
    }
}

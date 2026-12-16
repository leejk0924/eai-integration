package com.eai.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.adapter.out.ftp.FtpReceiptUploader;
import com.eai.integration.adapter.out.persistence.JdbcOrderRepository;
import com.eai.integration.application.port.in.UploadReceiptsUseCase;
import com.eai.integration.application.port.out.OrderRepository;
import com.eai.integration.application.service.UploadReceiptsService;
import com.eai.integration.config.ApplicantProperties;
import com.eai.integration.config.FtpProperties;
import com.eai.integration.adapter.in.startup.ReceiptRecoveryRunner;
import com.eai.integration.domain.NewOrder;
import com.eai.integration.support.FtpTestServer;
import com.eai.integration.domain.OrderStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
class ReceiptBatchFlowTest {

    @Container
    static final OracleContainer ORACLE = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Configuration
    @EnableTransactionManagement
    static class TransactionConfig {
    }

    @TempDir
    Path ftpHome;

    AnnotationConfigApplicationContext context;
    FtpTestServer ftp;
    JdbcClient jdbc;
    OrderRepository repository;
    UploadReceiptsUseCase useCase;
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
    void setUp() throws Exception {
        key = "K" + UUID.randomUUID().toString().substring(0, 8);
        ftp = new FtpTestServer(ftpHome);
        ftp.start();

        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> new DriverManagerDataSource(ORACLE.getJdbcUrl(), ORACLE.getUsername(), ORACLE.getPassword()));
        context.registerBean(PlatformTransactionManager.class, () -> new DataSourceTransactionManager(context.getBean(DataSource.class)));
        context.registerBean(JdbcClient.class, () -> JdbcClient.create(context.getBean(DataSource.class)));
        context.registerBean(ApplicantProperties.class, () -> new ApplicantProperties(key, "홍길동"));
        context.register(TransactionConfig.class, JdbcOrderRepository.class);
        context.refresh();
        jdbc = context.getBean(JdbcClient.class);
        repository = context.getBean(OrderRepository.class);
        useCase = new UploadReceiptsService(repository, new FtpReceiptUploader(new FtpProperties("localhost", ftp.port(), "accounting", "accounting", "/")), "홍길동", notice -> {});
    }

    @AfterEach
    void tearDown() {
        ftp.stop();
        context.close();
    }

    private String status(String orderId) {
        return jdbc.sql("SELECT STATUS FROM ORDER_TB WHERE ORDER_ID = :id AND APPLICANT_KEY = :key")
                .param("id", orderId)
                .param("key", key)
                .query(String.class)
                .single();
    }

    private NewOrder order(String itemId, OrderStatus status) {
        return new NewOrder("U1", itemId, "김철수", "서울", "셔츠", "1000", status);
    }

    @Test
    void RECEIVED_주문은_배치_후_RECEIPT_UPLOADED가_되고_FTP에_파일이_있다() throws Exception {
        repository.saveAll(List.of(order("I1", OrderStatus.RECEIVED), order("I2", OrderStatus.CUSTOMER_NOT_FOUND)));

        useCase.uploadReceipts(10);

        assertThat(status("A001")).isEqualTo("RECEIPT_UPLOADED");
        assertThat(status("A002")).isEqualTo("CUSTOMER_NOT_FOUND");
        assertThat(Files.readString(ftpHome.resolve("홍길동_A001.txt"), StandardCharsets.UTF_8)).contains("주문번호: A001", "상품명: 셔츠");
        assertThat(ftpHome.resolve("홍길동_A002.txt")).doesNotExist();
    }

    private void markUploading() {
        jdbc.sql("UPDATE ORDER_TB SET STATUS = 'RECEIPT_UPLOADING' WHERE APPLICANT_KEY = :key").param("key", key).update();
    }

    @Test
    void 같은_파일이_이미_있으면_저장_명령_없이_완료_처리한다() throws Exception {
        repository.saveAll(List.of(order("I1", OrderStatus.RECEIVED)));
        useCase.uploadReceipts(10);
        markUploading();
        int storBefore = ftp.storCount();
        byte[] original = Files.readAllBytes(ftpHome.resolve("홍길동_A001.txt"));

        useCase.recoverUploading();

        assertThat(status("A001")).isEqualTo("RECEIPT_UPLOADED");
        assertThat(ftp.storCount()).isEqualTo(storBefore);
        assertThat(Files.readAllBytes(ftpHome.resolve("홍길동_A001.txt"))).isEqualTo(original);
    }

    @Test
    void 크기가_다른_파일이_있으면_저장_명령_없이_RECEIPT_FAILED가_되고_원본을_보존한다() throws Exception {
        repository.saveAll(List.of(order("I1", OrderStatus.RECEIVED)));
        Files.writeString(ftpHome.resolve("홍길동_A001.txt"), "일부만", StandardCharsets.UTF_8);

        useCase.uploadReceipts(10);

        assertThat(status("A001")).isEqualTo("RECEIPT_FAILED");
        assertThat(ftp.storCount()).isZero();
        assertThat(Files.readString(ftpHome.resolve("홍길동_A001.txt"), StandardCharsets.UTF_8)).isEqualTo("일부만");
    }

    @Test
    void 기동_러너가_RECEIPT_UPLOADING_주문을_복구한다() throws Exception {
        repository.saveAll(List.of(order("I1", OrderStatus.RECEIVED)));
        markUploading();

        new ReceiptRecoveryRunner(useCase).run(null);

        assertThat(status("A001")).isEqualTo("RECEIPT_UPLOADED");
        assertThat(ftpHome.resolve("홍길동_A001.txt")).exists();
    }

    @Test
    void FTP가_내려가_있으면_RECEIPT_FAILED가_된다() {
        repository.saveAll(List.of(order("I1", OrderStatus.RECEIVED)));
        ftp.stop();

        useCase.uploadReceipts(10);

        assertThat(status("A001")).isEqualTo("RECEIPT_FAILED");
    }
}

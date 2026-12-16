package com.eai.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

@Testcontainers
class SchemaTest {

    @Container
    static final OracleContainer ORACLE = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Test
    void 스키마_DDL이_실행되고_복합키가_적용된다() throws Exception {
        try (Connection conn = DriverManager.getConnection(
                ORACLE.getJdbcUrl(), ORACLE.getUsername(), ORACLE.getPassword());
             Statement st = conn.createStatement()) {

            String ddl = Files.readString(Path.of("docker/oracle/init/01-schema.sql"));
            for (String sql : ddl.split(";")) {
                String stmt = sql.replaceAll("(?m)^--.*$", "").strip();
                if (!stmt.isEmpty()) {
                    st.execute(stmt);
                }
            }

            st.execute("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, STATUS) VALUES ('A001', 'K', 'RECEIVED')");
            st.execute("INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, STATUS) VALUES ('A001', 'K2', 'RECEIVED')");

            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM ORDER_TB")) {
                rs.next();
                assertThat(rs.getInt(1)).isEqualTo(2);
            }
        }
    }
}

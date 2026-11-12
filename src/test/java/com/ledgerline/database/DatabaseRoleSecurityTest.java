package com.ledgerline.database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class DatabaseRoleSecurityTest {

    @Value("${spring.datasource.url:jdbc:postgresql://localhost:5432/ledgerline}")
    private String dbUrl;

    @Value("${DB_APP_USER:ledgerline_app}")
    private String appUser;

    @Value("${DB_APP_PASSWORD:app_secure_password}")
    private String appPassword;

    @Value("${FLYWAY_USER:ledgerline_migration}")
    private String migrationUser;

    @Value("${FLYWAY_PASSWORD:migration_secure_password}")
    private String migrationPassword;

    @Test
    @DisplayName("Verify runtime role (ledgerline_app) can perform DML operations (SELECT)")
    void testAppRoleCanPerformDml() throws SQLException {
        try (Connection conn = DriverManager.getConnection(dbUrl, appUser, appPassword);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT count(*) FROM users")) {
            assertTrue(rs.next(), "Query should return a result row");
            assertTrue(rs.getInt(1) >= 0, "Count must be non-negative");
        }
    }

    @Test
    @DisplayName("Verify runtime role (ledgerline_app) is denied schema creation (DDL CREATE TABLE)")
    void testAppRoleCannotCreateTable() {
        SQLException ex = assertThrows(SQLException.class, () -> {
            try (Connection conn = DriverManager.getConnection(dbUrl, appUser, appPassword);
                 Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE TABLE unauthorized_test_table (id INT)");
            }
        });
        assertTrue(ex.getMessage().contains("permission denied") || "42501".equals(ex.getSQLState()),
                "Expected permission denied or SQLState 42501, got: " + ex.getMessage());
    }

    @Test
    @DisplayName("Verify runtime role (ledgerline_app) is denied table dropping (DDL DROP TABLE)")
    void testAppRoleCannotDropTable() {
        SQLException ex = assertThrows(SQLException.class, () -> {
            try (Connection conn = DriverManager.getConnection(dbUrl, appUser, appPassword);
                 Statement stmt = conn.createStatement()) {
                stmt.execute("DROP TABLE users");
            }
        });
        assertTrue(ex.getMessage().contains("permission denied") || ex.getMessage().contains("must be owner") || "42501".equals(ex.getSQLState()),
                "Expected permission denied, got: " + ex.getMessage());
    }

    @Test
    @DisplayName("Verify runtime role (ledgerline_app) is denied TRUNCATE privilege")
    void testAppRoleCannotTruncate() {
        SQLException ex = assertThrows(SQLException.class, () -> {
            try (Connection conn = DriverManager.getConnection(dbUrl, appUser, appPassword);
                 Statement stmt = conn.createStatement()) {
                stmt.execute("TRUNCATE TABLE audit_logs");
            }
        });
        assertTrue(ex.getMessage().contains("permission denied") || "42501".equals(ex.getSQLState()),
                "Expected permission denied on TRUNCATE, got: " + ex.getMessage());
    }

    @Test
    @DisplayName("Verify migration role (ledgerline_migration) can perform DDL operations (CREATE and DROP TABLE)")
    void testMigrationRoleCanPerformDdl() throws SQLException {
        try (Connection conn = DriverManager.getConnection(dbUrl, migrationUser, migrationPassword);
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS migration_test_table (id INT PRIMARY KEY, name VARCHAR(50))");
            stmt.execute("DROP TABLE migration_test_table");
        }
    }

    @Test
    @DisplayName("Verify Flyway migration history exists and shows migrations applied")
    void testFlywaySchemaHistoryAccessible() throws SQLException {
        try (Connection conn = DriverManager.getConnection(dbUrl, migrationUser, migrationPassword);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT count(*) FROM flyway_schema_history WHERE success = true")) {
            assertTrue(rs.next(), "Query should return a result row");
            assertTrue(rs.getInt(1) > 0, "Flyway schema history must have at least one successfully applied migration");
        }
    }
}


package com.ledgerline.database;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountType;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:postgresql://localhost:5432/ledgerline",
    "spring.datasource.username=postgres",
    "spring.datasource.password=",
    "spring.flyway.enabled=true",
    "spring.jpa.hibernate.ddl-auto=validate",
    "ledgerline.bootstrap.admin-email=admin@ledgerline.com",
    "ledgerline.bootstrap.admin-password=change_this_secure_admin_password"
})
class DatabaseSchemaIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    @DisplayName("Verify Flyway migrations created all eight expected application tables")
    void verifyTablesExist() {
        List<String> tables = jdbcTemplate.queryForList(
            "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' ORDER BY table_name",
            String.class
        );

        assertTrue(tables.contains("users"), "users table must exist");
        assertTrue(tables.contains("accounts"), "accounts table must exist");
        assertTrue(tables.contains("transactions"), "transactions table must exist");
        assertTrue(tables.contains("ledger_entries"), "ledger_entries table must exist");
        assertTrue(tables.contains("deposits"), "deposits table must exist");
        assertTrue(tables.contains("withdrawals"), "withdrawals table must exist");
        assertTrue(tables.contains("idempotency_records"), "idempotency_records table must exist");
        assertTrue(tables.contains("audit_logs"), "audit_logs table must exist");
        assertTrue(tables.contains("flyway_schema_history"), "flyway_schema_history table must exist");
    }

    @Test
    @DisplayName("Verify SYSTEM_SETTLEMENT account is seeded correctly")
    void verifySystemSettlementSeeded() {
        Optional<Account> settlementOpt = accountRepository.findByAccountNumber("SYSTEM_SETTLEMENT");
        assertTrue(settlementOpt.isPresent(), "SYSTEM_SETTLEMENT account must be present");

        Account settlement = settlementOpt.get();
        assertEquals(AccountType.SYSTEM_SETTLEMENT, settlement.getAccountType());
        assertEquals("INR", settlement.getCurrency());
        assertNotNull(settlement.getBalance());
        assertNull(settlement.getUser());
    }

    @Test
    @DisplayName("Verify Database Constraints and Indexes")
    void verifyConstraintsAndIndexes() {
        // Verify unique constraints
        Integer ukEmail = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM information_schema.table_constraints WHERE constraint_name = 'uk_users_email'",
            Integer.class
        );
        assertEquals(1, ukEmail);

        Integer ukAccountNum = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM information_schema.table_constraints WHERE constraint_name = 'uk_accounts_number'",
            Integer.class
        );
        assertEquals(1, ukAccountNum);

        Integer ukIdempotency = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM information_schema.table_constraints WHERE constraint_name = 'uk_idempotency_key'",
            Integer.class
        );
        assertEquals(1, ukIdempotency);

        // Verify balance check constraint
        Integer chkBalance = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM information_schema.check_constraints WHERE constraint_name = 'chk_account_balance'",
            Integer.class
        );
        assertEquals(1, chkBalance);
    }

    @Test
    @DisplayName("Verify First-Admin Bootstrap created admin user")
    void verifyAdminBootstrapped() {
        Optional<User> adminOpt = userRepository.findByEmail("admin@ledgerline.com");
        assertTrue(adminOpt.isPresent(), "Bootstrapped admin must exist");
        assertEquals(UserRole.ROLE_ADMIN, adminOpt.get().getRole());
        assertNotNull(adminOpt.get().getPasswordHash());
    }
}


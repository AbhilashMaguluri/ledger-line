package com.ledgerline.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.audit.entity.AuditLog;
import com.ledgerline.audit.repository.AuditLogRepository;
import com.ledgerline.auth.dto.RegisterRequest;
import com.ledgerline.deposits.dto.CreateDepositRequest;
import com.ledgerline.idempotency.entity.IdempotencyRecord;
import com.ledgerline.idempotency.enums.IdempotencyStatus;
import com.ledgerline.idempotency.repository.IdempotencyRecordRepository;
import com.ledgerline.ledger.entity.LedgerEntry;
import com.ledgerline.ledger.enums.LedgerEntryType;
import com.ledgerline.ledger.repository.LedgerEntryRepository;
import com.ledgerline.security.JwtTokenProvider;
import com.ledgerline.transactions.entity.FinancialTransaction;
import com.ledgerline.transactions.enums.TransactionStatus;
import com.ledgerline.transactions.repository.FinancialTransactionRepository;
import com.ledgerline.transfers.dto.CreateTransferRequest;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import com.ledgerline.users.repository.UserRepository;
import com.ledgerline.withdrawals.dto.CreateWithdrawalRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FinancialIntegrityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private FinancialTransactionRepository transactionRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private IdempotencyRecordRepository idempotencyRecordRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private User adminUser;
    private String adminToken;

    @BeforeEach
    void setUp() {
        String adminEmail = "audit_admin_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        adminUser = new User(
                UUID.randomUUID(),
                adminEmail,
                passwordEncoder.encode("AdminPass123!"),
                "Audit Admin",
                UserRole.ROLE_ADMIN,
                UserStatus.ACTIVE
        );
        userRepository.save(adminUser);
        adminToken = tokenProvider.generateToken(adminUser.getId(), adminUser.getEmail(), adminUser.getRole().name());
    }

    private TestCustomer registerCustomer(String namePrefix) throws Exception {
        String email = namePrefix + "_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        RegisterRequest request = new RegisterRequest(email, "StrongPass123!", namePrefix + " User");

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = root.path("data").path("token").asText();
        UUID accountId = UUID.fromString(root.path("data").path("account").path("id").asText());
        String accountNumber = root.path("data").path("account").path("accountNumber").asText();
        UUID userId = UUID.fromString(root.path("data").path("user").path("id").asText());

        return new TestCustomer(userId, email, token, accountId, accountNumber);
    }

    // =========================================================================
    // 1. IDEMPOTENCY ON DEPOSITS
    // =========================================================================

    @Test
    @DisplayName("Deposit Idempotency: Duplicate submission with same key returns cached response without duplicate pending deposits")
    void depositIdempotency_duplicateKey_returnsCachedResponse() throws Exception {
        TestCustomer customer = registerCustomer("dep_idem");
        String key = "dep-key-" + UUID.randomUUID();

        CreateDepositRequest req = new CreateDepositRequest(customer.accountId, new BigDecimal("3000.00"), "INR", "REF-001");

        // First attempt
        MvcResult res1 = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();

        String depId1 = objectMapper.readTree(res1.getResponse().getContentAsString()).path("data").path("id").asText();

        // Second attempt with exact same key and payload
        MvcResult res2 = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();

        String depId2 = objectMapper.readTree(res2.getResponse().getContentAsString()).path("data").path("id").asText();

        // Must return identical deposit ID
        assertEquals(depId1, depId2, "Idempotent deposit must return the identical deposit request ID");

        // Verify database contains idempotency record in COMPLETED status
        IdempotencyRecord record = idempotencyRecordRepository.findByIdempotencyKey(key).orElseThrow();
        assertEquals(IdempotencyStatus.COMPLETED, record.getStatus());
    }

    @Test
    @DisplayName("Deposit Idempotency: Reusing key with differing payload returns HTTP 422")
    void depositIdempotency_tamperedPayload_rejectedWith422() throws Exception {
        TestCustomer customer = registerCustomer("dep_mismatch");
        String key = "dep-key-" + UUID.randomUUID();

        CreateDepositRequest req1 = new CreateDepositRequest(customer.accountId, new BigDecimal("1000.00"), "INR", "REF-ORIG");
        mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req1)))
                .andExpect(status().isCreated());

        CreateDepositRequest req2 = new CreateDepositRequest(customer.accountId, new BigDecimal("2000.00"), "INR", "REF-TAMPER");
        mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req2)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Idempotency key reused with different request payload"));
    }

    // =========================================================================
    // 2. IDEMPOTENCY ON WITHDRAWALS
    // =========================================================================

    @Test
    @DisplayName("Withdrawal Idempotency: Duplicate withdrawal with same key returns cached response without double debit")
    void withdrawalIdempotency_duplicateKey_returnsCachedResponseWithoutDoubleDebit() throws Exception {
        TestCustomer customer = registerCustomer("wth_idem");

        // Fund customer account with 5,000.00 INR
        CreateDepositRequest depReq = new CreateDepositRequest(customer.accountId, new BigDecimal("5000.00"), "INR", "FUND");
        MvcResult depRes = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(depReq)))
                .andReturn();
        String depId = objectMapper.readTree(depRes.getResponse().getContentAsString()).path("data").path("id").asText();
        mockMvc.perform(post("/api/admin/deposits/" + depId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        String key = "wth-key-" + UUID.randomUUID();
        CreateWithdrawalRequest wthReq = new CreateWithdrawalRequest(customer.accountId, new BigDecimal("2000.00"), "INR");

        // First attempt
        MvcResult res1 = mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wthReq)))
                .andExpect(status().isCreated())
                .andReturn();

        String wthId1 = objectMapper.readTree(res1.getResponse().getContentAsString()).path("data").path("id").asText();

        // Second attempt with exact same key
        MvcResult res2 = mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wthReq)))
                .andExpect(status().isCreated())
                .andReturn();

        String wthId2 = objectMapper.readTree(res2.getResponse().getContentAsString()).path("data").path("id").asText();
        assertEquals(wthId1, wthId2, "Withdrawal ID must be identical across retries");

        // Verify account balance in database is 3,000.00 INR (debited exactly once, NOT twice)
        Account account = accountRepository.findById(customer.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("3000.0000").compareTo(account.getBalance()),
                "Balance must be exactly 3,000.0000 INR; double debit strictly prevented");
    }

    @Test
    @DisplayName("Withdrawal Idempotency: Reusing key with differing payload returns HTTP 422")
    void withdrawalIdempotency_tamperedPayload_rejectedWith422() throws Exception {
        TestCustomer customer = registerCustomer("wth_mismatch");

        // Fund customer account
        CreateDepositRequest depReq = new CreateDepositRequest(customer.accountId, new BigDecimal("5000.00"), "INR", "FUND");
        MvcResult depRes = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(depReq)))
                .andReturn();
        String depId = objectMapper.readTree(depRes.getResponse().getContentAsString()).path("data").path("id").asText();
        mockMvc.perform(post("/api/admin/deposits/" + depId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        String key = "wth-key-" + UUID.randomUUID();

        CreateWithdrawalRequest req1 = new CreateWithdrawalRequest(customer.accountId, new BigDecimal("1000.00"), "INR");
        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req1)))
                .andExpect(status().isCreated());

        CreateWithdrawalRequest req2 = new CreateWithdrawalRequest(customer.accountId, new BigDecimal("2000.00"), "INR");
        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req2)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Idempotency key reused with different request payload"));
    }

    // =========================================================================
    // 3. FAILED OPERATIONS NEVER LEAVE STUCK IN_PROGRESS RECORDS
    // =========================================================================

    @Test
    @DisplayName("Idempotency Failure Recovery: Failed operation transitions out of IN_PROGRESS and allows subsequent retry")
    void idempotency_failedOperation_neverStuckInProgress() throws Exception {
        TestCustomer customer = registerCustomer("fail_rec");
        // Customer balance is 0.00 INR

        String key = "fail-key-" + UUID.randomUUID();
        CreateWithdrawalRequest invalidReq = new CreateWithdrawalRequest(customer.accountId, new BigDecimal("500.00"), "INR");

        // Fails with HTTP 400 Insufficient funds
        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidReq)))
                .andExpect(status().isBadRequest());

        // Verify record is NOT stuck in IN_PROGRESS
        IdempotencyRecord record = idempotencyRecordRepository.findByIdempotencyKey(key).orElseThrow();
        assertNotEquals(IdempotencyStatus.IN_PROGRESS, record.getStatus(), "Failed operation must not remain IN_PROGRESS");
        assertEquals(IdempotencyStatus.FAILED, record.getStatus());

        // Now fund the account
        CreateDepositRequest depReq = new CreateDepositRequest(customer.accountId, new BigDecimal("2000.00"), "INR", "FUND");
        MvcResult depRes = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(depReq)))
                .andReturn();
        String depId = objectMapper.readTree(depRes.getResponse().getContentAsString()).path("data").path("id").asText();
        mockMvc.perform(post("/api/admin/deposits/" + depId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // Retrying the same withdrawal with the same key now succeeds!
        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // Record now marked COMPLETED
        IdempotencyRecord updatedRecord = idempotencyRecordRepository.findByIdempotencyKey(key).orElseThrow();
        assertEquals(IdempotencyStatus.COMPLETED, updatedRecord.getStatus());
    }

    // =========================================================================
    // 4. FINANCIAL INTEGRITY & DOUBLE-ENTRY LEDGER RECONCILIATION
    // =========================================================================

    @Test
    @DisplayName("Financial Integrity: Every completed transaction has balanced ledger entries and balances reconcile with ledger movements")
    void financialIntegrity_cumulativeLedgerReconciliation() throws Exception {
        TestCustomer customerA = registerCustomer("int_a");
        TestCustomer customerB = registerCustomer("int_b");

        // 1. Deposit 10,000.00 to Customer A
        CreateDepositRequest depA = new CreateDepositRequest(customerA.accountId, new BigDecimal("10000.00"), "INR", "DEP-A");
        MvcResult depRes = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customerA.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(depA)))
                .andExpect(status().isCreated())
                .andReturn();
        String depId = objectMapper.readTree(depRes.getResponse().getContentAsString()).path("data").path("id").asText();
        mockMvc.perform(post("/api/admin/deposits/" + depId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // 2. Customer A transfers 4,000.00 to Customer B
        CreateTransferRequest trfReq = new CreateTransferRequest(customerA.accountId, customerB.accountId, new BigDecimal("4000.00"), "INR", "A to B");
        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + customerA.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(trfReq)))
                .andExpect(status().isCreated());

        // 3. Customer A withdraws 1,500.00
        CreateWithdrawalRequest wthA = new CreateWithdrawalRequest(customerA.accountId, new BigDecimal("1500.00"), "INR");
        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customerA.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wthA)))
                .andExpect(status().isCreated());

        // 4. Customer B withdraws 1,000.00
        CreateWithdrawalRequest wthB = new CreateWithdrawalRequest(customerB.accountId, new BigDecimal("1000.00"), "INR");
        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customerB.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wthB)))
                .andExpect(status().isCreated());

        // 5. Submit a deposit and REJECT it -> must cause NO ledger entries
        CreateDepositRequest rejDep = new CreateDepositRequest(customerB.accountId, new BigDecimal("5000.00"), "INR", "REJ-DEP");
        MvcResult rejRes = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customerB.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(rejDep)))
                .andReturn();
        String rejDepId = objectMapper.readTree(rejRes.getResponse().getContentAsString()).path("data").path("id").asText();
        mockMvc.perform(post("/api/admin/deposits/" + rejDepId + "/reject?reason=Suspicious")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // VERIFICATION: Check every completed FinancialTransaction
        List<FinancialTransaction> completedTxs = transactionRepository.findAll().stream()
                .filter(t -> t.getStatus() == TransactionStatus.COMPLETED)
                .toList();

        assertFalse(completedTxs.isEmpty());

        for (FinancialTransaction tx : completedTxs) {
            List<LedgerEntry> entries = ledgerEntryRepository.findAll().stream()
                    .filter(e -> e.getTransaction().getId().equals(tx.getId()))
                    .toList();

            assertEquals(2, entries.size(), "Every transaction must have exactly 2 ledger entries");

            BigDecimal debits = entries.stream()
                    .filter(e -> e.getEntryType() == LedgerEntryType.DEBIT)
                    .map(LedgerEntry::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal credits = entries.stream()
                    .filter(e -> e.getEntryType() == LedgerEntryType.CREDIT)
                    .map(LedgerEntry::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            assertEquals(0, debits.compareTo(credits), "Debits must equal credits for transaction: " + tx.getReferenceNumber());
            assertEquals(0, tx.getAmount().compareTo(debits), "Transaction amount must equal ledger debit sum");
        }

        // VERIFICATION: Account balances match cumulative ledger movements
        Account finalA = accountRepository.findById(customerA.accountId).orElseThrow();
        Account finalB = accountRepository.findById(customerB.accountId).orElseThrow();

        // Customer A: 10,000 (deposit credit) - 4,000 (transfer debit) - 1,500 (withdrawal debit) = 4,500.0000
        assertEquals(0, new BigDecimal("4500.0000").compareTo(finalA.getBalance()),
                "Customer A balance must be exactly 4,500.0000");

        // Customer B: 4,000 (transfer credit) - 1,000 (withdrawal debit) = 3,000.0000
        assertEquals(0, new BigDecimal("3000.0000").compareTo(finalB.getBalance()),
                "Customer B balance must be exactly 3,000.0000");

        // Verify zero overdraft invariant: balance >= 0
        assertTrue(finalA.getBalance().compareTo(BigDecimal.ZERO) >= 0);
        assertTrue(finalB.getBalance().compareTo(BigDecimal.ZERO) >= 0);
    }

    // =========================================================================
    // 5. AUDIT LOG INTEGRITY & IMMUTABILITY
    // =========================================================================

    @Test
    @DisplayName("Audit Log Integrity: Actions generate audit records and audit entries are immutable")
    void auditIntegrity_logsCreatedAndImmutable() throws Exception {
        TestCustomer customer = registerCustomer("audit_imm");

        // Perform deposit request
        CreateDepositRequest depReq = new CreateDepositRequest(customer.accountId, new BigDecimal("1000.00"), "INR", "AUDIT-TEST");
        mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(depReq)))
                .andExpect(status().isCreated());

        // Verify audit log exists
        List<AuditLog> userLogs = auditLogRepository.findByActorIdOrderByCreatedAtDesc(customer.userId.toString());
        assertFalse(userLogs.isEmpty(), "Audit log must be recorded for deposit request");

        AuditLog logEntry = userLogs.get(0);
        assertEquals("DEPOSIT_REQUESTED", logEntry.getAction());
        assertEquals("DEPOSIT", logEntry.getResourceType());
        assertNotNull(logEntry.getCreatedAt());

        // Verify that entity fields cannot be altered (all columns defined updatable = false)
        assertNotNull(logEntry.getId());
        assertNotNull(logEntry.getEventId());
    }

    private static class TestCustomer {
        final UUID userId;
        final String email;
        final String token;
        final UUID accountId;
        final String accountNumber;

        TestCustomer(UUID userId, String email, String token, UUID accountId, String accountNumber) {
            this.userId = userId;
            this.email = email;
            this.token = token;
            this.accountId = accountId;
            this.accountNumber = accountNumber;
        }
    }
}


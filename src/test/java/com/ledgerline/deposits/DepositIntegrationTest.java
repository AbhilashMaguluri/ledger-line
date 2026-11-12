package com.ledgerline.deposits;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.auth.dto.RegisterRequest;
import com.ledgerline.deposits.dto.CreateDepositRequest;
import com.ledgerline.deposits.dto.ReviewDepositRequest;
import com.ledgerline.deposits.entity.Deposit;
import com.ledgerline.deposits.enums.DepositStatus;
import com.ledgerline.deposits.repository.DepositRepository;
import com.ledgerline.ledger.entity.LedgerEntry;
import com.ledgerline.ledger.enums.LedgerEntryType;
import com.ledgerline.ledger.repository.LedgerEntryRepository;
import com.ledgerline.security.JwtTokenProvider;
import com.ledgerline.transactions.entity.FinancialTransaction;
import com.ledgerline.transactions.enums.TransactionStatus;
import com.ledgerline.transactions.enums.TransactionType;
import com.ledgerline.transactions.repository.FinancialTransactionRepository;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import com.ledgerline.users.repository.UserRepository;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class DepositIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private DepositRepository depositRepository;

    @Autowired
    private FinancialTransactionRepository transactionRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private User adminUser;
    private String adminToken;

    @BeforeEach
    void setUp() {
        String adminEmail = "admin_dep_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        adminUser = new User(
                UUID.randomUUID(),
                adminEmail,
                passwordEncoder.encode("AdminPass123!"),
                "Deposit Admin",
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

    @Test
    @DisplayName("Authenticated customer successfully submits deposit request with PENDING status")
    void customerSubmitDeposit_success() throws Exception {
        TestCustomer customer = registerCustomer("dep1");

        CreateDepositRequest request = new CreateDepositRequest(customer.accountId, new BigDecimal("1500.00"), "INR", "UPI-112233");

        mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.amount").value(1500.0))
                .andExpect(jsonPath("$.data.currency").value("INR"))
                .andExpect(jsonPath("$.data.accountId").value(customer.accountId.toString()))
                .andExpect(jsonPath("$.data.externalReference").value("UPI-112233"));
    }

    @Test
    @DisplayName("Deposit submission with non-positive amount is rejected with 400 Bad Request")
    void customerSubmitDeposit_invalidAmount_rejected() throws Exception {
        TestCustomer customer = registerCustomer("dep_invalid");

        CreateDepositRequest zeroRequest = new CreateDepositRequest(customer.accountId, BigDecimal.ZERO, "INR", null);

        mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(zeroRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("Customer cannot submit deposit to an account they do not own (403 Forbidden)")
    void customerSubmitDeposit_crossAccountOwnership_forbidden() throws Exception {
        TestCustomer customerA = registerCustomer("dep_owner_a");
        TestCustomer customerB = registerCustomer("dep_owner_b");

        CreateDepositRequest request = new CreateDepositRequest(customerB.accountId, new BigDecimal("500.00"), "INR", null);

        mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customerA.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("Customer can view their own deposits")
    void customerGetMyDeposits_success() throws Exception {
        TestCustomer customer = registerCustomer("dep_history");

        CreateDepositRequest request = new CreateDepositRequest(customer.accountId, new BigDecimal("750.00"), "INR", "DEP-A");
        mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/deposits/my-deposits")
                        .header("Authorization", "Bearer " + customer.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].amount").value(750.0));
    }

    @Test
    @DisplayName("Customer cannot view another customer's deposit request by ID (403 Forbidden)")
    void customerGetDepositById_crossCustomer_forbidden() throws Exception {
        TestCustomer customerA = registerCustomer("dep_view_a");
        TestCustomer customerB = registerCustomer("dep_view_b");

        CreateDepositRequest request = new CreateDepositRequest(customerB.accountId, new BigDecimal("2000.00"), "INR", null);
        MvcResult submitResult = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customerB.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        String depositId = objectMapper.readTree(submitResult.getResponse().getContentAsString()).path("data").path("id").asText();

        // Customer A tries to view Customer B's deposit
        mockMvc.perform(get("/api/deposits/" + depositId)
                        .header("Authorization", "Bearer " + customerA.token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("Customer cannot approve deposits (403 Forbidden)")
    void customerApproveDeposit_forbidden() throws Exception {
        TestCustomer customer = registerCustomer("dep_cust_appr");

        CreateDepositRequest request = new CreateDepositRequest(customer.accountId, new BigDecimal("1000.00"), "INR", null);
        MvcResult submitResult = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        String depositId = objectMapper.readTree(submitResult.getResponse().getContentAsString()).path("data").path("id").asText();

        // Customer attempts to call admin approve endpoint
        mockMvc.perform(post("/api/admin/deposits/" + depositId + "/approve")
                        .header("Authorization", "Bearer " + customer.token))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Administrator can view pending deposits")
    void adminGetPendingDeposits_success() throws Exception {
        TestCustomer customer = registerCustomer("dep_admin_view");

        CreateDepositRequest request = new CreateDepositRequest(customer.accountId, new BigDecimal("350.00"), "INR", null);
        mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/admin/deposits/pending")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @DisplayName("Admin approval credits customer account, creates financial transaction, and balanced double-entry ledger entries")
    void adminApproveDeposit_creditsAccount_andCreatesBalancedLedger() throws Exception {
        TestCustomer customer = registerCustomer("dep_approval_test");

        BigDecimal depositAmount = new BigDecimal("4500.00");
        CreateDepositRequest request = new CreateDepositRequest(customer.accountId, depositAmount, "INR", "UTR-9999");
        MvcResult submitResult = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID depositId = UUID.fromString(objectMapper.readTree(submitResult.getResponse().getContentAsString()).path("data").path("id").asText());

        // Admin approves deposit
        mockMvc.perform(post("/api/admin/deposits/" + depositId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.reviewedByUserId").value(adminUser.getId().toString()))
                .andExpect(jsonPath("$.data.transactionId").isNotEmpty());

        // Verify destination account balance in database
        Account updatedAccount = accountRepository.findById(customer.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("4500.0000").compareTo(updatedAccount.getBalance()));

        // Verify deposit record in database
        Deposit updatedDeposit = depositRepository.findById(depositId).orElseThrow();
        assertEquals(DepositStatus.APPROVED, updatedDeposit.getStatus());
        assertNotNull(updatedDeposit.getTransaction());

        // Verify FinancialTransaction
        UUID txId = updatedDeposit.getTransaction().getId();
        assertNotNull(txId);
        FinancialTransaction tx = transactionRepository.findById(txId).orElseThrow();
        assertEquals(TransactionType.DEPOSIT, tx.getTransactionType());
        assertEquals(TransactionStatus.COMPLETED, tx.getStatus());
        assertEquals(0, new BigDecimal("4500.0000").compareTo(tx.getAmount()));

        Account sourceAccount = accountRepository.findById(tx.getSourceAccount().getId()).orElseThrow();
        Account destinationAccount = accountRepository.findById(tx.getDestinationAccount().getId()).orElseThrow();
        assertEquals("SYSTEM_SETTLEMENT", sourceAccount.getAccountNumber());
        assertEquals(customer.accountNumber, destinationAccount.getAccountNumber());

        // Verify double-entry ledger entries
        List<LedgerEntry> entries = ledgerEntryRepository.findByTransactionId(tx.getId());
        assertEquals(2, entries.size(), "Must have exactly 2 balanced ledger entries");

        LedgerEntry debitEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.DEBIT).findFirst().orElseThrow();
        LedgerEntry creditEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.CREDIT).findFirst().orElseThrow();

        Account debitAccount = accountRepository.findById(debitEntry.getAccount().getId()).orElseThrow();
        Account creditAccount = accountRepository.findById(creditEntry.getAccount().getId()).orElseThrow();

        assertEquals("SYSTEM_SETTLEMENT", debitAccount.getAccountNumber(), "Debit must be against SYSTEM_SETTLEMENT");
        assertEquals(customer.accountNumber, creditAccount.getAccountNumber(), "Credit must be against customer account");
        assertEquals(0, new BigDecimal("4500.0000").compareTo(debitEntry.getAmount()));
        assertEquals(0, new BigDecimal("4500.0000").compareTo(creditEntry.getAmount()));
        assertEquals(0, debitEntry.getAmount().compareTo(creditEntry.getAmount()), "Total Debits must equal Total Credits");
    }

    @Test
    @DisplayName("Admin rejection updates status to REJECTED without modifying balances or creating ledger entries")
    void adminRejectDeposit_noFinancialChanges() throws Exception {
        TestCustomer customer = registerCustomer("dep_rejection_test");

        CreateDepositRequest request = new CreateDepositRequest(customer.accountId, new BigDecimal("8000.00"), "INR", "UTR-REJ");
        MvcResult submitResult = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID depositId = UUID.fromString(objectMapper.readTree(submitResult.getResponse().getContentAsString()).path("data").path("id").asText());

        // Admin rejects deposit
        ReviewDepositRequest reviewRequest = new ReviewDepositRequest("Invalid deposit slip provided");
        mockMvc.perform(post("/api/admin/deposits/" + depositId + "/reject")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reviewRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.rejectionReason").value("Invalid deposit slip provided"));

        // Verify account balance did NOT change
        Account account = accountRepository.findById(customer.accountId).orElseThrow();
        assertEquals(0, BigDecimal.ZERO.compareTo(account.getBalance()));

        // Verify deposit record in database
        Deposit updatedDeposit = depositRepository.findById(depositId).orElseThrow();
        assertEquals(DepositStatus.REJECTED, updatedDeposit.getStatus());
        assertNull(updatedDeposit.getTransaction(), "Rejected deposit must not have an associated transaction");

        // Verify no ledger entries were created for this deposit
        assertEquals(0, ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(customer.accountId).size());
    }

    @Test
    @DisplayName("Targeted Safety Test: Two administrators approving the same deposit concurrently cannot cause duplicate credits or duplicate ledger entries")
    void concurrentDepositApproval_onlyOneSucceeds_andBalanceCreditedOnce() throws Exception {
        TestCustomer customer = registerCustomer("dep_concurrency");

        BigDecimal depositAmount = new BigDecimal("3000.00");
        CreateDepositRequest request = new CreateDepositRequest(customer.accountId, depositAmount, "INR", "UTR-CONC");
        MvcResult submitResult = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID depositId = UUID.fromString(objectMapper.readTree(submitResult.getResponse().getContentAsString()).path("data").path("id").asText());

        // Create Admin B
        String adminBEmail = "admin_b_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        User adminB = new User(UUID.randomUUID(), adminBEmail, passwordEncoder.encode("AdminPass123!"), "Admin B", UserRole.ROLE_ADMIN, UserStatus.ACTIVE);
        userRepository.save(adminB);
        String adminBToken = tokenProvider.generateToken(adminB.getId(), adminB.getEmail(), adminB.getRole().name());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        Future<?> future1 = executor.submit(() -> {
            try {
                readyLatch.countDown();
                startLatch.await();
                MvcResult res = mockMvc.perform(post("/api/admin/deposits/" + depositId + "/approve")
                                .header("Authorization", "Bearer " + adminToken))
                        .andReturn();
                if (res.getResponse().getStatus() == 200) {
                    successCount.incrementAndGet();
                } else {
                    failureCount.incrementAndGet();
                }
            } catch (Exception e) {
                failureCount.incrementAndGet();
            }
        });

        Future<?> future2 = executor.submit(() -> {
            try {
                readyLatch.countDown();
                startLatch.await();
                MvcResult res = mockMvc.perform(post("/api/admin/deposits/" + depositId + "/approve")
                                .header("Authorization", "Bearer " + adminBToken))
                        .andReturn();
                if (res.getResponse().getStatus() == 200) {
                    successCount.incrementAndGet();
                } else {
                    failureCount.incrementAndGet();
                }
            } catch (Exception e) {
                failureCount.incrementAndGet();
            }
        });

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();

        future1.get(10, TimeUnit.SECONDS);
        future2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        // Exactly one approval succeeds, the other fails
        assertEquals(1, successCount.get(), "Exactly one approval must succeed");
        assertEquals(1, failureCount.get(), "The concurrent approval attempt must be rejected");

        // Verify account balance in database is credited exactly ONCE
        Account account = accountRepository.findById(customer.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("3000.0000").compareTo(account.getBalance()),
                "Balance must be credited exactly once (3000.0000), not duplicated");

        // Verify exactly 2 ledger entries (1 DEBIT, 1 CREDIT) exist for this deposit's transaction
        Deposit deposit = depositRepository.findById(depositId).orElseThrow();
        assertEquals(DepositStatus.APPROVED, deposit.getStatus());
        assertNotNull(deposit.getTransaction());
        List<LedgerEntry> entries = ledgerEntryRepository.findByTransactionId(deposit.getTransaction().getId());
        assertEquals(2, entries.size(), "Must have exactly 2 balanced ledger entries, no duplicate entries");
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


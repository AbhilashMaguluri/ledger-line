package com.ledgerline.withdrawals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.auth.dto.RegisterRequest;
import com.ledgerline.deposits.dto.CreateDepositRequest;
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
import com.ledgerline.withdrawals.dto.CreateWithdrawalRequest;
import com.ledgerline.withdrawals.entity.Withdrawal;
import com.ledgerline.withdrawals.enums.WithdrawalStatus;
import com.ledgerline.withdrawals.repository.WithdrawalRepository;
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
class WithdrawalIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private WithdrawalRepository withdrawalRepository;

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
        String adminEmail = "admin_wth_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        adminUser = new User(
                UUID.randomUUID(),
                adminEmail,
                passwordEncoder.encode("AdminPass123!"),
                "Withdrawal Admin",
                UserRole.ROLE_ADMIN,
                UserStatus.ACTIVE
        );
        userRepository.save(adminUser);
        adminToken = tokenProvider.generateToken(adminUser.getId(), adminUser.getEmail(), adminUser.getRole().name());
    }

    private TestCustomer registerAndFundCustomer(String namePrefix, BigDecimal initialDeposit) throws Exception {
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

        if (initialDeposit != null && initialDeposit.compareTo(BigDecimal.ZERO) > 0) {
            // Submit and approve deposit to fund account
            CreateDepositRequest depReq = new CreateDepositRequest(accountId, initialDeposit, "INR", "INIT-FUND");
            MvcResult depRes = mockMvc.perform(post("/api/deposits")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(depReq)))
                    .andExpect(status().isCreated())
                    .andReturn();

            String depId = objectMapper.readTree(depRes.getResponse().getContentAsString()).path("data").path("id").asText();

            mockMvc.perform(post("/api/admin/deposits/" + depId + "/approve")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
        }

        return new TestCustomer(userId, email, token, accountId, accountNumber);
    }

    @Test
    @DisplayName("Instant withdrawal successfully debits account, creates transaction, and posts balanced ledger entries")
    void executeWithdrawal_success() throws Exception {
        TestCustomer customer = registerAndFundCustomer("wth_succ", new BigDecimal("10000.00"));

        CreateWithdrawalRequest request = new CreateWithdrawalRequest(customer.accountId, new BigDecimal("4000.00"), "INR");

        MvcResult result = mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.amount").value(4000.0))
                .andExpect(jsonPath("$.data.currency").value("INR"))
                .andExpect(jsonPath("$.data.accountId").value(customer.accountId.toString()))
                .andExpect(jsonPath("$.data.transactionId").isNotEmpty())
                .andReturn();

        UUID withdrawalId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText());

        // Verify account balance in database reduced to 6000.0000
        Account updatedAccount = accountRepository.findById(customer.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("6000.0000").compareTo(updatedAccount.getBalance()));

        // Verify withdrawal record
        Withdrawal withdrawal = withdrawalRepository.findById(withdrawalId).orElseThrow();
        assertEquals(WithdrawalStatus.COMPLETED, withdrawal.getStatus());

        // Verify transaction
        UUID txId = withdrawal.getTransaction().getId();
        FinancialTransaction tx = transactionRepository.findById(txId).orElseThrow();
        assertEquals(TransactionType.WITHDRAWAL, tx.getTransactionType());
        assertEquals(TransactionStatus.COMPLETED, tx.getStatus());
        assertEquals(0, new BigDecimal("4000.0000").compareTo(tx.getAmount()));
        Account sourceAcc = accountRepository.findById(tx.getSourceAccount().getId()).orElseThrow();
        Account destAcc = accountRepository.findById(tx.getDestinationAccount().getId()).orElseThrow();
        assertEquals(customer.accountNumber, sourceAcc.getAccountNumber());
        assertEquals("SYSTEM_SETTLEMENT", destAcc.getAccountNumber());

        // Verify balanced double-entry ledger entries
        List<LedgerEntry> entries = ledgerEntryRepository.findByTransactionId(tx.getId());
        assertEquals(2, entries.size(), "Must have exactly 2 balanced ledger entries");

        LedgerEntry debitEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.DEBIT).findFirst().orElseThrow();
        LedgerEntry creditEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.CREDIT).findFirst().orElseThrow();

        Account debitAcc = accountRepository.findById(debitEntry.getAccount().getId()).orElseThrow();
        Account creditAcc = accountRepository.findById(creditEntry.getAccount().getId()).orElseThrow();

        assertEquals(customer.accountNumber, debitAcc.getAccountNumber(), "Debit must be against customer account");
        assertEquals("SYSTEM_SETTLEMENT", creditAcc.getAccountNumber(), "Credit must be against SYSTEM_SETTLEMENT");
        assertEquals(0, new BigDecimal("4000.0000").compareTo(debitEntry.getAmount()));
        assertEquals(0, new BigDecimal("4000.0000").compareTo(creditEntry.getAmount()));
        assertEquals(0, debitEntry.getAmount().compareTo(creditEntry.getAmount()), "Total Debits must equal Total Credits");
    }

    @Test
    @DisplayName("Withdrawal fails when available balance is insufficient (400 Bad Request)")
    void executeWithdrawal_insufficientFunds_rejected() throws Exception {
        TestCustomer customer = registerAndFundCustomer("wth_insufficient", new BigDecimal("1000.00"));

        CreateWithdrawalRequest request = new CreateWithdrawalRequest(customer.accountId, new BigDecimal("2500.00"), "INR");

        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Insufficient funds")));

        // Verify balance was unchanged
        Account account = accountRepository.findById(customer.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("1000.0000").compareTo(account.getBalance()));

        // Verify no withdrawal records created
        assertEquals(0, withdrawalRepository.findByAccountIdOrderByCreatedAtDesc(customer.accountId).size());
    }

    @Test
    @DisplayName("Withdrawal with non-positive amount is rejected with 400 Bad Request")
    void executeWithdrawal_nonPositiveAmount_rejected() throws Exception {
        TestCustomer customer = registerAndFundCustomer("wth_zero", new BigDecimal("5000.00"));

        CreateWithdrawalRequest zeroReq = new CreateWithdrawalRequest(customer.accountId, BigDecimal.ZERO, "INR");
        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(zeroReq)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Customer cannot withdraw from another customer's account (403 Forbidden)")
    void executeWithdrawal_crossAccountAccess_forbidden() throws Exception {
        TestCustomer customerA = registerAndFundCustomer("wth_cross_a", new BigDecimal("5000.00"));
        TestCustomer customerB = registerAndFundCustomer("wth_cross_b", new BigDecimal("5000.00"));

        CreateWithdrawalRequest request = new CreateWithdrawalRequest(customerB.accountId, new BigDecimal("1000.00"), "INR");

        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customerA.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("Customer can view their own withdrawal history and individual details")
    void customerGetWithdrawals_success() throws Exception {
        TestCustomer customer = registerAndFundCustomer("wth_history", new BigDecimal("8000.00"));

        CreateWithdrawalRequest req = new CreateWithdrawalRequest(customer.accountId, new BigDecimal("2000.00"), "INR");
        MvcResult wthResult = mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();

        String withdrawalId = objectMapper.readTree(wthResult.getResponse().getContentAsString()).path("data").path("id").asText();

        // Get my withdrawals list
        mockMvc.perform(get("/api/withdrawals/my-withdrawals")
                        .header("Authorization", "Bearer " + customer.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].amount").value(2000.0));

        // Get single withdrawal by ID
        mockMvc.perform(get("/api/withdrawals/" + withdrawalId)
                        .header("Authorization", "Bearer " + customer.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(withdrawalId));
    }

    @Test
    @DisplayName("Customer cannot view another customer's withdrawal by ID (403 Forbidden)")
    void customerGetWithdrawalById_crossCustomer_forbidden() throws Exception {
        TestCustomer customerA = registerAndFundCustomer("wth_sec_a", new BigDecimal("5000.00"));
        TestCustomer customerB = registerAndFundCustomer("wth_sec_b", new BigDecimal("5000.00"));

        CreateWithdrawalRequest req = new CreateWithdrawalRequest(customerB.accountId, new BigDecimal("1000.00"), "INR");
        MvcResult wthResult = mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customerB.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();

        String withdrawalId = objectMapper.readTree(wthResult.getResponse().getContentAsString()).path("data").path("id").asText();

        mockMvc.perform(get("/api/withdrawals/" + withdrawalId)
                        .header("Authorization", "Bearer " + customerA.token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("Concurrency & Overdraft Prevention: Two simultaneous withdrawals exceeding balance permit only one to succeed")
    void concurrentWithdrawals_preservesNonNegativeBalance() throws Exception {
        // Customer has 5,000.00 INR
        TestCustomer customer = registerAndFundCustomer("wth_conc", new BigDecimal("5000.00"));

        // Both threads attempt to withdraw 4,000.00 INR simultaneously
        CreateWithdrawalRequest req = new CreateWithdrawalRequest(customer.accountId, new BigDecimal("4000.00"), "INR");
        String requestJson = objectMapper.writeValueAsString(req);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        Runnable withdrawalTask = () -> {
            try {
                readyLatch.countDown();
                startLatch.await();
                MvcResult res = mockMvc.perform(post("/api/withdrawals")
                                .header("Authorization", "Bearer " + customer.token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(requestJson))
                        .andReturn();

                if (res.getResponse().getStatus() == 201) {
                    successCount.incrementAndGet();
                } else {
                    failureCount.incrementAndGet();
                }
            } catch (Exception e) {
                failureCount.incrementAndGet();
            }
        };

        Future<?> future1 = executor.submit(withdrawalTask);
        Future<?> future2 = executor.submit(withdrawalTask);

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();

        future1.get(10, TimeUnit.SECONDS);
        future2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        // Exactly one withdrawal succeeded and one failed
        assertEquals(1, successCount.get(), "Exactly one withdrawal must succeed");
        assertEquals(1, failureCount.get(), "The concurrent withdrawal must fail due to insufficient funds");

        // Verify account balance in database is exactly 1000.0000 (never negative)
        Account account = accountRepository.findById(customer.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("1000.0000").compareTo(account.getBalance()),
                "Balance must be exactly 1000.0000 (5000 - 4000); overdraft strictly prevented");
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


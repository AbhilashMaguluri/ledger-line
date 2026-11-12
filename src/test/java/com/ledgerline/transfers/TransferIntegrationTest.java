package com.ledgerline.transfers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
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
import com.ledgerline.transfers.dto.CreateTransferRequest;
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
class TransferIntegrationTest {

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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private User adminUser;
    private String adminToken;

    @BeforeEach
    void setUp() {
        String adminEmail = "admin_trf_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        adminUser = new User(
                UUID.randomUUID(),
                adminEmail,
                passwordEncoder.encode("AdminPass123!"),
                "Transfer Admin",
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
    @DisplayName("Internal transfer successfully debits sender, credits recipient, and creates balanced double-entry ledger records")
    void executeTransfer_success() throws Exception {
        TestCustomer sender = registerAndFundCustomer("trf_s", new BigDecimal("5000.00"));
        TestCustomer recipient = registerAndFundCustomer("trf_r", BigDecimal.ZERO);

        CreateTransferRequest request = new CreateTransferRequest(
                sender.accountId,
                recipient.accountId,
                new BigDecimal("2000.00"),
                "INR",
                "Payment for services"
        );

        MvcResult result = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.amount").value(2000.0))
                .andExpect(jsonPath("$.data.currency").value("INR"))
                .andExpect(jsonPath("$.data.sourceAccountId").value(sender.accountId.toString()))
                .andExpect(jsonPath("$.data.destinationAccountId").value(recipient.accountId.toString()))
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asText());

        // Verify balances in database
        Account updatedSender = accountRepository.findById(sender.accountId).orElseThrow();
        Account updatedRecipient = accountRepository.findById(recipient.accountId).orElseThrow();

        assertEquals(0, new BigDecimal("3000.0000").compareTo(updatedSender.getBalance()), "Sender balance must be 3000.0000");
        assertEquals(0, new BigDecimal("2000.0000").compareTo(updatedRecipient.getBalance()), "Recipient balance must be 2000.0000");

        // Verify transaction
        FinancialTransaction tx = transactionRepository.findById(txId).orElseThrow();
        assertEquals(TransactionType.TRANSFER, tx.getTransactionType());
        assertEquals(TransactionStatus.COMPLETED, tx.getStatus());

        // Verify balanced double-entry ledger entries
        List<LedgerEntry> entries = ledgerEntryRepository.findAll().stream()
                .filter(e -> e.getTransaction().getId().equals(txId))
                .toList();

        assertEquals(2, entries.size(), "Must create exactly two ledger entries");

        LedgerEntry debitEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.DEBIT).findFirst().orElseThrow();
        LedgerEntry creditEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.CREDIT).findFirst().orElseThrow();

        assertEquals(sender.accountId, debitEntry.getAccount().getId(), "Debit must be against sender account");
        assertEquals(recipient.accountId, creditEntry.getAccount().getId(), "Credit must be against recipient account");
        assertEquals(0, new BigDecimal("2000.0000").compareTo(debitEntry.getAmount()));
        assertEquals(0, new BigDecimal("2000.0000").compareTo(creditEntry.getAmount()));
    }

    @Test
    @DisplayName("Internal transfer specifying destination by account number")
    void executeTransfer_byAccountNumber_success() throws Exception {
        TestCustomer sender = registerAndFundCustomer("trf_s_num", new BigDecimal("4000.00"));
        TestCustomer recipient = registerAndFundCustomer("trf_r_num", BigDecimal.ZERO);

        CreateTransferRequest request = new CreateTransferRequest(
                sender.accountId,
                recipient.accountNumber,
                new BigDecimal("1500.00"),
                "INR",
                "Split bill"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.amount").value(1500.0));

        Account updatedSender = accountRepository.findById(sender.accountId).orElseThrow();
        Account updatedRecipient = accountRepository.findById(recipient.accountId).orElseThrow();

        assertEquals(0, new BigDecimal("2500.0000").compareTo(updatedSender.getBalance()));
        assertEquals(0, new BigDecimal("1500.0000").compareTo(updatedRecipient.getBalance()));
    }

    @Test
    @DisplayName("Transfer fails with HTTP 400 when sender balance is insufficient")
    void executeTransfer_insufficientFunds_rejectedWithBadRequest() throws Exception {
        TestCustomer sender = registerAndFundCustomer("trf_ins_s", new BigDecimal("1000.00"));
        TestCustomer recipient = registerAndFundCustomer("trf_ins_r", BigDecimal.ZERO);

        CreateTransferRequest request = new CreateTransferRequest(
                sender.accountId,
                recipient.accountId,
                new BigDecimal("2500.00"),
                "INR",
                "Exceeds available balance"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Insufficient funds")));

        // Verify balances unchanged
        Account senderAcc = accountRepository.findById(sender.accountId).orElseThrow();
        Account recipientAcc = accountRepository.findById(recipient.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("1000.0000").compareTo(senderAcc.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(recipientAcc.getBalance()));
    }

    @Test
    @DisplayName("Transfer to the same account is rejected with HTTP 400")
    void executeTransfer_sameAccount_rejectedWithBadRequest() throws Exception {
        TestCustomer customer = registerAndFundCustomer("trf_same", new BigDecimal("3000.00"));

        CreateTransferRequest request = new CreateTransferRequest(
                customer.accountId,
                customer.accountId,
                new BigDecimal("500.00"),
                "INR",
                "Transfer to self account"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Cannot transfer funds to the same account"));
    }

    @Test
    @DisplayName("Transfer from account owned by another customer is rejected with HTTP 403 Forbidden")
    void executeTransfer_nonOwnedSourceAccount_rejectedWithForbidden() throws Exception {
        TestCustomer customerA = registerAndFundCustomer("trf_own_a", new BigDecimal("5000.00"));
        TestCustomer customerB = registerAndFundCustomer("trf_own_b", BigDecimal.ZERO);

        // Customer B tries to transfer using Customer A's account as source
        CreateTransferRequest request = new CreateTransferRequest(
                customerA.accountId,
                customerB.accountId,
                new BigDecimal("1000.00"),
                "INR",
                "Unauthorized pull"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + customerB.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("You do not have ownership")));
    }

    @Test
    @DisplayName("Transfer with zero or negative amount is rejected with HTTP 400")
    void executeTransfer_invalidAmount_rejectedWithBadRequest() throws Exception {
        TestCustomer sender = registerAndFundCustomer("trf_inv_s", new BigDecimal("1000.00"));
        TestCustomer recipient = registerAndFundCustomer("trf_inv_r", BigDecimal.ZERO);

        CreateTransferRequest zeroReq = new CreateTransferRequest(
                sender.accountId,
                recipient.accountId,
                BigDecimal.ZERO,
                "INR",
                "Zero amount"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(zeroReq)))
                .andExpect(status().isBadRequest());

        CreateTransferRequest negReq = new CreateTransferRequest(
                sender.accountId,
                recipient.accountId,
                new BigDecimal("-50.00"),
                "INR",
                "Negative amount"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(negReq)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Transfer to non-active destination account is rejected with HTTP 400")
    void executeTransfer_nonActiveDestinationAccount_rejectedWithBadRequest() throws Exception {
        TestCustomer sender = registerAndFundCustomer("trf_fro_s", new BigDecimal("2000.00"));
        TestCustomer recipient = registerAndFundCustomer("trf_fro_r", BigDecimal.ZERO);

        // Freeze recipient account
        Account recipientAcc = accountRepository.findById(recipient.accountId).orElseThrow();
        recipientAcc.setStatus(AccountStatus.FROZEN);
        accountRepository.save(recipientAcc);

        CreateTransferRequest request = new CreateTransferRequest(
                sender.accountId,
                recipient.accountId,
                new BigDecimal("500.00"),
                "INR",
                "Frozen transfer"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("non-active destination account")));
    }

    @Test
    @DisplayName("Idempotency: Repeated request with identical key and payload returns cached response without transferring funds twice")
    void idempotency_duplicateRequest_returnsCachedResponseWithoutMovingFundsTwice() throws Exception {
        TestCustomer sender = registerAndFundCustomer("trf_idem_s", new BigDecimal("5000.00"));
        TestCustomer recipient = registerAndFundCustomer("trf_idem_r", BigDecimal.ZERO);

        String idempotencyKey = "key-" + UUID.randomUUID();

        CreateTransferRequest request = new CreateTransferRequest(
                sender.accountId,
                recipient.accountId,
                new BigDecimal("1200.00"),
                "INR",
                "Idempotent transfer test"
        );

        // First attempt
        MvcResult firstRes = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        JsonNode firstData = objectMapper.readTree(firstRes.getResponse().getContentAsString()).path("data");
        String firstTxId = firstData.path("id").asText();
        String firstRef = firstData.path("referenceNumber").asText();

        // Verify balance after first transfer: Sender 3800, Recipient 1200
        Account senderAcc = accountRepository.findById(sender.accountId).orElseThrow();
        Account recipientAcc = accountRepository.findById(recipient.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("3800.0000").compareTo(senderAcc.getBalance()));
        assertEquals(0, new BigDecimal("1200.0000").compareTo(recipientAcc.getBalance()));

        // Second attempt with EXACT same Idempotency-Key and payload
        MvcResult secondRes = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        JsonNode secondData = objectMapper.readTree(secondRes.getResponse().getContentAsString()).path("data");
        String secondTxId = secondData.path("id").asText();
        String secondRef = secondData.path("referenceNumber").asText();

        // Must return identical transaction ID and reference number
        assertEquals(firstTxId, secondTxId);
        assertEquals(firstRef, secondRef);

        // Verify balances were NOT debited a second time!
        senderAcc = accountRepository.findById(sender.accountId).orElseThrow();
        recipientAcc = accountRepository.findById(recipient.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("3800.0000").compareTo(senderAcc.getBalance()), "Sender balance must remain 3800.0000 (not 2600)");
        assertEquals(0, new BigDecimal("1200.0000").compareTo(recipientAcc.getBalance()), "Recipient balance must remain 1200.0000 (not 2400)");
    }

    @Test
    @DisplayName("Idempotency: Reusing an idempotency key with a different payload is rejected with HTTP 422 Unprocessable Entity")
    void idempotency_sameKeyDifferentPayload_rejectedWithUnprocessableEntity() throws Exception {
        TestCustomer sender = registerAndFundCustomer("trf_diff_s", new BigDecimal("5000.00"));
        TestCustomer recipient = registerAndFundCustomer("trf_diff_r", BigDecimal.ZERO);

        String idempotencyKey = "key-mismatch-" + UUID.randomUUID();

        CreateTransferRequest request1 = new CreateTransferRequest(
                sender.accountId,
                recipient.accountId,
                new BigDecimal("1000.00"),
                "INR",
                "First transfer"
        );

        // First transfer succeeds
        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request1)))
                .andExpect(status().isCreated());

        // Second transfer attempts to reuse the same key with DIFFERENT amount (2000.00)
        CreateTransferRequest request2 = new CreateTransferRequest(
                sender.accountId,
                recipient.accountId,
                new BigDecimal("2000.00"),
                "INR",
                "Tampered transfer"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request2)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Idempotency key reused with different request payload"));
    }

    @Test
    @DisplayName("Customer can view their own transfers and is forbidden from viewing other customers' transfers")
    void getMyTransfers_and_crossCustomerIsolation() throws Exception {
        TestCustomer customerA = registerAndFundCustomer("trf_iso_a", new BigDecimal("3000.00"));
        TestCustomer customerB = registerAndFundCustomer("trf_iso_b", BigDecimal.ZERO);
        TestCustomer customerC = registerAndFundCustomer("trf_iso_c", new BigDecimal("3000.00"));

        CreateTransferRequest reqAtoB = new CreateTransferRequest(customerA.accountId, customerB.accountId, new BigDecimal("500.00"), "INR", "A to B");
        MvcResult resAtoB = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + customerA.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqAtoB)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID txAtoBId = UUID.fromString(objectMapper.readTree(resAtoB.getResponse().getContentAsString()).path("data").path("id").asText());

        // Customer A can view in my-transfers
        mockMvc.perform(get("/api/transfers/my-transfers")
                        .header("Authorization", "Bearer " + customerA.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        // Customer B can also view by ID (as recipient)
        mockMvc.perform(get("/api/transfers/" + txAtoBId)
                        .header("Authorization", "Bearer " + customerB.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(txAtoBId.toString()));

        // Customer C is blocked from viewing by ID (neither sender nor recipient) -> HTTP 403 Forbidden
        mockMvc.perform(get("/api/transfers/" + txAtoBId)
                        .header("Authorization", "Bearer " + customerC.token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("You can only view your own transfer records")));
    }

    @Test
    @DisplayName("Concurrency: Simultaneous transfers sharing sender account preserve non-negative balance and eliminate deadlocks")
    void concurrentTransfers_sharedAccount_preservesBalancesAndDeadlockFree() throws Exception {
        // Customer A has 5,000.00 INR
        TestCustomer customerA = registerAndFundCustomer("trf_conc_a", new BigDecimal("5000.00"));
        TestCustomer customerB = registerAndFundCustomer("trf_conc_b", BigDecimal.ZERO);
        TestCustomer customerC = registerAndFundCustomer("trf_conc_c", BigDecimal.ZERO);

        // Both threads attempt to transfer 4,000.00 INR from Customer A simultaneously
        CreateTransferRequest req1 = new CreateTransferRequest(customerA.accountId, customerB.accountId, new BigDecimal("4000.00"), "INR", "Conc 1");
        CreateTransferRequest req2 = new CreateTransferRequest(customerA.accountId, customerC.accountId, new BigDecimal("4000.00"), "INR", "Conc 2");

        String req1Json = objectMapper.writeValueAsString(req1);
        String req2Json = objectMapper.writeValueAsString(req2);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        Future<?> future1 = executor.submit(() -> {
            try {
                readyLatch.countDown();
                startLatch.await();
                MvcResult res = mockMvc.perform(post("/api/transfers")
                                .header("Authorization", "Bearer " + customerA.token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(req1Json))
                        .andReturn();
                if (res.getResponse().getStatus() == 201) {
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
                MvcResult res = mockMvc.perform(post("/api/transfers")
                                .header("Authorization", "Bearer " + customerA.token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(req2Json))
                        .andReturn();
                if (res.getResponse().getStatus() == 201) {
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

        // Exactly one transfer succeeds, the other fails due to insufficient funds (zero overdraft)
        assertEquals(1, successCount.get(), "Exactly one transfer must succeed");
        assertEquals(1, failureCount.get(), "The concurrent transfer must fail due to insufficient funds");

        // Verify Customer A balance is exactly 1000.0000 (5000 - 4000); never negative
        Account accountA = accountRepository.findById(customerA.accountId).orElseThrow();
        assertEquals(0, new BigDecimal("1000.0000").compareTo(accountA.getBalance()),
                "Balance must be exactly 1000.0000; overdraft strictly prevented");
    }

    @Test
    @DisplayName("Transfer to SYSTEM_SETTLEMENT account is rejected with HTTP 400 Bad Request")
    void executeTransfer_toSettlementAccount_rejectedWithBadRequest() throws Exception {
        TestCustomer sender = registerAndFundCustomer("trf_settle_s", new BigDecimal("3000.00"));
        Account settlementAcc = accountRepository.findByAccountNumber("SYSTEM_SETTLEMENT").orElseThrow();

        CreateTransferRequest request = new CreateTransferRequest(
                sender.accountId,
                settlementAcc.getId(),
                new BigDecimal("500.00"),
                "INR",
                "Direct settlement transfer attempt"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Destination account must be a valid customer account")));
    }

    @Test
    @DisplayName("Transfer to non-existent destination account is rejected with HTTP 404 Not Found")
    void executeTransfer_nonExistentDestination_rejectedWithNotFound() throws Exception {
        TestCustomer sender = registerAndFundCustomer("trf_notfound_s", new BigDecimal("2000.00"));
        UUID fakeDestinationId = UUID.randomUUID();

        CreateTransferRequest request = new CreateTransferRequest(
                sender.accountId,
                fakeDestinationId,
                new BigDecimal("500.00"),
                "INR",
                "Non-existent destination"
        );

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Destination account not found")));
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

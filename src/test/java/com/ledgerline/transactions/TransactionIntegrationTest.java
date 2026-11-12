package com.ledgerline.transactions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.auth.dto.RegisterRequest;
import com.ledgerline.deposits.dto.CreateDepositRequest;
import com.ledgerline.security.JwtTokenProvider;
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
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TransactionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private User adminUser;
    private String adminToken;

    @BeforeEach
    void setUp() {
        String adminEmail = "admin_tx_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        adminUser = new User(
                UUID.randomUUID(),
                adminEmail,
                passwordEncoder.encode("AdminPass123!"),
                "Transaction Admin",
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

    private void depositAndApprove(TestCustomer customer, BigDecimal amount) throws Exception {
        CreateDepositRequest depReq = new CreateDepositRequest(customer.accountId, amount, "INR", "INIT-DEP");
        MvcResult depRes = mockMvc.perform(post("/api/deposits")
                        .header("Authorization", "Bearer " + customer.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(depReq)))
                .andExpect(status().isCreated())
                .andReturn();

        String depId = objectMapper.readTree(depRes.getResponse().getContentAsString()).path("data").path("id").asText();

        mockMvc.perform(post("/api/admin/deposits/" + depId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Consolidated transaction history contains deposits, withdrawals, and transfers with directions and counterparties")
    void consolidatedTransactionHistory_includesDepositsWithdrawalsAndTransfers() throws Exception {
        TestCustomer customerA = registerCustomer("tx_cust_a");
        TestCustomer customerB = registerCustomer("tx_cust_b");

        // 1. Customer A deposits 5,000.00 INR (Approved)
        depositAndApprove(customerA, new BigDecimal("5000.00"));

        // 2. Customer A transfers 2,000.00 INR to Customer B
        CreateTransferRequest trfReq = new CreateTransferRequest(
                customerA.accountId, customerB.accountId, new BigDecimal("2000.00"), "INR", "Payment to B"
        );
        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + customerA.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(trfReq)))
                .andExpect(status().isCreated());

        // 3. Customer A withdraws 1,000.00 INR
        CreateWithdrawalRequest wthReq = new CreateWithdrawalRequest(customerA.accountId, new BigDecimal("1000.00"), "INR");
        mockMvc.perform(post("/api/withdrawals")
                        .header("Authorization", "Bearer " + customerA.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wthReq)))
                .andExpect(status().isCreated());

        // 4. Query Customer A's account transactions via GET /api/accounts/{id}/transactions
        MvcResult resA = mockMvc.perform(get("/api/accounts/" + customerA.accountId + "/transactions")
                        .header("Authorization", "Bearer " + customerA.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.length()").value(3))
                .andReturn();

        JsonNode txsA = objectMapper.readTree(resA.getResponse().getContentAsString()).path("data");

        // Most recent transaction: WITHDRAWAL (DEBIT 1000.00)
        assertEquals("WITHDRAWAL", txsA.get(0).path("transactionType").asText());
        assertEquals("DEBIT", txsA.get(0).path("direction").asText());
        assertEquals(1000.0, txsA.get(0).path("amount").asDouble());
        assertEquals("SYSTEM_SETTLEMENT", txsA.get(0).path("counterparty").asText());

        // Second transaction: TRANSFER (DEBIT 2000.00 to Customer B)
        assertEquals("TRANSFER", txsA.get(1).path("transactionType").asText());
        assertEquals("DEBIT", txsA.get(1).path("direction").asText());
        assertEquals(2000.0, txsA.get(1).path("amount").asDouble());
        assertEquals(customerB.accountNumber, txsA.get(1).path("counterparty").asText());

        // Third transaction: DEPOSIT (CREDIT 5000.00 from settlement)
        assertEquals("DEPOSIT", txsA.get(2).path("transactionType").asText());
        assertEquals("CREDIT", txsA.get(2).path("direction").asText());
        assertEquals(5000.0, txsA.get(2).path("amount").asDouble());
        assertEquals("SYSTEM_SETTLEMENT", txsA.get(2).path("counterparty").asText());

        // 5. Query Customer B's account transactions: should have 1 record (incoming TRANSFER)
        MvcResult resB = mockMvc.perform(get("/api/accounts/" + customerB.accountId + "/transactions")
                        .header("Authorization", "Bearer " + customerB.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andReturn();

        JsonNode txsB = objectMapper.readTree(resB.getResponse().getContentAsString()).path("data");
        assertEquals("TRANSFER", txsB.get(0).path("transactionType").asText());
        assertEquals("CREDIT", txsB.get(0).path("direction").asText());
        assertEquals(2000.0, txsB.get(0).path("amount").asDouble());
        assertEquals(customerA.accountNumber, txsB.get(0).path("counterparty").asText());
    }

    @Test
    @DisplayName("Cross-customer account transactions inspection is rejected with HTTP 403 Forbidden")
    void getAccountTransactions_crossCustomerIsolation_blockedWithForbidden() throws Exception {
        TestCustomer customerA = registerCustomer("tx_iso_a");
        TestCustomer customerB = registerCustomer("tx_iso_b");

        depositAndApprove(customerA, new BigDecimal("1000.00"));

        // Customer B tries to view Customer A's transactions
        mockMvc.perform(get("/api/accounts/" + customerA.accountId + "/transactions")
                        .header("Authorization", "Bearer " + customerB.token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(containsString("Access denied: You do not have ownership")));
    }

    @Test
    @DisplayName("Administrator can view any customer's account transaction history")
    void getAccountTransactions_adminAccess_success() throws Exception {
        TestCustomer customer = registerCustomer("tx_admin_inspect");
        depositAndApprove(customer, new BigDecimal("2500.00"));

        mockMvc.perform(get("/api/accounts/" + customer.accountId + "/transactions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].transactionType").value("DEPOSIT"));
    }

    @Test
    @DisplayName("Filter transaction history by transaction type")
    void getAccountTransactions_filterByType_success() throws Exception {
        TestCustomer customerA = registerCustomer("tx_filter_a");
        TestCustomer customerB = registerCustomer("tx_filter_b");

        depositAndApprove(customerA, new BigDecimal("5000.00"));

        CreateTransferRequest trfReq = new CreateTransferRequest(
                customerA.accountId, customerB.accountId, new BigDecimal("1000.00"), "INR", "Filter test transfer"
        );
        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + customerA.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(trfReq)))
                .andExpect(status().isCreated());

        // Filter only TRANSFER
        mockMvc.perform(get("/api/accounts/" + customerA.accountId + "/transactions?type=TRANSFER")
                        .header("Authorization", "Bearer " + customerA.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].transactionType").value("TRANSFER"));

        // Filter only DEPOSIT
        mockMvc.perform(get("/api/accounts/" + customerA.accountId + "/transactions?type=DEPOSIT")
                        .header("Authorization", "Bearer " + customerA.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].transactionType").value("DEPOSIT"));

        // Filter WITHDRAWAL (none executed yet)
        mockMvc.perform(get("/api/accounts/" + customerA.accountId + "/transactions?type=WITHDRAWAL")
                        .header("Authorization", "Bearer " + customerA.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    @DisplayName("Pagination slices transaction history deterministically")
    void getAccountTransactions_pagination_success() throws Exception {
        TestCustomer customerA = registerCustomer("tx_page_a");
        TestCustomer customerB = registerCustomer("tx_page_b");

        depositAndApprove(customerA, new BigDecimal("5000.00"));

        CreateTransferRequest trf1 = new CreateTransferRequest(customerA.accountId, customerB.accountId, new BigDecimal("500.00"), "INR", "T1");
        CreateTransferRequest trf2 = new CreateTransferRequest(customerA.accountId, customerB.accountId, new BigDecimal("600.00"), "INR", "T2");

        mockMvc.perform(post("/api/transfers").header("Authorization", "Bearer " + customerA.token).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(trf1))).andExpect(status().isCreated());
        mockMvc.perform(post("/api/transfers").header("Authorization", "Bearer " + customerA.token).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(trf2))).andExpect(status().isCreated());

        // Total 3 transactions (Deposit, T1, T2). Request page 0 with size 2
        mockMvc.perform(get("/api/accounts/" + customerA.accountId + "/transactions?page=0&size=2")
                        .header("Authorization", "Bearer " + customerA.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        // Request page 1 with size 2
        mockMvc.perform(get("/api/accounts/" + customerA.accountId + "/transactions?page=1&size=2")
                        .header("Authorization", "Bearer " + customerA.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    @DisplayName("Convenience endpoint /api/transactions/my-transactions returns authenticated customer's transactions")
    void getMyTransactions_success() throws Exception {
        TestCustomer customer = registerCustomer("tx_my_convenience");
        depositAndApprove(customer, new BigDecimal("3000.00"));

        mockMvc.perform(get("/api/transactions/my-transactions")
                        .header("Authorization", "Bearer " + customer.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].amount").value(3000.0))
                .andExpect(jsonPath("$.data[0].direction").value("CREDIT"));
    }

    @Test
    @DisplayName("Query transaction by ID allows sender, recipient, and admin, and rejects unrelated callers")
    void getTransactionById_authorizationChecks() throws Exception {
        TestCustomer sender = registerCustomer("tx_id_s");
        TestCustomer recipient = registerCustomer("tx_id_r");
        TestCustomer unrelated = registerCustomer("tx_id_other");

        depositAndApprove(sender, new BigDecimal("2000.00"));

        CreateTransferRequest trfReq = new CreateTransferRequest(
                sender.accountId, recipient.accountId, new BigDecimal("500.00"), "INR", "ID test transfer"
        );
        MvcResult trfRes = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + sender.token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(trfReq)))
                .andExpect(status().isCreated())
                .andReturn();

        String txId = objectMapper.readTree(trfRes.getResponse().getContentAsString()).path("data").path("id").asText();

        // 1. Sender access
        mockMvc.perform(get("/api/transactions/" + txId)
                        .header("Authorization", "Bearer " + sender.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(txId))
                .andExpect(jsonPath("$.data.direction").value("DEBIT"));

        // 2. Recipient access
        mockMvc.perform(get("/api/transactions/" + txId)
                        .header("Authorization", "Bearer " + recipient.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(txId))
                .andExpect(jsonPath("$.data.direction").value("CREDIT"));

        // 3. Admin access
        mockMvc.perform(get("/api/transactions/" + txId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(txId));

        // 4. Unrelated caller access -> HTTP 403 Forbidden
        mockMvc.perform(get("/api/transactions/" + txId)
                        .header("Authorization", "Bearer " + unrelated.token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(containsString("Access denied")));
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

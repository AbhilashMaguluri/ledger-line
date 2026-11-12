package com.ledgerline.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.auth.dto.LoginRequest;
import com.ledgerline.auth.dto.RegisterRequest;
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

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityIntegrationTest {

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
        String adminEmail = "integration_admin_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        adminUser = new User(
                UUID.randomUUID(),
                adminEmail,
                passwordEncoder.encode("AdminPass123!"),
                "Integration Admin",
                UserRole.ROLE_ADMIN,
                UserStatus.ACTIVE
        );
        userRepository.save(adminUser);
        adminToken = tokenProvider.generateToken(adminUser.getId(), adminUser.getEmail(), adminUser.getRole().name());
    }

    @Test
    @DisplayName("Health endpoint is publicly accessible without authentication")
    void healthCheck_publicAccess_success() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("ledgerline"));
    }

    @Test
    @DisplayName("Unauthenticated request to protected endpoint returns 401 Unauthorized")
    void protectedEndpoint_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/accounts/my-account"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Unauthorized: Authentication token is missing or invalid"));
    }

    @Test
    @DisplayName("Customer registration is public, creates active default account with zero balance, and returns JWT")
    void registerCustomer_success() throws Exception {
        String email = "alice_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        RegisterRequest request = new RegisterRequest(email, "StrongPass123!", "Alice Customer");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.user.email").value(email))
                .andExpect(jsonPath("$.data.user.role").value("ROLE_USER"))
                .andExpect(jsonPath("$.data.account.accountNumber").isNotEmpty())
                .andExpect(jsonPath("$.data.account.balance").value(0.0))
                .andExpect(jsonPath("$.data.account.currency").value("INR"))
                .andExpect(jsonPath("$.data.account.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("Customer login with valid credentials returns JWT token")
    void loginCustomer_success() throws Exception {
        String email = "bob_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        RegisterRequest regRequest = new RegisterRequest(email, "StrongPass123!", "Bob Customer");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regRequest)))
                .andExpect(status().isCreated());

        LoginRequest loginRequest = new LoginRequest(email, "StrongPass123!");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.user.email").value(email));
    }

    @Test
    @DisplayName("Customer login with invalid password returns 401 InvalidCredentials")
    void loginCustomer_wrongPassword_returns401() throws Exception {
        String email = "charlie_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        RegisterRequest regRequest = new RegisterRequest(email, "StrongPass123!", "Charlie Customer");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regRequest)))
                .andExpect(status().isCreated());

        LoginRequest loginRequest = new LoginRequest(email, "WrongPassword!");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    @DisplayName("Authenticated customer can access /api/accounts/my-account")
    void getMyAccount_authenticatedCustomer_success() throws Exception {
        String email = "david_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        RegisterRequest regRequest = new RegisterRequest(email, "StrongPass123!", "David Customer");

        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regRequest)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode regNode = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String token = regNode.path("data").path("token").asText();

        mockMvc.perform(get("/api/accounts/my-account")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accountNumber").isNotEmpty())
                .andExpect(jsonPath("$.data.balance").value(0.0))
                .andExpect(jsonPath("$.data.currency").value("INR"));
    }

    @Test
    @DisplayName("Account ownership check: Customer cannot access another customer's account by ID (returns 403 Forbidden)")
    void accountOwnership_crossCustomerAccess_forbidden() throws Exception {
        // Register Customer A
        String emailA = "custA_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        MvcResult regResultA = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(emailA, "StrongPass123!", "Customer A"))))
                .andExpect(status().isCreated())
                .andReturn();
        String tokenA = objectMapper.readTree(regResultA.getResponse().getContentAsString()).path("data").path("token").asText();

        // Register Customer B
        String emailB = "custB_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        MvcResult regResultB = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(emailB, "StrongPass123!", "Customer B"))))
                .andExpect(status().isCreated())
                .andReturn();
        String accountIdB = objectMapper.readTree(regResultB.getResponse().getContentAsString()).path("data").path("account").path("id").asText();

        // Customer A attempts to access Customer B's account
        mockMvc.perform(get("/api/accounts/" + accountIdB)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("Admin can access any customer's account by ID (admin bypass of ownership constraint)")
    void accountOwnership_adminAccessAnyAccount_success() throws Exception {
        // Register Customer
        String email = "custC_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "StrongPass123!", "Customer C"))))
                .andExpect(status().isCreated())
                .andReturn();
        String accountId = objectMapper.readTree(regResult.getResponse().getContentAsString()).path("data").path("account").path("id").asText();

        // Admin accesses Customer's account
        mockMvc.perform(get("/api/accounts/" + accountId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(accountId));
    }

    @Test
    @DisplayName("RBAC check: Regular customer accessing /api/admin/users is rejected with 403 Forbidden")
    void rbac_customerAccessAdminEndpoint_forbidden() throws Exception {
        String email = "custD_" + UUID.randomUUID().toString().substring(0, 8) + "@ledgerline.com";
        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "StrongPass123!", "Customer D"))))
                .andExpect(status().isCreated())
                .andReturn();
        String customerToken = objectMapper.readTree(regResult.getResponse().getContentAsString()).path("data").path("token").asText();

        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Forbidden: You do not have permission to access this resource"));
    }

    @Test
    @DisplayName("RBAC check: Administrator accessing /api/admin/users succeeds with 200 OK")
    void rbac_adminAccessAdminEndpoint_success() throws Exception {
        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @DisplayName("RBAC check: Administrator accessing /api/admin/accounts succeeds with 200 OK")
    void rbac_adminAccessAdminAccounts_success() throws Exception {
        mockMvc.perform(get("/api/admin/accounts")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray());
    }
}


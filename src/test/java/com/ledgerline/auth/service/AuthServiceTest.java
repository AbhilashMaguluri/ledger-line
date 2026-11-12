package com.ledgerline.auth.service;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.enums.AccountType;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.auth.dto.AuthResponse;
import com.ledgerline.auth.dto.LoginRequest;
import com.ledgerline.auth.dto.RegisterRequest;
import com.ledgerline.common.exception.DuplicateResourceException;
import com.ledgerline.common.exception.ForbiddenException;
import com.ledgerline.common.exception.InvalidCredentialsException;
import com.ledgerline.security.JwtTokenProvider;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import com.ledgerline.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider tokenProvider;

    @InjectMocks
    private AuthService authService;

    private User sampleUser;
    private Account sampleAccount;

    @BeforeEach
    void setUp() {
        sampleUser = new User(
                UUID.randomUUID(),
                "customer@ledgerline.com",
                "encoded_password_hash",
                "Alice Customer",
                UserRole.ROLE_USER,
                UserStatus.ACTIVE
        );

        sampleAccount = new Account(
                UUID.randomUUID(),
                "LL-1234567890",
                sampleUser,
                AccountType.USER,
                BigDecimal.ZERO.setScale(4),
                "INR",
                AccountStatus.ACTIVE
        );
    }

    @Test
    void register_success_provisionsUserAndDefaultAccount() {
        RegisterRequest request = new RegisterRequest("customer@ledgerline.com", "Password123!", "Alice Customer");

        when(userRepository.existsByEmail("customer@ledgerline.com")).thenReturn(false);
        when(passwordEncoder.encode("Password123!")).thenReturn("encoded_password_hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(tokenProvider.generateToken(any(), any(), any())).thenReturn("mock-jwt-token");
        when(tokenProvider.getExpirationMs()).thenReturn(86400000L);

        AuthResponse response = authService.register(request);

        assertNotNull(response);
        assertEquals("mock-jwt-token", response.getToken());
        assertEquals("customer@ledgerline.com", response.getUser().getEmail());
        assertEquals("ROLE_USER", response.getUser().getRole());
        assertNotNull(response.getAccount());
        assertEquals(BigDecimal.ZERO.setScale(4), response.getAccount().getBalance());
        assertEquals("INR", response.getAccount().getCurrency());
        assertEquals("ACTIVE", response.getAccount().getStatus());

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertEquals("customer@ledgerline.com", userCaptor.getValue().getEmail());
        assertEquals(UserRole.ROLE_USER, userCaptor.getValue().getRole());

        ArgumentCaptor<Account> accountCaptor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(accountCaptor.capture());
        assertEquals(BigDecimal.ZERO.setScale(4), accountCaptor.getValue().getBalance());
        assertEquals("INR", accountCaptor.getValue().getCurrency());
        assertEquals(AccountType.USER, accountCaptor.getValue().getAccountType());
    }

    @Test
    void register_duplicateEmail_throwsDuplicateResourceException() {
        RegisterRequest request = new RegisterRequest("customer@ledgerline.com", "Password123!", "Alice Customer");
        when(userRepository.existsByEmail("customer@ledgerline.com")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> authService.register(request));
        verify(userRepository, never()).save(any(User.class));
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void login_validCredentials_returnsTokenAndSummaries() {
        LoginRequest request = new LoginRequest("customer@ledgerline.com", "Password123!");

        when(userRepository.findByEmail("customer@ledgerline.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("Password123!", "encoded_password_hash")).thenReturn(true);
        when(accountRepository.findByUserId(sampleUser.getId())).thenReturn(Optional.of(sampleAccount));
        when(tokenProvider.generateToken(sampleUser.getId(), sampleUser.getEmail(), "ROLE_USER")).thenReturn("mock-jwt-token");
        when(tokenProvider.getExpirationMs()).thenReturn(86400000L);

        AuthResponse response = authService.login(request);

        assertNotNull(response);
        assertEquals("mock-jwt-token", response.getToken());
        assertEquals("customer@ledgerline.com", response.getUser().getEmail());
        assertEquals("LL-1234567890", response.getAccount().getAccountNumber());
    }

    @Test
    void login_invalidPassword_throwsInvalidCredentialsException() {
        LoginRequest request = new LoginRequest("customer@ledgerline.com", "WrongPassword");

        when(userRepository.findByEmail("customer@ledgerline.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("WrongPassword", "encoded_password_hash")).thenReturn(false);

        assertThrows(InvalidCredentialsException.class, () -> authService.login(request));
    }

    @Test
    void login_userNotFound_throwsInvalidCredentialsException() {
        LoginRequest request = new LoginRequest("unknown@ledgerline.com", "Password123!");

        when(userRepository.findByEmail("unknown@ledgerline.com")).thenReturn(Optional.empty());

        assertThrows(InvalidCredentialsException.class, () -> authService.login(request));
    }

    @Test
    void login_userSuspended_throwsForbiddenException() {
        sampleUser.setStatus(UserStatus.SUSPENDED);
        LoginRequest request = new LoginRequest("customer@ledgerline.com", "Password123!");

        when(userRepository.findByEmail("customer@ledgerline.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("Password123!", "encoded_password_hash")).thenReturn(true);

        assertThrows(ForbiddenException.class, () -> authService.login(request));
    }
}


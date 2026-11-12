package com.ledgerline.auth.service;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.enums.AccountType;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.auth.dto.*;
import com.ledgerline.common.exception.DuplicateResourceException;
import com.ledgerline.common.exception.ForbiddenException;
import com.ledgerline.common.exception.InvalidCredentialsException;
import com.ledgerline.security.JwtTokenProvider;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import com.ledgerline.users.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom random = new SecureRandom();

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;

    public AuthService(UserRepository userRepository,
                       AccountRepository accountRepository,
                       PasswordEncoder passwordEncoder,
                       JwtTokenProvider tokenProvider) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase();

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateResourceException("An account with this email already exists");
        }

        User user = new User(
                UUID.randomUUID(),
                normalizedEmail,
                passwordEncoder.encode(request.getPassword()),
                request.getFullName().trim(),
                UserRole.ROLE_USER,
                UserStatus.ACTIVE
        );
        User savedUser = userRepository.save(user);

        // Provision default active account with ₹0.00 balance
        String accountNumber = generateAccountNumber();
        Account defaultAccount = new Account(
                UUID.randomUUID(),
                accountNumber,
                savedUser,
                AccountType.USER,
                BigDecimal.ZERO.setScale(4),
                "INR",
                AccountStatus.ACTIVE
        );
        Account savedAccount = accountRepository.save(defaultAccount);

        log.info("Registered new customer [{}] and provisioned default account [{}]", savedUser.getEmail(), savedAccount.getAccountNumber());

        String token = tokenProvider.generateToken(savedUser.getId(), savedUser.getEmail(), savedUser.getRole().name());

        return new AuthResponse(
                token,
                tokenProvider.getExpirationMs(),
                new UserSummaryDto(savedUser.getId(), savedUser.getEmail(), savedUser.getFullName(), savedUser.getRole().name()),
                new AccountSummaryDto(savedAccount.getId(), savedAccount.getAccountNumber(), savedAccount.getBalance(), savedAccount.getCurrency(), savedAccount.getStatus().name())
        );
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase();

        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new InvalidCredentialsException("Invalid email or password"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException("Invalid email or password");
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenException("Account is not active: " + user.getStatus());
        }

        // Retrieve user's primary account
        Account account = accountRepository.findByUserId(user.getId())
                .orElse(null);

        String token = tokenProvider.generateToken(user.getId(), user.getEmail(), user.getRole().name());

        AccountSummaryDto accountSummary = account != null
                ? new AccountSummaryDto(account.getId(), account.getAccountNumber(), account.getBalance(), account.getCurrency(), account.getStatus().name())
                : null;

        return new AuthResponse(
                token,
                tokenProvider.getExpirationMs(),
                new UserSummaryDto(user.getId(), user.getEmail(), user.getFullName(), user.getRole().name()),
                accountSummary
        );
    }

    private String generateAccountNumber() {
        long number = 1000000000L + (long)(random.nextDouble() * 9000000000L);
        return "LL-" + number;
    }
}


package com.ledgerline.accounts.service;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.enums.AccountType;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.common.exception.AccountOwnershipException;
import com.ledgerline.common.exception.ResourceNotFoundException;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountOwnershipServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @InjectMocks
    private AccountOwnershipService ownershipService;

    private UUID userId;
    private UUID accountId;
    private User ownerUser;
    private Account account;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        accountId = UUID.randomUUID();

        ownerUser = new User(
                userId,
                "owner@ledgerline.com",
                "hash",
                "Owner User",
                UserRole.ROLE_USER,
                UserStatus.ACTIVE
        );

        account = new Account(
                accountId,
                "LL-9988776655",
                ownerUser,
                AccountType.USER,
                BigDecimal.ZERO.setScale(4),
                "INR",
                AccountStatus.ACTIVE
        );
    }

    @Test
    void verifyOwnershipOrAdmin_whenOwner_returnsAccount() {
        UserPrincipal ownerPrincipal = new UserPrincipal(
                userId,
                "owner@ledgerline.com",
                "hash",
                UserRole.ROLE_USER,
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );

        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));

        Account result = ownershipService.verifyOwnershipOrAdmin(accountId, ownerPrincipal);

        assertNotNull(result);
        assertEquals(accountId, result.getId());
        assertEquals("LL-9988776655", result.getAccountNumber());
    }

    @Test
    void verifyOwnershipOrAdmin_whenAdmin_returnsAccountRegardlessOfOwnership() {
        UUID adminId = UUID.randomUUID();
        UserPrincipal adminPrincipal = new UserPrincipal(
                adminId,
                "admin@ledgerline.com",
                "hash",
                UserRole.ROLE_ADMIN,
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );

        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));

        Account result = ownershipService.verifyOwnershipOrAdmin(accountId, adminPrincipal);

        assertNotNull(result);
        assertEquals(accountId, result.getId());
    }

    @Test
    void verifyOwnershipOrAdmin_whenDifferentUser_throwsAccountOwnershipException() {
        UUID otherUserId = UUID.randomUUID();
        UserPrincipal otherPrincipal = new UserPrincipal(
                otherUserId,
                "other@ledgerline.com",
                "hash",
                UserRole.ROLE_USER,
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );

        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));

        assertThrows(AccountOwnershipException.class, () -> ownershipService.verifyOwnershipOrAdmin(accountId, otherPrincipal));
    }

    @Test
    void verifyOwnershipOrAdmin_whenAccountNotFound_throwsResourceNotFoundException() {
        UserPrincipal principal = new UserPrincipal(
                userId,
                "owner@ledgerline.com",
                "hash",
                UserRole.ROLE_USER,
                UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );

        when(accountRepository.findById(accountId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> ownershipService.verifyOwnershipOrAdmin(accountId, principal));
    }
}


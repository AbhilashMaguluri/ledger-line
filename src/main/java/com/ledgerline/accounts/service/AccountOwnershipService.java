package com.ledgerline.accounts.service;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.common.exception.AccountOwnershipException;
import com.ledgerline.common.exception.ResourceNotFoundException;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.users.enums.UserRole;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class AccountOwnershipService {

    private final AccountRepository accountRepository;

    public AccountOwnershipService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    public Account verifyOwnershipOrAdmin(UUID accountId, UserPrincipal principal) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with ID: " + accountId));

        if (principal.getRole() == UserRole.ROLE_ADMIN) {
            return account;
        }

        if (account.getUser() == null || !account.getUser().getId().equals(principal.getId())) {
            throw new AccountOwnershipException("Access denied: You do not have ownership of account " + accountId);
        }

        return account;
    }
}


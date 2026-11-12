package com.ledgerline.transactions.service;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.accounts.service.AccountOwnershipService;
import com.ledgerline.common.exception.AccountOwnershipException;
import com.ledgerline.common.exception.ResourceNotFoundException;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.transactions.dto.TransactionHistoryResponse;
import com.ledgerline.transactions.entity.FinancialTransaction;
import com.ledgerline.transactions.enums.TransactionType;
import com.ledgerline.transactions.repository.FinancialTransactionRepository;
import com.ledgerline.users.enums.UserRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TransactionService {

    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 100;

    private final FinancialTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final AccountOwnershipService accountOwnershipService;

    public TransactionService(FinancialTransactionRepository transactionRepository,
                              AccountRepository accountRepository,
                              AccountOwnershipService accountOwnershipService) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.accountOwnershipService = accountOwnershipService;
    }

    @Transactional(readOnly = true)
    public List<TransactionHistoryResponse> getAccountTransactions(UUID accountId,
                                                                   Integer page,
                                                                   Integer size,
                                                                   TransactionType filterType,
                                                                   UserPrincipal principal) {
        // Enforce account ownership (or admin privileges)
        accountOwnershipService.verifyOwnershipOrAdmin(accountId, principal);

        int pageNum = (page != null && page >= 0) ? page : 0;
        int pageSize = (size != null && size > 0) ? Math.min(size, MAX_PAGE_SIZE) : DEFAULT_PAGE_SIZE;

        Pageable pageable = PageRequest.of(pageNum, pageSize, Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        Page<FinancialTransaction> transactionPage;
        if (filterType != null) {
            transactionPage = transactionRepository.findByAccountIdAndType(accountId, filterType, pageable);
        } else {
            transactionPage = transactionRepository.findByAccountId(accountId, pageable);
        }

        return transactionPage.getContent()
                .stream()
                .map(tx -> TransactionHistoryResponse.fromEntity(tx, accountId))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TransactionHistoryResponse> getMyTransactions(Integer page,
                                                              Integer size,
                                                              TransactionType filterType,
                                                              UserPrincipal principal) {
        Account account = accountRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("No primary account found for user: " + principal.getUsername()));

        return getAccountTransactions(account.getId(), page, size, filterType, principal);
    }

    @Transactional(readOnly = true)
    public TransactionHistoryResponse getTransactionById(UUID transactionId, UserPrincipal principal) {
        FinancialTransaction tx = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found with ID: " + transactionId));

        UUID contextAccountId = null;

        // Authorisation: Caller must be owner of source, owner of destination, or admin
        if (principal.getRole() != UserRole.ROLE_ADMIN) {
            boolean isSourceOwner = tx.getSourceAccount() != null
                    && tx.getSourceAccount().getUser() != null
                    && tx.getSourceAccount().getUser().getId().equals(principal.getId());

            boolean isDestOwner = tx.getDestinationAccount() != null
                    && tx.getDestinationAccount().getUser() != null
                    && tx.getDestinationAccount().getUser().getId().equals(principal.getId());

            if (!isSourceOwner && !isDestOwner) {
                throw new AccountOwnershipException("Access denied: You can only view transactions associated with your accounts");
            }

            if (isSourceOwner) {
                contextAccountId = tx.getSourceAccount().getId();
            } else {
                contextAccountId = tx.getDestinationAccount().getId();
            }
        }

        return TransactionHistoryResponse.fromEntity(tx, contextAccountId);
    }
}

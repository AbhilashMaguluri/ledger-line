package com.ledgerline.accounts.controller;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.accounts.service.AccountOwnershipService;
import com.ledgerline.auth.dto.AccountSummaryDto;
import com.ledgerline.common.exception.ResourceNotFoundException;
import com.ledgerline.common.response.ApiResponse;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.transactions.dto.TransactionHistoryResponse;
import com.ledgerline.transactions.enums.TransactionType;
import com.ledgerline.transactions.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/accounts")
@Tag(name = "Accounts", description = "Endpoints for customer account inspection and management")
@SecurityRequirement(name = "BearerAuth")
public class AccountController {

    private final AccountRepository accountRepository;
    private final AccountOwnershipService accountOwnershipService;
    private final TransactionService transactionService;

    public AccountController(AccountRepository accountRepository,
                             AccountOwnershipService accountOwnershipService,
                             TransactionService transactionService) {
        this.accountRepository = accountRepository;
        this.accountOwnershipService = accountOwnershipService;
        this.transactionService = transactionService;
    }

    @GetMapping("/my-account")
    @Operation(summary = "Get current customer's account", description = "Returns primary account details for the authenticated customer")
    public ResponseEntity<ApiResponse<AccountSummaryDto>> getMyAccount(@AuthenticationPrincipal UserPrincipal principal) {
        Account account = accountRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("No active account found for user: " + principal.getUsername()));

        AccountSummaryDto summary = new AccountSummaryDto(
                account.getId(),
                account.getAccountNumber(),
                account.getBalance(),
                account.getCurrency(),
                account.getStatus().name()
        );

        return ResponseEntity.ok(ApiResponse.success("Account retrieved successfully", summary));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get account by ID", description = "Returns account details if the authenticated user is the owner or an administrator")
    public ResponseEntity<ApiResponse<AccountSummaryDto>> getAccountById(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        Account account = accountOwnershipService.verifyOwnershipOrAdmin(id, principal);

        AccountSummaryDto summary = new AccountSummaryDto(
                account.getId(),
                account.getAccountNumber(),
                account.getBalance(),
                account.getCurrency(),
                account.getStatus().name()
        );

        return ResponseEntity.ok(ApiResponse.success("Account retrieved successfully", summary));
    }

    @GetMapping("/{id}/transactions")
    @Operation(summary = "Get account transaction history",
            description = "Returns all financial transactions (deposits, withdrawals, transfers) for the specified account with deterministic sorting and optional pagination and filtering")
    public ResponseEntity<ApiResponse<List<TransactionHistoryResponse>>> getAccountTransactions(
            @PathVariable("id") UUID id,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "type", required = false) TransactionType type,
            @AuthenticationPrincipal UserPrincipal principal) {
        List<TransactionHistoryResponse> transactions = transactionService.getAccountTransactions(id, page, size, type, principal);
        return ResponseEntity.ok(ApiResponse.success("Account transactions retrieved successfully", transactions));
    }
}


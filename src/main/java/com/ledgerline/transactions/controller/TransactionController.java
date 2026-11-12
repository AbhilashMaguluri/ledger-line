package com.ledgerline.transactions.controller;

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
@RequestMapping("/api/transactions")
@Tag(name = "Transactions", description = "Endpoints for consolidated financial transaction history and inspection")
@SecurityRequirement(name = "BearerAuth")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @GetMapping("/my-transactions")
    @Operation(summary = "Get current customer's consolidated transactions",
            description = "Returns all financial transactions (deposits, withdrawals, transfers) for the authenticated customer's primary account")
    public ResponseEntity<ApiResponse<List<TransactionHistoryResponse>>> getMyTransactions(
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "type", required = false) TransactionType type,
            @AuthenticationPrincipal UserPrincipal principal) {
        List<TransactionHistoryResponse> transactions = transactionService.getMyTransactions(page, size, type, principal);
        return ResponseEntity.ok(ApiResponse.success("Transaction history retrieved successfully", transactions));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get transaction by ID",
            description = "Returns transaction details if caller is the source account owner, destination account owner, or an administrator")
    public ResponseEntity<ApiResponse<TransactionHistoryResponse>> getTransactionById(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        TransactionHistoryResponse response = transactionService.getTransactionById(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Transaction retrieved successfully", response));
    }
}

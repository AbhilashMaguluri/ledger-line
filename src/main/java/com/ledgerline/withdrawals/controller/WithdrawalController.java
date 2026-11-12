package com.ledgerline.withdrawals.controller;

import com.ledgerline.common.response.ApiResponse;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.withdrawals.dto.CreateWithdrawalRequest;
import com.ledgerline.withdrawals.dto.WithdrawalResponse;
import com.ledgerline.withdrawals.service.WithdrawalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/withdrawals")
@Tag(name = "Withdrawals", description = "Endpoints for customer instant withdrawals and history")
@SecurityRequirement(name = "BearerAuth")
public class WithdrawalController {

    private final WithdrawalService withdrawalService;

    public WithdrawalController(WithdrawalService withdrawalService) {
        this.withdrawalService = withdrawalService;
    }

    @PostMapping
    @Operation(summary = "Execute instant withdrawal", description = "Processes an immediate withdrawal with pessimistic account row locking, balance check, and double-entry ledger posting")
    public ResponseEntity<ApiResponse<WithdrawalResponse>> executeWithdrawal(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateWithdrawalRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        WithdrawalResponse response = withdrawalService.executeWithdrawal(request, idempotencyKey, principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Withdrawal processed successfully", response));
    }

    @GetMapping("/my-withdrawals")
    @Operation(summary = "Get current customer's withdrawals", description = "Returns all withdrawals executed by the authenticated customer")
    public ResponseEntity<ApiResponse<List<WithdrawalResponse>>> getMyWithdrawals(
            @AuthenticationPrincipal UserPrincipal principal) {
        List<WithdrawalResponse> responses = withdrawalService.getMyWithdrawals(principal);
        return ResponseEntity.ok(ApiResponse.success("Withdrawals retrieved successfully", responses));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get withdrawal by ID", description = "Returns withdrawal details if caller is the owner or an administrator")
    public ResponseEntity<ApiResponse<WithdrawalResponse>> getWithdrawalById(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        WithdrawalResponse response = withdrawalService.getWithdrawalById(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Withdrawal retrieved successfully", response));
    }
}


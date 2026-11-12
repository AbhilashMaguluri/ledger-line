package com.ledgerline.deposits.controller;

import com.ledgerline.common.response.ApiResponse;
import com.ledgerline.deposits.dto.CreateDepositRequest;
import com.ledgerline.deposits.dto.DepositResponse;
import com.ledgerline.deposits.service.DepositService;
import com.ledgerline.security.UserPrincipal;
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
@RequestMapping("/api/deposits")
@Tag(name = "Deposits", description = "Endpoints for customer deposit requests and history")
@SecurityRequirement(name = "BearerAuth")
public class DepositController {

    private final DepositService depositService;

    public DepositController(DepositService depositService) {
        this.depositService = depositService;
    }

    @PostMapping
    @Operation(summary = "Submit deposit request", description = "Authenticated customer requests simulated funds to be deposited into their account (status: PENDING)")
    public ResponseEntity<ApiResponse<DepositResponse>> submitDeposit(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateDepositRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        DepositResponse response = depositService.submitDeposit(request, idempotencyKey, principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Deposit request submitted successfully", response));
    }

    @GetMapping("/my-deposits")
    @Operation(summary = "Get current customer's deposits", description = "Returns all deposit requests submitted by the authenticated customer")
    public ResponseEntity<ApiResponse<List<DepositResponse>>> getMyDeposits(
            @AuthenticationPrincipal UserPrincipal principal) {
        List<DepositResponse> responses = depositService.getMyDeposits(principal);
        return ResponseEntity.ok(ApiResponse.success("Deposits retrieved successfully", responses));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get deposit by ID", description = "Returns deposit details if caller is the owner or an administrator")
    public ResponseEntity<ApiResponse<DepositResponse>> getDepositById(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        DepositResponse response = depositService.getDepositById(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Deposit retrieved successfully", response));
    }
}


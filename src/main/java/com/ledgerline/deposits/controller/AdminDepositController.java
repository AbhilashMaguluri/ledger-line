package com.ledgerline.deposits.controller;

import com.ledgerline.common.response.ApiResponse;
import com.ledgerline.deposits.dto.DepositResponse;
import com.ledgerline.deposits.dto.ReviewDepositRequest;
import com.ledgerline.deposits.service.DepositService;
import com.ledgerline.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/deposits")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Deposits", description = "Administrative endpoints for deposit oversight and approval")
@SecurityRequirement(name = "BearerAuth")
public class AdminDepositController {

    private final DepositService depositService;

    public AdminDepositController(DepositService depositService) {
        this.depositService = depositService;
    }

    @GetMapping("/pending")
    @Operation(summary = "List pending deposits", description = "Returns all deposit requests currently awaiting administrative review")
    public ResponseEntity<ApiResponse<List<DepositResponse>>> getPendingDeposits() {
        List<DepositResponse> responses = depositService.getPendingDeposits();
        return ResponseEntity.ok(ApiResponse.success("Pending deposits retrieved successfully", responses));
    }

    @GetMapping
    @Operation(summary = "List all deposits", description = "Returns all deposit requests across the platform")
    public ResponseEntity<ApiResponse<List<DepositResponse>>> getAllDeposits() {
        List<DepositResponse> responses = depositService.getAllDeposits();
        return ResponseEntity.ok(ApiResponse.success("All deposits retrieved successfully", responses));
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve deposit", description = "Atomically credits user account, posts double-entry ledger entries against SYSTEM_SETTLEMENT, and marks deposit APPROVED")
    public ResponseEntity<ApiResponse<DepositResponse>> approveDeposit(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        DepositResponse response = depositService.approveDeposit(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Deposit approved and credited successfully", response));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject deposit", description = "Marks deposit REJECTED without modifying account balances or creating financial ledger entries")
    public ResponseEntity<ApiResponse<DepositResponse>> rejectDeposit(
            @PathVariable("id") UUID id,
            @Valid @RequestBody(required = false) ReviewDepositRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        DepositResponse response = depositService.rejectDeposit(id, request, principal);
        return ResponseEntity.ok(ApiResponse.success("Deposit rejected successfully", response));
    }
}


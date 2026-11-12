package com.ledgerline.transfers.controller;

import com.ledgerline.common.response.ApiResponse;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.transfers.dto.CreateTransferRequest;
import com.ledgerline.transfers.dto.TransferResponse;
import com.ledgerline.transfers.service.TransferService;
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
@RequestMapping("/api/transfers")
@Tag(name = "Transfers", description = "Endpoints for internal account-to-account money transfers, idempotency, and history")
@SecurityRequirement(name = "BearerAuth")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    @Operation(summary = "Execute internal transfer", description = "Executes an atomic transfer between two accounts with deterministic row locking, zero-overdraft balance validation, double-entry ledger balancing, and idempotency key protection")
    public ResponseEntity<ApiResponse<TransferResponse>> executeTransfer(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKeyHeader,
            @Valid @RequestBody CreateTransferRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        TransferResponse response = transferService.executeTransfer(request, idempotencyKeyHeader, principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Transfer completed successfully", response));
    }

    @GetMapping("/my-transfers")
    @Operation(summary = "Get current customer's transfers", description = "Returns all internal transfers where the authenticated customer is either the sender or the recipient")
    public ResponseEntity<ApiResponse<List<TransferResponse>>> getMyTransfers(
            @AuthenticationPrincipal UserPrincipal principal) {
        List<TransferResponse> responses = transferService.getMyTransfers(principal);
        return ResponseEntity.ok(ApiResponse.success("Transfers retrieved successfully", responses));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get transfer by ID", description = "Returns transfer details if caller is the sender, recipient, or an administrator")
    public ResponseEntity<ApiResponse<TransferResponse>> getTransferById(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        TransferResponse response = transferService.getTransferById(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Transfer retrieved successfully", response));
    }
}


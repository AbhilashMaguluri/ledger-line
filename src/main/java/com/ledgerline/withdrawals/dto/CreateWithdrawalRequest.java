package com.ledgerline.withdrawals.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public class CreateWithdrawalRequest {

    @NotNull(message = "Account ID is required")
    private UUID accountId;

    @NotNull(message = "Withdrawal amount is required")
    @DecimalMin(value = "0.01", message = "Withdrawal amount must be at least 0.01")
    private BigDecimal amount;

    @Size(min = 3, max = 3, message = "Currency must be a 3-character ISO code")
    private String currency = "INR";

    @Size(max = 128, message = "Idempotency key must not exceed 128 characters")
    private String idempotencyKey;

    public CreateWithdrawalRequest() {
    }

    public CreateWithdrawalRequest(UUID accountId, BigDecimal amount, String currency) {
        this.accountId = accountId;
        this.amount = amount;
        this.currency = currency != null ? currency : "INR";
    }

    public CreateWithdrawalRequest(UUID accountId, BigDecimal amount, String currency, String idempotencyKey) {
        this.accountId = accountId;
        this.amount = amount;
        this.currency = currency != null ? currency : "INR";
        this.idempotencyKey = idempotencyKey;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public void setAccountId(UUID accountId) {
        this.accountId = accountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }
}


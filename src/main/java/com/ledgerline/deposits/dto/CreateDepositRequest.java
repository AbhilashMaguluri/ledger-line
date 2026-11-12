package com.ledgerline.deposits.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public class CreateDepositRequest {

    @NotNull(message = "Account ID is required")
    private UUID accountId;

    @NotNull(message = "Deposit amount is required")
    @DecimalMin(value = "0.01", message = "Deposit amount must be at least 0.01")
    private BigDecimal amount;

    @Size(min = 3, max = 3, message = "Currency must be a 3-character ISO code")
    private String currency = "INR";

    @Size(max = 128, message = "External reference must not exceed 128 characters")
    private String externalReference;

    @Size(max = 128, message = "Idempotency key must not exceed 128 characters")
    private String idempotencyKey;

    public CreateDepositRequest() {
    }

    public CreateDepositRequest(UUID accountId, BigDecimal amount, String currency, String externalReference) {
        this.accountId = accountId;
        this.amount = amount;
        this.currency = currency != null ? currency : "INR";
        this.externalReference = externalReference;
    }

    public CreateDepositRequest(UUID accountId, BigDecimal amount, String currency, String externalReference, String idempotencyKey) {
        this.accountId = accountId;
        this.amount = amount;
        this.currency = currency != null ? currency : "INR";
        this.externalReference = externalReference;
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

    public String getExternalReference() {
        return externalReference;
    }

    public void setExternalReference(String externalReference) {
        this.externalReference = externalReference;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }
}


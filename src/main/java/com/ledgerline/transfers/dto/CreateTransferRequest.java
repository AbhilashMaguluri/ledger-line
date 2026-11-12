package com.ledgerline.transfers.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public class CreateTransferRequest {

    @NotNull(message = "Source account ID is required")
    private UUID sourceAccountId;

    private UUID destinationAccountId;

    private String destinationAccountNumber;

    @NotNull(message = "Transfer amount is required")
    @DecimalMin(value = "0.01", message = "Transfer amount must be greater than zero")
    private BigDecimal amount;

    @Size(min = 3, max = 3, message = "Currency must be a 3-letter ISO code")
    private String currency = "INR";

    @Size(max = 255, message = "Description must not exceed 255 characters")
    private String description;

    @Size(max = 128, message = "Idempotency key must not exceed 128 characters")
    private String idempotencyKey;

    public CreateTransferRequest() {
    }

    public CreateTransferRequest(UUID sourceAccountId, UUID destinationAccountId, BigDecimal amount, String currency, String description) {
        this.sourceAccountId = sourceAccountId;
        this.destinationAccountId = destinationAccountId;
        this.amount = amount;
        this.currency = currency != null ? currency : "INR";
        this.description = description;
    }

    public CreateTransferRequest(UUID sourceAccountId, String destinationAccountNumber, BigDecimal amount, String currency, String description) {
        this.sourceAccountId = sourceAccountId;
        this.destinationAccountNumber = destinationAccountNumber;
        this.amount = amount;
        this.currency = currency != null ? currency : "INR";
        this.description = description;
    }

    public CreateTransferRequest(UUID sourceAccountId, UUID destinationAccountId, String destinationAccountNumber, BigDecimal amount, String currency, String description, String idempotencyKey) {
        this.sourceAccountId = sourceAccountId;
        this.destinationAccountId = destinationAccountId;
        this.destinationAccountNumber = destinationAccountNumber;
        this.amount = amount;
        this.currency = currency != null ? currency : "INR";
        this.description = description;
        this.idempotencyKey = idempotencyKey;
    }

    public UUID getSourceAccountId() {
        return sourceAccountId;
    }

    public void setSourceAccountId(UUID sourceAccountId) {
        this.sourceAccountId = sourceAccountId;
    }

    public UUID getDestinationAccountId() {
        return destinationAccountId;
    }

    public void setDestinationAccountId(UUID destinationAccountId) {
        this.destinationAccountId = destinationAccountId;
    }

    public String getDestinationAccountNumber() {
        return destinationAccountNumber;
    }

    public void setDestinationAccountNumber(String destinationAccountNumber) {
        this.destinationAccountNumber = destinationAccountNumber;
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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }
}


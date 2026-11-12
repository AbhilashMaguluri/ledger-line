package com.ledgerline.transfers.dto;

import com.ledgerline.transactions.entity.FinancialTransaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class TransferResponse {

    private UUID id;
    private String referenceNumber;
    private UUID sourceAccountId;
    private String sourceAccountNumber;
    private UUID destinationAccountId;
    private String destinationAccountNumber;
    private BigDecimal amount;
    private String currency;
    private String status;
    private String description;
    private Instant createdAt;
    private Instant completedAt;

    public TransferResponse() {
    }

    public TransferResponse(UUID id, String referenceNumber, UUID sourceAccountId, String sourceAccountNumber, UUID destinationAccountId, String destinationAccountNumber, BigDecimal amount, String currency, String status, String description, Instant createdAt, Instant completedAt) {
        this.id = id;
        this.referenceNumber = referenceNumber;
        this.sourceAccountId = sourceAccountId;
        this.sourceAccountNumber = sourceAccountNumber;
        this.destinationAccountId = destinationAccountId;
        this.destinationAccountNumber = destinationAccountNumber;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.description = description;
        this.createdAt = createdAt;
        this.completedAt = completedAt;
    }

    public static TransferResponse fromEntity(FinancialTransaction tx) {
        if (tx == null) {
            return null;
        }

        UUID srcId = tx.getSourceAccount() != null ? tx.getSourceAccount().getId() : null;
        String srcNum = tx.getSourceAccount() != null ? tx.getSourceAccount().getAccountNumber() : null;
        UUID destId = tx.getDestinationAccount() != null ? tx.getDestinationAccount().getId() : null;
        String destNum = tx.getDestinationAccount() != null ? tx.getDestinationAccount().getAccountNumber() : null;

        return new TransferResponse(
                tx.getId(),
                tx.getReferenceNumber(),
                srcId,
                srcNum,
                destId,
                destNum,
                tx.getAmount(),
                tx.getCurrency(),
                tx.getStatus() != null ? tx.getStatus().name() : null,
                tx.getDescription(),
                tx.getCreatedAt(),
                tx.getCompletedAt()
        );
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getReferenceNumber() {
        return referenceNumber;
    }

    public void setReferenceNumber(String referenceNumber) {
        this.referenceNumber = referenceNumber;
    }

    public UUID getSourceAccountId() {
        return sourceAccountId;
    }

    public void setSourceAccountId(UUID sourceAccountId) {
        this.sourceAccountId = sourceAccountId;
    }

    public String getSourceAccountNumber() {
        return sourceAccountNumber;
    }

    public void setSourceAccountNumber(String sourceAccountNumber) {
        this.sourceAccountNumber = sourceAccountNumber;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}


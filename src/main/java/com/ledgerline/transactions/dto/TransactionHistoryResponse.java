package com.ledgerline.transactions.dto;

import com.ledgerline.transactions.entity.FinancialTransaction;
import com.ledgerline.transactions.enums.TransactionStatus;
import com.ledgerline.transactions.enums.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class TransactionHistoryResponse {

    private UUID id;
    private String referenceNumber;
    private TransactionType transactionType;
    private String direction;
    private BigDecimal amount;
    private String currency;
    private TransactionStatus status;
    private String description;
    private UUID sourceAccountId;
    private String sourceAccountNumber;
    private UUID destinationAccountId;
    private String destinationAccountNumber;
    private String counterparty;
    private Instant createdAt;
    private Instant completedAt;

    public TransactionHistoryResponse() {
    }

    public TransactionHistoryResponse(UUID id,
                                      String referenceNumber,
                                      TransactionType transactionType,
                                      String direction,
                                      BigDecimal amount,
                                      String currency,
                                      TransactionStatus status,
                                      String description,
                                      UUID sourceAccountId,
                                      String sourceAccountNumber,
                                      UUID destinationAccountId,
                                      String destinationAccountNumber,
                                      String counterparty,
                                      Instant createdAt,
                                      Instant completedAt) {
        this.id = id;
        this.referenceNumber = referenceNumber;
        this.transactionType = transactionType;
        this.direction = direction;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.description = description;
        this.sourceAccountId = sourceAccountId;
        this.sourceAccountNumber = sourceAccountNumber;
        this.destinationAccountId = destinationAccountId;
        this.destinationAccountNumber = destinationAccountNumber;
        this.counterparty = counterparty;
        this.createdAt = createdAt;
        this.completedAt = completedAt;
    }

    public static TransactionHistoryResponse fromEntity(FinancialTransaction tx, UUID contextAccountId) {
        if (tx == null) {
            return null;
        }

        UUID srcId = tx.getSourceAccount() != null ? tx.getSourceAccount().getId() : null;
        String srcNum = tx.getSourceAccount() != null ? tx.getSourceAccount().getAccountNumber() : null;
        UUID destId = tx.getDestinationAccount() != null ? tx.getDestinationAccount().getId() : null;
        String destNum = tx.getDestinationAccount() != null ? tx.getDestinationAccount().getAccountNumber() : null;

        String direction;
        String counterparty;

        if (contextAccountId != null && contextAccountId.equals(srcId)) {
            direction = "DEBIT";
            counterparty = (destNum != null) ? destNum : "External / Settlement";
        } else if (contextAccountId != null && contextAccountId.equals(destId)) {
            direction = "CREDIT";
            counterparty = (srcNum != null) ? srcNum : "External / Settlement";
        } else {
            // General fallback when context account is not specified
            if (tx.getTransactionType() == TransactionType.DEPOSIT) {
                direction = "CREDIT";
                counterparty = destNum != null ? destNum : "Deposit Settlement";
            } else if (tx.getTransactionType() == TransactionType.WITHDRAWAL) {
                direction = "DEBIT";
                counterparty = srcNum != null ? srcNum : "Withdrawal Settlement";
            } else {
                direction = "TRANSFER";
                counterparty = (srcNum != null ? srcNum : "Unknown") + " -> " + (destNum != null ? destNum : "Unknown");
            }
        }

        return new TransactionHistoryResponse(
                tx.getId(),
                tx.getReferenceNumber(),
                tx.getTransactionType(),
                direction,
                tx.getAmount(),
                tx.getCurrency(),
                tx.getStatus(),
                tx.getDescription(),
                srcId,
                srcNum,
                destId,
                destNum,
                counterparty,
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

    public TransactionType getTransactionType() {
        return transactionType;
    }

    public void setTransactionType(TransactionType transactionType) {
        this.transactionType = transactionType;
    }

    public String getDirection() {
        return direction;
    }

    public void setDirection(String direction) {
        this.direction = direction;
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

    public TransactionStatus getStatus() {
        return status;
    }

    public void setStatus(TransactionStatus status) {
        this.status = status;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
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

    public String getCounterparty() {
        return counterparty;
    }

    public void setCounterparty(String counterparty) {
        this.counterparty = counterparty;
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

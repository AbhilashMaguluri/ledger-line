package com.ledgerline.deposits.dto;

import com.ledgerline.deposits.entity.Deposit;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class DepositResponse {

    private UUID id;
    private UUID accountId;
    private String accountNumber;
    private UUID transactionId;
    private String transactionReference;
    private BigDecimal amount;
    private String currency;
    private String externalReference;
    private String status;
    private String rejectionReason;
    private UUID requestedByUserId;
    private UUID reviewedByUserId;
    private Instant createdAt;
    private Instant reviewedAt;

    public DepositResponse() {
    }

    public static DepositResponse fromEntity(Deposit deposit) {
        DepositResponse response = new DepositResponse();
        response.setId(deposit.getId());
        if (deposit.getAccount() != null) {
            response.setAccountId(deposit.getAccount().getId());
            response.setAccountNumber(deposit.getAccount().getAccountNumber());
        }
        if (deposit.getTransaction() != null) {
            response.setTransactionId(deposit.getTransaction().getId());
            response.setTransactionReference(deposit.getTransaction().getReferenceNumber());
        }
        response.setAmount(deposit.getAmount());
        response.setCurrency(deposit.getCurrency());
        response.setExternalReference(deposit.getExternalReference());
        response.setStatus(deposit.getStatus().name());
        response.setRejectionReason(deposit.getRejectionReason());
        if (deposit.getRequestedByUser() != null) {
            response.setRequestedByUserId(deposit.getRequestedByUser().getId());
        }
        if (deposit.getReviewedByUser() != null) {
            response.setReviewedByUserId(deposit.getReviewedByUser().getId());
        }
        response.setCreatedAt(deposit.getCreatedAt());
        response.setReviewedAt(deposit.getReviewedAt());
        return response;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public void setAccountId(UUID accountId) {
        this.accountId = accountId;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public void setAccountNumber(String accountNumber) {
        this.accountNumber = accountNumber;
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(UUID transactionId) {
        this.transactionId = transactionId;
    }

    public String getTransactionReference() {
        return transactionReference;
    }

    public void setTransactionReference(String transactionReference) {
        this.transactionReference = transactionReference;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public void setRejectionReason(String rejectionReason) {
        this.rejectionReason = rejectionReason;
    }

    public UUID getRequestedByUserId() {
        return requestedByUserId;
    }

    public void setRequestedByUserId(UUID requestedByUserId) {
        this.requestedByUserId = requestedByUserId;
    }

    public UUID getReviewedByUserId() {
        return reviewedByUserId;
    }

    public void setReviewedByUserId(UUID reviewedByUserId) {
        this.reviewedByUserId = reviewedByUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }
}


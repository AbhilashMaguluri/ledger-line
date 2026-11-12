package com.ledgerline.withdrawals.dto;

import com.ledgerline.withdrawals.entity.Withdrawal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class WithdrawalResponse {

    private UUID id;
    private UUID accountId;
    private String accountNumber;
    private UUID transactionId;
    private String transactionReference;
    private BigDecimal amount;
    private String currency;
    private String status;
    private UUID requestedByUserId;
    private Instant createdAt;

    public WithdrawalResponse() {
    }

    public static WithdrawalResponse fromEntity(Withdrawal withdrawal) {
        WithdrawalResponse response = new WithdrawalResponse();
        response.setId(withdrawal.getId());
        if (withdrawal.getAccount() != null) {
            response.setAccountId(withdrawal.getAccount().getId());
            response.setAccountNumber(withdrawal.getAccount().getAccountNumber());
        }
        if (withdrawal.getTransaction() != null) {
            response.setTransactionId(withdrawal.getTransaction().getId());
            response.setTransactionReference(withdrawal.getTransaction().getReferenceNumber());
        }
        response.setAmount(withdrawal.getAmount());
        response.setCurrency(withdrawal.getCurrency());
        response.setStatus(withdrawal.getStatus().name());
        if (withdrawal.getRequestedByUser() != null) {
            response.setRequestedByUserId(withdrawal.getRequestedByUser().getId());
        }
        response.setCreatedAt(withdrawal.getCreatedAt());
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public UUID getRequestedByUserId() {
        return requestedByUserId;
    }

    public void setRequestedByUserId(UUID requestedByUserId) {
        this.requestedByUserId = requestedByUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}


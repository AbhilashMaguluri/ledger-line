package com.ledgerline.auth.dto;

import java.math.BigDecimal;
import java.util.UUID;

public class AccountSummaryDto {

    private UUID id;
    private String accountNumber;
    private BigDecimal balance;
    private String currency;
    private String status;

    public AccountSummaryDto() {
    }

    public AccountSummaryDto(UUID id, String accountNumber, BigDecimal balance, String currency, String status) {
        this.id = id;
        this.accountNumber = accountNumber;
        this.balance = balance;
        this.currency = currency;
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public void setAccountNumber(String accountNumber) {
        this.accountNumber = accountNumber;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public void setBalance(BigDecimal balance) {
        this.balance = balance;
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
}


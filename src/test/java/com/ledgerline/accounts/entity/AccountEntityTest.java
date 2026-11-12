package com.ledgerline.accounts.entity;

import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.enums.AccountType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AccountEntityTest {

    @Test
    void newAccount_defaultsToZeroBalanceAndActiveStatus() {
        Account account = new Account();
        account.setAccountNumber("ACC-12345");
        account.setAccountType(AccountType.USER);

        assertNull(account.getBalance());
        // Trigger lifecycle callback
        account.onCreate();

        assertEquals(BigDecimal.ZERO.setScale(4), account.getBalance());
        assertEquals("INR", account.getCurrency());
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        assertNotNull(account.getId());
        assertNotNull(account.getCreatedAt());
    }

    @Test
    void systemSettlementAccount_hasCorrectType() {
        Account settlement = new Account(
            UUID.randomUUID(),
            "SYSTEM_SETTLEMENT",
            null,
            AccountType.SYSTEM_SETTLEMENT,
            BigDecimal.ZERO.setScale(4),
            "INR",
            AccountStatus.ACTIVE
        );

        assertEquals(AccountType.SYSTEM_SETTLEMENT, settlement.getAccountType());
        assertNull(settlement.getUser());
        assertEquals(AccountStatus.ACTIVE, settlement.getStatus());
    }
}


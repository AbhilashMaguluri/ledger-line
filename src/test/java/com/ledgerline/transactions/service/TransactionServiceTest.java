package com.ledgerline.transactions.service;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.enums.AccountType;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.accounts.service.AccountOwnershipService;
import com.ledgerline.common.exception.AccountOwnershipException;
import com.ledgerline.common.exception.ResourceNotFoundException;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.transactions.dto.TransactionHistoryResponse;
import com.ledgerline.transactions.entity.FinancialTransaction;
import com.ledgerline.transactions.enums.TransactionStatus;
import com.ledgerline.transactions.enums.TransactionType;
import com.ledgerline.transactions.repository.FinancialTransactionRepository;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private FinancialTransactionRepository transactionRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AccountOwnershipService accountOwnershipService;

    @InjectMocks
    private TransactionService transactionService;

    private User userA;
    private User userB;
    private UserPrincipal principalA;
    private UserPrincipal principalB;
    private UserPrincipal adminPrincipal;
    private Account accountA;
    private Account accountB;
    private Account settlementAccount;

    @BeforeEach
    void setUp() {
        UUID userAId = UUID.randomUUID();
        userA = new User(userAId, "usera@ledgerline.com", "hash", "User A", UserRole.ROLE_USER, UserStatus.ACTIVE);
        principalA = new UserPrincipal(userAId, "usera@ledgerline.com", "hash", UserRole.ROLE_USER, UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        UUID userBId = UUID.randomUUID();
        userB = new User(userBId, "userb@ledgerline.com", "hash", "User B", UserRole.ROLE_USER, UserStatus.ACTIVE);
        principalB = new UserPrincipal(userBId, "userb@ledgerline.com", "hash", UserRole.ROLE_USER, UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        UUID adminId = UUID.randomUUID();
        adminPrincipal = new UserPrincipal(adminId, "admin@ledgerline.com", "hash", UserRole.ROLE_ADMIN, UserStatus.ACTIVE,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        accountA = new Account(UUID.randomUUID(), "LL-1000000001", userA, AccountType.USER, new BigDecimal("5000.0000"), "INR", AccountStatus.ACTIVE);
        accountB = new Account(UUID.randomUUID(), "LL-2000000002", userB, AccountType.USER, new BigDecimal("3000.0000"), "INR", AccountStatus.ACTIVE);
        settlementAccount = new Account(UUID.randomUUID(), "SYSTEM-SETTLEMENT-0001", null, AccountType.SYSTEM_SETTLEMENT, new BigDecimal("1000000.0000"), "INR", AccountStatus.ACTIVE);
    }

    @Test
    @DisplayName("getAccountTransactions returns correctly mapped deposits, withdrawals, and transfers with directions")
    void getAccountTransactions_success() {
        FinancialTransaction depositTx = new FinancialTransaction(
                UUID.randomUUID(), "TX-DEP-001", TransactionType.DEPOSIT,
                settlementAccount, accountA, new BigDecimal("5000.0000"), "INR", TransactionStatus.COMPLETED, "Initial deposit"
        );
        FinancialTransaction withdrawalTx = new FinancialTransaction(
                UUID.randomUUID(), "TX-WTH-001", TransactionType.WITHDRAWAL,
                accountA, settlementAccount, new BigDecimal("1000.0000"), "INR", TransactionStatus.COMPLETED, "ATM withdrawal"
        );
        FinancialTransaction outgoingTransferTx = new FinancialTransaction(
                UUID.randomUUID(), "TX-TRF-001", TransactionType.TRANSFER,
                accountA, accountB, new BigDecimal("1500.0000"), "INR", TransactionStatus.COMPLETED, "Transfer to B"
        );
        FinancialTransaction incomingTransferTx = new FinancialTransaction(
                UUID.randomUUID(), "TX-TRF-002", TransactionType.TRANSFER,
                accountB, accountA, new BigDecimal("500.0000"), "INR", TransactionStatus.COMPLETED, "Transfer from B"
        );

        Page<FinancialTransaction> page = new PageImpl<>(List.of(depositTx, withdrawalTx, outgoingTransferTx, incomingTransferTx));
        when(transactionRepository.findByAccountId(eq(accountA.getId()), any(Pageable.class))).thenReturn(page);

        List<TransactionHistoryResponse> result = transactionService.getAccountTransactions(accountA.getId(), 0, 10, null, principalA);

        assertEquals(4, result.size());

        // Deposit: direction CREDIT, counterparty SYSTEM-SETTLEMENT-0001
        assertEquals("CREDIT", result.get(0).getDirection());
        assertEquals("SYSTEM-SETTLEMENT-0001", result.get(0).getCounterparty());
        assertEquals(TransactionType.DEPOSIT, result.get(0).getTransactionType());

        // Withdrawal: direction DEBIT, counterparty SYSTEM-SETTLEMENT-0001
        assertEquals("DEBIT", result.get(1).getDirection());
        assertEquals("SYSTEM-SETTLEMENT-0001", result.get(1).getCounterparty());
        assertEquals(TransactionType.WITHDRAWAL, result.get(1).getTransactionType());

        // Outgoing Transfer: direction DEBIT, counterparty LL-2000000002 (account B)
        assertEquals("DEBIT", result.get(2).getDirection());
        assertEquals("LL-2000000002", result.get(2).getCounterparty());
        assertEquals(TransactionType.TRANSFER, result.get(2).getTransactionType());

        // Incoming Transfer: direction CREDIT, counterparty LL-2000000002 (account B)
        assertEquals("CREDIT", result.get(3).getDirection());
        assertEquals("LL-2000000002", result.get(3).getCounterparty());
        assertEquals(TransactionType.TRANSFER, result.get(3).getTransactionType());

        verify(accountOwnershipService).verifyOwnershipOrAdmin(accountA.getId(), principalA);
    }

    @Test
    @DisplayName("getAccountTransactions throws AccountOwnershipException when caller does not own account")
    void getAccountTransactions_unauthorizedAccess_throwsException() {
        doThrow(new AccountOwnershipException("Access denied: You do not own account"))
                .when(accountOwnershipService).verifyOwnershipOrAdmin(accountA.getId(), principalB);

        assertThrows(AccountOwnershipException.class, () ->
                transactionService.getAccountTransactions(accountA.getId(), 0, 20, null, principalB));
    }

    @Test
    @DisplayName("getAccountTransactions with filterType queries findByAccountIdAndType")
    void getAccountTransactions_withFilterType_queriesFilteredRepository() {
        FinancialTransaction trfTx = new FinancialTransaction(
                UUID.randomUUID(), "TX-TRF-001", TransactionType.TRANSFER,
                accountA, accountB, new BigDecimal("1000.0000"), "INR", TransactionStatus.COMPLETED, "Transfer"
        );
        Page<FinancialTransaction> page = new PageImpl<>(List.of(trfTx));
        when(transactionRepository.findByAccountIdAndType(eq(accountA.getId()), eq(TransactionType.TRANSFER), any(Pageable.class)))
                .thenReturn(page);

        List<TransactionHistoryResponse> result = transactionService.getAccountTransactions(accountA.getId(), 0, 20, TransactionType.TRANSFER, principalA);

        assertEquals(1, result.size());
        assertEquals(TransactionType.TRANSFER, result.get(0).getTransactionType());
        verify(transactionRepository).findByAccountIdAndType(eq(accountA.getId()), eq(TransactionType.TRANSFER), any(Pageable.class));
    }

    @Test
    @DisplayName("getMyTransactions finds primary account and delegates to getAccountTransactions")
    void getMyTransactions_success() {
        when(accountRepository.findByUserId(principalA.getId())).thenReturn(Optional.of(accountA));
        Page<FinancialTransaction> page = new PageImpl<>(List.of());
        when(transactionRepository.findByAccountId(eq(accountA.getId()), any(Pageable.class))).thenReturn(page);

        List<TransactionHistoryResponse> result = transactionService.getMyTransactions(0, 20, null, principalA);
        assertNotNull(result);
        verify(accountRepository).findByUserId(principalA.getId());
    }

    @Test
    @DisplayName("getMyTransactions throws ResourceNotFoundException if user has no account")
    void getMyTransactions_noAccount_throwsException() {
        when(accountRepository.findByUserId(principalA.getId())).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () ->
                transactionService.getMyTransactions(0, 20, null, principalA));
    }

    @Test
    @DisplayName("getTransactionById returns transaction when caller is source account owner")
    void getTransactionById_callerIsSender_success() {
        UUID txId = UUID.randomUUID();
        FinancialTransaction tx = new FinancialTransaction(
                txId, "TX-TRF-001", TransactionType.TRANSFER,
                accountA, accountB, new BigDecimal("200.0000"), "INR", TransactionStatus.COMPLETED, "Transfer"
        );
        when(transactionRepository.findById(txId)).thenReturn(Optional.of(tx));

        TransactionHistoryResponse res = transactionService.getTransactionById(txId, principalA);
        assertNotNull(res);
        assertEquals("DEBIT", res.getDirection());
        assertEquals("LL-2000000002", res.getCounterparty());
    }

    @Test
    @DisplayName("getTransactionById returns transaction when caller is recipient account owner")
    void getTransactionById_callerIsRecipient_success() {
        UUID txId = UUID.randomUUID();
        FinancialTransaction tx = new FinancialTransaction(
                txId, "TX-TRF-001", TransactionType.TRANSFER,
                accountA, accountB, new BigDecimal("200.0000"), "INR", TransactionStatus.COMPLETED, "Transfer"
        );
        when(transactionRepository.findById(txId)).thenReturn(Optional.of(tx));

        TransactionHistoryResponse res = transactionService.getTransactionById(txId, principalB);
        assertNotNull(res);
        assertEquals("CREDIT", res.getDirection());
        assertEquals("LL-1000000001", res.getCounterparty());
    }

    @Test
    @DisplayName("getTransactionById allows administrator access")
    void getTransactionById_callerIsAdmin_success() {
        UUID txId = UUID.randomUUID();
        FinancialTransaction tx = new FinancialTransaction(
                txId, "TX-TRF-001", TransactionType.TRANSFER,
                accountA, accountB, new BigDecimal("200.0000"), "INR", TransactionStatus.COMPLETED, "Transfer"
        );
        when(transactionRepository.findById(txId)).thenReturn(Optional.of(tx));

        TransactionHistoryResponse res = transactionService.getTransactionById(txId, adminPrincipal);
        assertNotNull(res);
        assertEquals("TX-TRF-001", res.getReferenceNumber());
    }

    @Test
    @DisplayName("getTransactionById throws AccountOwnershipException when unrelated user attempts access")
    void getTransactionById_unrelatedCaller_throwsException() {
        UUID txId = UUID.randomUUID();
        FinancialTransaction tx = new FinancialTransaction(
                txId, "TX-TRF-001", TransactionType.TRANSFER,
                accountA, accountB, new BigDecimal("200.0000"), "INR", TransactionStatus.COMPLETED, "Transfer"
        );
        when(transactionRepository.findById(txId)).thenReturn(Optional.of(tx));

        UUID unrelatedUserId = UUID.randomUUID();
        UserPrincipal unrelatedPrincipal = new UserPrincipal(unrelatedUserId, "other@ledgerline.com", "hash",
                UserRole.ROLE_USER, UserStatus.ACTIVE, List.of(new SimpleGrantedAuthority("ROLE_USER")));

        assertThrows(AccountOwnershipException.class, () ->
                transactionService.getTransactionById(txId, unrelatedPrincipal));
    }
}

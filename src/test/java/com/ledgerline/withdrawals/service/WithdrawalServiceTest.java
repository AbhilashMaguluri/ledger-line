package com.ledgerline.withdrawals.service;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.enums.AccountType;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.audit.service.AuditService;
import com.ledgerline.common.exception.AccountOwnershipException;
import com.ledgerline.common.exception.InsufficientBalanceException;
import com.ledgerline.ledger.entity.LedgerEntry;
import com.ledgerline.ledger.enums.LedgerEntryType;
import com.ledgerline.ledger.repository.LedgerEntryRepository;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.transactions.entity.FinancialTransaction;
import com.ledgerline.transactions.enums.TransactionStatus;
import com.ledgerline.transactions.enums.TransactionType;
import com.ledgerline.transactions.repository.FinancialTransactionRepository;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import com.ledgerline.users.repository.UserRepository;
import com.ledgerline.withdrawals.dto.CreateWithdrawalRequest;
import com.ledgerline.withdrawals.dto.WithdrawalResponse;
import com.ledgerline.withdrawals.entity.Withdrawal;
import com.ledgerline.withdrawals.enums.WithdrawalStatus;
import com.ledgerline.withdrawals.repository.WithdrawalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WithdrawalServiceTest {

    @Mock
    private WithdrawalRepository withdrawalRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private FinancialTransactionRepository transactionRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @Mock
    private AuditService auditService;

    @InjectMocks
    private WithdrawalService withdrawalService;

    private User customerUser;
    private User adminUser;
    private UserPrincipal customerPrincipal;
    private UserPrincipal adminPrincipal;
    private Account customerAccount;
    private Account settlementAccount;

    @BeforeEach
    void setUp() {
        UUID customerId = UUID.randomUUID();
        customerUser = new User(customerId, "alice@ledgerline.com", "hash", "Alice Customer", UserRole.ROLE_USER, UserStatus.ACTIVE);
        customerPrincipal = new UserPrincipal(customerId, "alice@ledgerline.com", "hash", UserRole.ROLE_USER, UserStatus.ACTIVE, List.of(new SimpleGrantedAuthority("ROLE_USER")));

        UUID adminId = UUID.randomUUID();
        adminUser = new User(adminId, "admin@ledgerline.com", "hash", "Admin Officer", UserRole.ROLE_ADMIN, UserStatus.ACTIVE);
        adminPrincipal = new UserPrincipal(adminId, "admin@ledgerline.com", "hash", UserRole.ROLE_ADMIN, UserStatus.ACTIVE, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        customerAccount = new Account(
                UUID.randomUUID(),
                "LL-1000000001",
                customerUser,
                AccountType.USER,
                new BigDecimal("5000.0000"),
                "INR",
                AccountStatus.ACTIVE
        );

        settlementAccount = new Account(
                UUID.randomUUID(),
                "SYSTEM_SETTLEMENT",
                null,
                AccountType.SYSTEM_SETTLEMENT,
                BigDecimal.ZERO.setScale(4),
                "INR",
                AccountStatus.ACTIVE
        );
    }

    @Test
    @DisplayName("Execute instant withdrawal successfully debits customer account and credits SYSTEM_SETTLEMENT")
    void executeWithdrawal_success() {
        CreateWithdrawalRequest request = new CreateWithdrawalRequest(customerAccount.getId(), new BigDecimal("2000.00"), "INR");

        when(accountRepository.findByIdForUpdate(customerAccount.getId())).thenReturn(Optional.of(customerAccount));
        when(accountRepository.findByAccountNumber("SYSTEM_SETTLEMENT")).thenReturn(Optional.of(settlementAccount));
        when(userRepository.findById(customerPrincipal.getId())).thenReturn(Optional.of(customerUser));
        when(transactionRepository.save(any(FinancialTransaction.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(withdrawalRepository.save(any(Withdrawal.class))).thenAnswer(invocation -> invocation.getArgument(0));

        WithdrawalResponse response = withdrawalService.executeWithdrawal(request, customerPrincipal);

        assertNotNull(response);
        assertEquals(customerAccount.getId(), response.getAccountId());
        assertEquals(new BigDecimal("2000.0000"), response.getAmount());
        assertEquals("COMPLETED", response.getStatus());
        assertEquals(customerPrincipal.getId(), response.getRequestedByUserId());
        assertNotNull(response.getTransactionId());

        // Verify customer account balance was debited
        assertEquals(new BigDecimal("3000.0000"), customerAccount.getBalance());
        verify(accountRepository).save(customerAccount);

        // Verify transaction
        ArgumentCaptor<FinancialTransaction> txCaptor = ArgumentCaptor.forClass(FinancialTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        FinancialTransaction tx = txCaptor.getValue();
        assertEquals(TransactionType.WITHDRAWAL, tx.getTransactionType());
        assertEquals(TransactionStatus.COMPLETED, tx.getStatus());
        assertEquals(customerAccount, tx.getSourceAccount());
        assertEquals(settlementAccount, tx.getDestinationAccount());
        assertEquals(new BigDecimal("2000.0000"), tx.getAmount());

        // Verify balanced double-entry ledger entries
        ArgumentCaptor<LedgerEntry> ledgerCaptor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, times(2)).save(ledgerCaptor.capture());
        List<LedgerEntry> entries = ledgerCaptor.getAllValues();

        LedgerEntry debitEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.DEBIT).findFirst().orElseThrow();
        LedgerEntry creditEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.CREDIT).findFirst().orElseThrow();

        assertEquals(customerAccount, debitEntry.getAccount(), "Debit must be against customer account");
        assertEquals(settlementAccount, creditEntry.getAccount(), "Credit must be against SYSTEM_SETTLEMENT");
        assertEquals(new BigDecimal("2000.0000"), debitEntry.getAmount());
        assertEquals(new BigDecimal("2000.0000"), creditEntry.getAmount());

        verify(auditService).logEvent(eq(customerPrincipal.getId().toString()), eq("ROLE_USER"), eq("WITHDRAWAL_COMPLETED"), eq("WITHDRAWAL"), any(), eq("COMPLETED"), isNull(), any());
    }

    @Test
    @DisplayName("Withdrawal fails when available balance is insufficient")
    void executeWithdrawal_insufficientBalance_throwsInsufficientBalanceException() {
        CreateWithdrawalRequest request = new CreateWithdrawalRequest(customerAccount.getId(), new BigDecimal("6000.00"), "INR");

        when(userRepository.findById(customerPrincipal.getId())).thenReturn(Optional.of(customerUser));
        when(accountRepository.findByIdForUpdate(customerAccount.getId())).thenReturn(Optional.of(customerAccount));

        assertThrows(InsufficientBalanceException.class, () -> withdrawalService.executeWithdrawal(request, customerPrincipal));

        // Verify balance was NOT changed
        assertEquals(new BigDecimal("5000.0000"), customerAccount.getBalance());
        verify(accountRepository, never()).save(any());
        verify(transactionRepository, never()).save(any());
        verify(ledgerEntryRepository, never()).save(any());
        verify(withdrawalRepository, never()).save(any());
    }

    @Test
    @DisplayName("Withdrawal with zero or negative amount throws IllegalArgumentException")
    void executeWithdrawal_zeroOrNegativeAmount_throwsIllegalArgumentException() {
        CreateWithdrawalRequest zeroRequest = new CreateWithdrawalRequest(customerAccount.getId(), BigDecimal.ZERO, "INR");
        assertThrows(IllegalArgumentException.class, () -> withdrawalService.executeWithdrawal(zeroRequest, customerPrincipal));

        CreateWithdrawalRequest negRequest = new CreateWithdrawalRequest(customerAccount.getId(), new BigDecimal("-50.00"), "INR");
        assertThrows(IllegalArgumentException.class, () -> withdrawalService.executeWithdrawal(negRequest, customerPrincipal));

        verify(withdrawalRepository, never()).save(any());
    }

    @Test
    @DisplayName("Withdrawal with unsupported currency throws IllegalArgumentException")
    void executeWithdrawal_unsupportedCurrency_throwsIllegalArgumentException() {
        CreateWithdrawalRequest usdRequest = new CreateWithdrawalRequest(customerAccount.getId(), new BigDecimal("100.00"), "USD");
        assertThrows(IllegalArgumentException.class, () -> withdrawalService.executeWithdrawal(usdRequest, customerPrincipal));

        verify(withdrawalRepository, never()).save(any());
    }

    @Test
    @DisplayName("Withdrawal from account owned by another customer throws AccountOwnershipException")
    void executeWithdrawal_nonOwnedAccount_throwsAccountOwnershipException() {
        User otherUser = new User(UUID.randomUUID(), "other@ledgerline.com", "hash", "Other User", UserRole.ROLE_USER, UserStatus.ACTIVE);
        Account otherAccount = new Account(UUID.randomUUID(), "LL-2000000002", otherUser, AccountType.USER, new BigDecimal("10000.0000"), "INR", AccountStatus.ACTIVE);

        CreateWithdrawalRequest request = new CreateWithdrawalRequest(otherAccount.getId(), new BigDecimal("500.00"), "INR");
        when(accountRepository.findByIdForUpdate(otherAccount.getId())).thenReturn(Optional.of(otherAccount));

        assertThrows(AccountOwnershipException.class, () -> withdrawalService.executeWithdrawal(request, customerPrincipal));
        verify(withdrawalRepository, never()).save(any());
    }

    @Test
    @DisplayName("Customer cannot view another customer's withdrawal by ID")
    void getWithdrawalById_crossCustomerAccess_throwsAccountOwnershipException() {
        UUID withdrawalId = UUID.randomUUID();
        User otherUser = new User(UUID.randomUUID(), "other@ledgerline.com", "hash", "Other User", UserRole.ROLE_USER, UserStatus.ACTIVE);
        FinancialTransaction dummyTx = new FinancialTransaction(UUID.randomUUID(), "TX-01", TransactionType.WITHDRAWAL, customerAccount, settlementAccount, new BigDecimal("100.00"), "INR", TransactionStatus.COMPLETED, "desc");
        Withdrawal otherWithdrawal = new Withdrawal(withdrawalId, customerAccount, dummyTx, new BigDecimal("100.00"), "INR", WithdrawalStatus.COMPLETED, otherUser);

        when(withdrawalRepository.findById(withdrawalId)).thenReturn(Optional.of(otherWithdrawal));

        assertThrows(AccountOwnershipException.class, () -> withdrawalService.getWithdrawalById(withdrawalId, customerPrincipal));
    }

    @Test
    @DisplayName("Administrator can view any withdrawal by ID")
    void getWithdrawalById_adminAccess_success() {
        UUID withdrawalId = UUID.randomUUID();
        FinancialTransaction dummyTx = new FinancialTransaction(UUID.randomUUID(), "TX-01", TransactionType.WITHDRAWAL, customerAccount, settlementAccount, new BigDecimal("100.00"), "INR", TransactionStatus.COMPLETED, "desc");
        Withdrawal withdrawal = new Withdrawal(withdrawalId, customerAccount, dummyTx, new BigDecimal("100.00"), "INR", WithdrawalStatus.COMPLETED, customerUser);

        when(withdrawalRepository.findById(withdrawalId)).thenReturn(Optional.of(withdrawal));

        WithdrawalResponse response = withdrawalService.getWithdrawalById(withdrawalId, adminPrincipal);

        assertNotNull(response);
        assertEquals(withdrawalId, response.getId());
    }
}


package com.ledgerline.deposits.service;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.enums.AccountType;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.audit.service.AuditService;
import com.ledgerline.common.exception.AccountOwnershipException;
import com.ledgerline.common.exception.ForbiddenException;
import com.ledgerline.deposits.dto.CreateDepositRequest;
import com.ledgerline.deposits.dto.DepositResponse;
import com.ledgerline.deposits.dto.ReviewDepositRequest;
import com.ledgerline.deposits.entity.Deposit;
import com.ledgerline.deposits.repository.DepositRepository;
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
class DepositServiceTest {

    @Mock
    private DepositRepository depositRepository;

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
    private DepositService depositService;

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
                BigDecimal.ZERO.setScale(4),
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
    @DisplayName("Submit deposit successfully sets PENDING status and logs audit event")
    void submitDeposit_success() {
        CreateDepositRequest request = new CreateDepositRequest(customerAccount.getId(), new BigDecimal("5000.00"), "INR", "UPI-12345");

        when(accountRepository.findById(customerAccount.getId())).thenReturn(Optional.of(customerAccount));
        when(userRepository.findById(customerPrincipal.getId())).thenReturn(Optional.of(customerUser));
        when(depositRepository.save(any(Deposit.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DepositResponse response = depositService.submitDeposit(request, customerPrincipal);

        assertNotNull(response);
        assertEquals(customerAccount.getId(), response.getAccountId());
        assertEquals(new BigDecimal("5000.0000"), response.getAmount());
        assertEquals("PENDING", response.getStatus());
        assertEquals("UPI-12345", response.getExternalReference());
        assertEquals(customerPrincipal.getId(), response.getRequestedByUserId());

        verify(auditService).logEvent(eq(customerPrincipal.getId().toString()), eq("ROLE_USER"), eq("DEPOSIT_REQUESTED"), eq("DEPOSIT"), any(), eq("PENDING"), isNull(), any());
    }

    @Test
    @DisplayName("Submit deposit with invalid amount throws IllegalArgumentException")
    void submitDeposit_zeroOrNegativeAmount_throwsIllegalArgumentException() {
        CreateDepositRequest zeroRequest = new CreateDepositRequest(customerAccount.getId(), BigDecimal.ZERO, "INR", null);
        assertThrows(IllegalArgumentException.class, () -> depositService.submitDeposit(zeroRequest, customerPrincipal));

        CreateDepositRequest negRequest = new CreateDepositRequest(customerAccount.getId(), new BigDecimal("-100.00"), "INR", null);
        assertThrows(IllegalArgumentException.class, () -> depositService.submitDeposit(negRequest, customerPrincipal));

        verify(depositRepository, never()).save(any());
    }

    @Test
    @DisplayName("Submit deposit to account owned by another customer throws AccountOwnershipException")
    void submitDeposit_nonOwnedAccount_throwsAccountOwnershipException() {
        User otherUser = new User(UUID.randomUUID(), "other@ledgerline.com", "hash", "Other User", UserRole.ROLE_USER, UserStatus.ACTIVE);
        Account otherAccount = new Account(UUID.randomUUID(), "LL-2000000002", otherUser, AccountType.USER, BigDecimal.ZERO.setScale(4), "INR", AccountStatus.ACTIVE);

        CreateDepositRequest request = new CreateDepositRequest(otherAccount.getId(), new BigDecimal("1000.00"), "INR", null);
        when(accountRepository.findById(otherAccount.getId())).thenReturn(Optional.of(otherAccount));

        assertThrows(AccountOwnershipException.class, () -> depositService.submitDeposit(request, customerPrincipal));
        verify(depositRepository, never()).save(any());
    }

    @Test
    @DisplayName("Approve deposit credits customer account and generates balanced double-entry ledger entries")
    void approveDeposit_success() {
        UUID depositId = UUID.randomUUID();
        Deposit deposit = new Deposit(depositId, customerAccount, new BigDecimal("2500.0000"), "INR", "REF-99", customerUser);

        when(depositRepository.findByIdForUpdate(depositId)).thenReturn(Optional.of(deposit));
        when(userRepository.findById(adminPrincipal.getId())).thenReturn(Optional.of(adminUser));
        when(accountRepository.findByIdForUpdate(customerAccount.getId())).thenReturn(Optional.of(customerAccount));
        when(accountRepository.findByAccountNumber("SYSTEM_SETTLEMENT")).thenReturn(Optional.of(settlementAccount));
        when(transactionRepository.save(any(FinancialTransaction.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(depositRepository.save(any(Deposit.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DepositResponse response = depositService.approveDeposit(depositId, adminPrincipal);

        assertNotNull(response);
        assertEquals("APPROVED", response.getStatus());
        assertEquals(adminPrincipal.getId(), response.getReviewedByUserId());
        assertNotNull(response.getReviewedAt());
        assertNotNull(response.getTransactionId());

        // Verify account balance was credited
        assertEquals(new BigDecimal("2500.0000"), customerAccount.getBalance());
        verify(accountRepository).save(customerAccount);

        // Verify transaction creation
        ArgumentCaptor<FinancialTransaction> txCaptor = ArgumentCaptor.forClass(FinancialTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        FinancialTransaction createdTx = txCaptor.getValue();
        assertEquals(TransactionType.DEPOSIT, createdTx.getTransactionType());
        assertEquals(TransactionStatus.COMPLETED, createdTx.getStatus());
        assertEquals(new BigDecimal("2500.0000"), createdTx.getAmount());
        assertEquals(settlementAccount, createdTx.getSourceAccount());
        assertEquals(customerAccount, createdTx.getDestinationAccount());

        // Verify balanced double-entry ledger entries
        ArgumentCaptor<LedgerEntry> ledgerCaptor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, times(2)).save(ledgerCaptor.capture());
        List<LedgerEntry> entries = ledgerCaptor.getAllValues();

        LedgerEntry debitEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.DEBIT).findFirst().orElse(null);
        LedgerEntry creditEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.CREDIT).findFirst().orElse(null);

        assertNotNull(debitEntry, "Debit entry must exist");
        assertNotNull(creditEntry, "Credit entry must exist");
        assertEquals(settlementAccount, debitEntry.getAccount(), "Debit must be against SYSTEM_SETTLEMENT");
        assertEquals(customerAccount, creditEntry.getAccount(), "Credit must be against customer account");
        assertEquals(new BigDecimal("2500.0000"), debitEntry.getAmount());
        assertEquals(new BigDecimal("2500.0000"), creditEntry.getAmount());

        verify(auditService).logEvent(eq(adminPrincipal.getId().toString()), eq("ROLE_ADMIN"), eq("DEPOSIT_APPROVED"), eq("DEPOSIT"), eq(depositId.toString()), eq("APPROVED"), isNull(), any());
    }

    @Test
    @DisplayName("Self-approval is blocked: Administrator cannot approve their own deposit request")
    void approveDeposit_selfApproval_throwsForbiddenException() {
        UUID depositId = UUID.randomUUID();
        Account adminPersonalAccount = new Account(UUID.randomUUID(), "LL-ADMIN-01", adminUser, AccountType.USER, BigDecimal.ZERO.setScale(4), "INR", AccountStatus.ACTIVE);
        Deposit selfDeposit = new Deposit(depositId, adminPersonalAccount, new BigDecimal("1000.0000"), "INR", null, adminUser);

        when(depositRepository.findByIdForUpdate(depositId)).thenReturn(Optional.of(selfDeposit));

        assertThrows(ForbiddenException.class, () -> depositService.approveDeposit(depositId, adminPrincipal));

        verify(accountRepository, never()).save(any());
        verify(transactionRepository, never()).save(any());
        verify(ledgerEntryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Reject deposit marks status REJECTED without modifying balance or creating ledger entries")
    void rejectDeposit_success_noFinancialChanges() {
        UUID depositId = UUID.randomUUID();
        Deposit deposit = new Deposit(depositId, customerAccount, new BigDecimal("3000.0000"), "INR", "REF-88", customerUser);
        ReviewDepositRequest reviewRequest = new ReviewDepositRequest("Invalid transaction reference");

        when(depositRepository.findByIdForUpdate(depositId)).thenReturn(Optional.of(deposit));
        when(userRepository.findById(adminPrincipal.getId())).thenReturn(Optional.of(adminUser));
        when(depositRepository.save(any(Deposit.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DepositResponse response = depositService.rejectDeposit(depositId, reviewRequest, adminPrincipal);

        assertNotNull(response);
        assertEquals("REJECTED", response.getStatus());
        assertEquals("Invalid transaction reference", response.getRejectionReason());
        assertEquals(adminPrincipal.getId(), response.getReviewedByUserId());

        // Zero balance changes and zero ledger records
        assertEquals(BigDecimal.ZERO.setScale(4), customerAccount.getBalance());
        verify(accountRepository, never()).save(any());
        verify(transactionRepository, never()).save(any());
        verify(ledgerEntryRepository, never()).save(any());

        verify(auditService).logEvent(eq(adminPrincipal.getId().toString()), eq("ROLE_ADMIN"), eq("DEPOSIT_REJECTED"), eq("DEPOSIT"), eq(depositId.toString()), eq("REJECTED"), isNull(), any());
    }

    @Test
    @DisplayName("Customer cannot view another customer's deposit request")
    void getDepositById_crossCustomerAccess_throwsAccountOwnershipException() {
        UUID depositId = UUID.randomUUID();
        User otherUser = new User(UUID.randomUUID(), "other@ledgerline.com", "hash", "Other User", UserRole.ROLE_USER, UserStatus.ACTIVE);
        Deposit otherDeposit = new Deposit(depositId, customerAccount, new BigDecimal("500.0000"), "INR", null, otherUser);

        when(depositRepository.findById(depositId)).thenReturn(Optional.of(otherDeposit));

        assertThrows(AccountOwnershipException.class, () -> depositService.getDepositById(depositId, customerPrincipal));
    }

    @Test
    @DisplayName("Administrator can view any customer's deposit request")
    void getDepositById_adminAccess_success() {
        UUID depositId = UUID.randomUUID();
        Deposit customerDeposit = new Deposit(depositId, customerAccount, new BigDecimal("500.0000"), "INR", null, customerUser);

        when(depositRepository.findById(depositId)).thenReturn(Optional.of(customerDeposit));

        DepositResponse response = depositService.getDepositById(depositId, adminPrincipal);

        assertNotNull(response);
        assertEquals(depositId, response.getId());
    }
}


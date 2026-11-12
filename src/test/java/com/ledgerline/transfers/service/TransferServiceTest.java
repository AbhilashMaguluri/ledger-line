package com.ledgerline.transfers.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.enums.AccountType;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.audit.service.AuditService;
import com.ledgerline.common.exception.AccountOwnershipException;
import com.ledgerline.common.exception.IdempotencyPayloadMismatchException;
import com.ledgerline.common.exception.InsufficientBalanceException;
import com.ledgerline.idempotency.entity.IdempotencyRecord;
import com.ledgerline.idempotency.enums.IdempotencyStatus;
import com.ledgerline.idempotency.service.IdempotencyService;
import com.ledgerline.ledger.entity.LedgerEntry;
import com.ledgerline.ledger.enums.LedgerEntryType;
import com.ledgerline.ledger.repository.LedgerEntryRepository;
import com.ledgerline.security.UserPrincipal;
import com.ledgerline.transactions.entity.FinancialTransaction;
import com.ledgerline.transactions.enums.TransactionStatus;
import com.ledgerline.transactions.enums.TransactionType;
import com.ledgerline.transactions.repository.FinancialTransactionRepository;
import com.ledgerline.transfers.dto.CreateTransferRequest;
import com.ledgerline.transfers.dto.TransferResponse;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import com.ledgerline.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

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

    @Mock
    private IdempotencyService idempotencyService;

    private ObjectMapper objectMapper;
    private TransferService transferService;

    private User senderUser;
    private User recipientUser;
    private User adminUser;
    private UserPrincipal senderPrincipal;
    private UserPrincipal adminPrincipal;
    private Account senderAccount;
    private Account recipientAccount;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();

        transferService = new TransferService(
                accountRepository,
                userRepository,
                transactionRepository,
                ledgerEntryRepository,
                auditService,
                idempotencyService,
                objectMapper
        );

        UUID senderUserId = UUID.randomUUID();
        senderUser = new User(senderUserId, "sender@ledgerline.com", "hash", "Sender User", UserRole.ROLE_USER, UserStatus.ACTIVE);
        senderPrincipal = new UserPrincipal(senderUserId, "sender@ledgerline.com", "hash", UserRole.ROLE_USER, UserStatus.ACTIVE, List.of(new SimpleGrantedAuthority("ROLE_USER")));

        UUID recipientUserId = UUID.randomUUID();
        recipientUser = new User(recipientUserId, "recipient@ledgerline.com", "hash", "Recipient User", UserRole.ROLE_USER, UserStatus.ACTIVE);

        UUID adminId = UUID.randomUUID();
        adminUser = new User(adminId, "admin@ledgerline.com", "hash", "Admin User", UserRole.ROLE_ADMIN, UserStatus.ACTIVE);
        adminPrincipal = new UserPrincipal(adminId, "admin@ledgerline.com", "hash", UserRole.ROLE_ADMIN, UserStatus.ACTIVE, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        senderAccount = new Account(
                UUID.randomUUID(),
                "LL-1000000001",
                senderUser,
                AccountType.USER,
                new BigDecimal("5000.0000"),
                "INR",
                AccountStatus.ACTIVE
        );

        recipientAccount = new Account(
                UUID.randomUUID(),
                "LL-2000000002",
                recipientUser,
                AccountType.USER,
                new BigDecimal("1000.0000"),
                "INR",
                AccountStatus.ACTIVE
        );
    }

    @Test
    @DisplayName("Execute internal transfer successfully debits sender, credits recipient, and writes balanced ledger")
    void executeTransfer_success() {
        CreateTransferRequest request = new CreateTransferRequest(
                senderAccount.getId(),
                recipientAccount.getId(),
                new BigDecimal("1500.00"),
                "INR",
                "Rent payment"
        );

        when(accountRepository.findById(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));
        when(accountRepository.findByIdForUpdate(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(accountRepository.findByIdForUpdate(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));
        when(transactionRepository.save(any(FinancialTransaction.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TransferResponse response = transferService.executeTransfer(request, null, senderPrincipal);

        assertNotNull(response);
        assertEquals(senderAccount.getId(), response.getSourceAccountId());
        assertEquals(recipientAccount.getId(), response.getDestinationAccountId());
        assertEquals(new BigDecimal("1500.0000"), response.getAmount());
        assertEquals("COMPLETED", response.getStatus());

        // Verify balances updated
        assertEquals(new BigDecimal("3500.0000"), senderAccount.getBalance());
        assertEquals(new BigDecimal("2500.0000"), recipientAccount.getBalance());
        verify(accountRepository).save(senderAccount);
        verify(accountRepository).save(recipientAccount);

        // Verify double-entry ledger
        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, times(2)).save(captor.capture());
        List<LedgerEntry> entries = captor.getAllValues();

        LedgerEntry debitEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.DEBIT).findFirst().orElseThrow();
        LedgerEntry creditEntry = entries.stream().filter(e -> e.getEntryType() == LedgerEntryType.CREDIT).findFirst().orElseThrow();

        assertEquals(senderAccount, debitEntry.getAccount(), "Debit must be on sender account");
        assertEquals(recipientAccount, creditEntry.getAccount(), "Credit must be on recipient account");
        assertEquals(new BigDecimal("1500.0000"), debitEntry.getAmount());
        assertEquals(new BigDecimal("1500.0000"), creditEntry.getAmount());

        verify(auditService).logEvent(eq(senderPrincipal.getId().toString()), eq("ROLE_USER"), eq("TRANSFER_COMPLETED"), eq("TRANSACTION"), any(), eq("COMPLETED"), isNull(), any());
    }

    @Test
    @DisplayName("Execute internal transfer resolving destination by account number")
    void executeTransfer_byAccountNumber_success() {
        CreateTransferRequest request = new CreateTransferRequest(
                senderAccount.getId(),
                recipientAccount.getAccountNumber(),
                new BigDecimal("500.00"),
                "INR",
                "Dinner split"
        );

        when(accountRepository.findByAccountNumber(recipientAccount.getAccountNumber())).thenReturn(Optional.of(recipientAccount));
        when(accountRepository.findByIdForUpdate(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(accountRepository.findByIdForUpdate(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));
        when(transactionRepository.save(any(FinancialTransaction.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TransferResponse response = transferService.executeTransfer(request, null, senderPrincipal);

        assertNotNull(response);
        assertEquals(new BigDecimal("4500.0000"), senderAccount.getBalance());
        assertEquals(new BigDecimal("1500.0000"), recipientAccount.getBalance());
    }

    @Test
    @DisplayName("Transfer fails when sender has insufficient funds")
    void executeTransfer_insufficientFunds_throwsInsufficientBalanceException() {
        CreateTransferRequest request = new CreateTransferRequest(
                senderAccount.getId(),
                recipientAccount.getId(),
                new BigDecimal("6000.00"),
                "INR",
                "Exceeds balance"
        );

        when(accountRepository.findById(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));
        when(accountRepository.findByIdForUpdate(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(accountRepository.findByIdForUpdate(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));

        assertThrows(InsufficientBalanceException.class, () -> transferService.executeTransfer(request, null, senderPrincipal));

        // Verify balances were not changed
        assertEquals(new BigDecimal("5000.0000"), senderAccount.getBalance());
        assertEquals(new BigDecimal("1000.0000"), recipientAccount.getBalance());
        verify(transactionRepository, never()).save(any());
        verify(ledgerEntryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Transfer to the same account is rejected")
    void executeTransfer_sameAccount_throwsIllegalArgumentException() {
        CreateTransferRequest request = new CreateTransferRequest(
                senderAccount.getId(),
                senderAccount.getId(),
                new BigDecimal("100.00"),
                "INR",
                "Self transfer"
        );

        when(accountRepository.findById(senderAccount.getId())).thenReturn(Optional.of(senderAccount));

        assertThrows(IllegalArgumentException.class, () -> transferService.executeTransfer(request, null, senderPrincipal));
        verify(accountRepository, never()).findByIdForUpdate(any());
    }

    @Test
    @DisplayName("Transfer from non-owned account throws AccountOwnershipException")
    void executeTransfer_nonOwnedSource_throwsAccountOwnershipException() {
        CreateTransferRequest request = new CreateTransferRequest(
                recipientAccount.getId(), // sender tries to send from recipient's account
                senderAccount.getId(),
                new BigDecimal("100.00"),
                "INR",
                "Unauthorized transfer"
        );

        when(accountRepository.findById(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(accountRepository.findByIdForUpdate(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(accountRepository.findByIdForUpdate(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));

        assertThrows(AccountOwnershipException.class, () -> transferService.executeTransfer(request, null, senderPrincipal));
        verify(transactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Transfer from non-active source account throws IllegalStateException")
    void executeTransfer_nonActiveSource_throwsIllegalStateException() {
        senderAccount.setStatus(AccountStatus.FROZEN);

        CreateTransferRequest request = new CreateTransferRequest(
                senderAccount.getId(),
                recipientAccount.getId(),
                new BigDecimal("100.00"),
                "INR",
                "Frozen transfer"
        );

        when(accountRepository.findById(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));
        when(accountRepository.findByIdForUpdate(senderAccount.getId())).thenReturn(Optional.of(senderAccount));
        when(accountRepository.findByIdForUpdate(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));

        assertThrows(IllegalStateException.class, () -> transferService.executeTransfer(request, null, senderPrincipal));
        verify(transactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Transfer with zero or negative amount throws IllegalArgumentException")
    void executeTransfer_invalidAmount_throwsIllegalArgumentException() {
        CreateTransferRequest zeroReq = new CreateTransferRequest(senderAccount.getId(), recipientAccount.getId(), BigDecimal.ZERO, "INR", "Zero");
        assertThrows(IllegalArgumentException.class, () -> transferService.executeTransfer(zeroReq, null, senderPrincipal));

        CreateTransferRequest negReq = new CreateTransferRequest(senderAccount.getId(), recipientAccount.getId(), new BigDecimal("-10.00"), "INR", "Negative");
        assertThrows(IllegalArgumentException.class, () -> transferService.executeTransfer(negReq, null, senderPrincipal));
    }

    @Test
    @DisplayName("Idempotent replay with matching key and payload returns cached response without moving funds twice")
    void executeTransfer_idempotentReplay_returnsCachedResponse() throws Exception {
        String key = "idem-key-123";
        CreateTransferRequest request = new CreateTransferRequest(
                senderAccount.getId(),
                recipientAccount.getId(),
                new BigDecimal("500.00"),
                "INR",
                "Split bill"
        );

        when(accountRepository.findById(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));

        TransferResponse cached = new TransferResponse(
                UUID.randomUUID(),
                "TX-TRF-CACHED0001",
                senderAccount.getId(),
                senderAccount.getAccountNumber(),
                recipientAccount.getId(),
                recipientAccount.getAccountNumber(),
                new BigDecimal("500.0000"),
                "INR",
                "COMPLETED",
                "Split bill",
                Instant.now(),
                Instant.now()
        );
        String cachedJson = objectMapper.writeValueAsString(cached);

        IdempotencyRecord record = new IdempotencyRecord(
                UUID.randomUUID(),
                key,
                senderUser,
                "/api/transfers",
                "hash-123",
                IdempotencyStatus.COMPLETED,
                Instant.now().plusSeconds(172800)
        );
        record.setResponseBody(cachedJson);
        record.setResponseStatus(201);

        when(idempotencyService.computeSha256(anyString())).thenReturn("hash-123");
        when(idempotencyService.startOrCheck(eq(key), any(), eq("/api/transfers"), eq("hash-123"))).thenReturn(com.ledgerline.idempotency.service.IdempotencyResult.cached(record));

        TransferResponse response = transferService.executeTransfer(request, key, senderPrincipal);

        assertNotNull(response);
        assertEquals("TX-TRF-CACHED0001", response.getReferenceNumber());

        // Verify account rows were NEVER locked and NEVER updated
        verify(accountRepository, never()).findByIdForUpdate(any());
        verify(accountRepository, never()).save(any());
        verify(transactionRepository, never()).save(any());
        verify(ledgerEntryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Idempotent key reused with differing payload throws IdempotencyPayloadMismatchException")
    void executeTransfer_idempotentPayloadMismatch_throwsException() {
        String key = "idem-key-123";
        CreateTransferRequest request = new CreateTransferRequest(
                senderAccount.getId(),
                recipientAccount.getId(),
                new BigDecimal("500.00"),
                "INR",
                "Split bill"
        );

        when(accountRepository.findById(recipientAccount.getId())).thenReturn(Optional.of(recipientAccount));
        when(idempotencyService.computeSha256(anyString())).thenReturn("new-hash");
        when(idempotencyService.startOrCheck(eq(key), any(), eq("/api/transfers"), eq("new-hash"))).thenThrow(new IdempotencyPayloadMismatchException("Idempotency key reused with different request payload"));

        assertThrows(IdempotencyPayloadMismatchException.class, () -> transferService.executeTransfer(request, key, senderPrincipal));
        verify(accountRepository, never()).findByIdForUpdate(any());
    }

    @Test
    @DisplayName("Customer can view their own transfers")
    void getMyTransfers_success() {
        FinancialTransaction tx = new FinancialTransaction(
                UUID.randomUUID(),
                "TX-TRF-001",
                TransactionType.TRANSFER,
                senderAccount,
                recipientAccount,
                new BigDecimal("100.0000"),
                "INR",
                TransactionStatus.COMPLETED,
                "Transfer"
        );

        when(transactionRepository.findTransfersByUserId(senderPrincipal.getId())).thenReturn(List.of(tx));

        List<TransferResponse> list = transferService.getMyTransfers(senderPrincipal);
        assertEquals(1, list.size());
        assertEquals("TX-TRF-001", list.get(0).getReferenceNumber());
    }

    @Test
    @DisplayName("Customer cannot view another customer's transfer")
    void getTransferById_crossCustomerAccess_throwsAccountOwnershipException() {
        UUID txId = UUID.randomUUID();
        User thirdParty = new User(UUID.randomUUID(), "third@ledgerline.com", "hash", "Third", UserRole.ROLE_USER, UserStatus.ACTIVE);
        Account thirdPartyAcc = new Account(UUID.randomUUID(), "LL-3333333333", thirdParty, AccountType.USER, BigDecimal.TEN, "INR", AccountStatus.ACTIVE);

        FinancialTransaction tx = new FinancialTransaction(
                txId,
                "TX-TRF-OTHER",
                TransactionType.TRANSFER,
                thirdPartyAcc,
                recipientAccount,
                new BigDecimal("10.00"),
                "INR",
                TransactionStatus.COMPLETED,
                "Other transfer"
        );

        when(transactionRepository.findById(txId)).thenReturn(Optional.of(tx));

        assertThrows(AccountOwnershipException.class, () -> transferService.getTransferById(txId, senderPrincipal));
    }

    @Test
    @DisplayName("Administrator can view any transfer by ID")
    void getTransferById_adminAccess_success() {
        UUID txId = UUID.randomUUID();
        FinancialTransaction tx = new FinancialTransaction(
                txId,
                "TX-TRF-001",
                TransactionType.TRANSFER,
                senderAccount,
                recipientAccount,
                new BigDecimal("100.0000"),
                "INR",
                TransactionStatus.COMPLETED,
                "Transfer"
        );

        when(transactionRepository.findById(txId)).thenReturn(Optional.of(tx));

        TransferResponse res = transferService.getTransferById(txId, adminPrincipal);
        assertNotNull(res);
        assertEquals("TX-TRF-001", res.getReferenceNumber());
    }

    @Test
    @DisplayName("Transfer to SYSTEM_SETTLEMENT destination is rejected with IllegalArgumentException")
    void executeTransfer_toSettlementAccount_throwsException() {
        Account settlementAccount = new Account(
                UUID.randomUUID(),
                "SYSTEM-SETTLEMENT-0001",
                null,
                AccountType.SYSTEM_SETTLEMENT,
                new BigDecimal("1000000.0000"),
                "INR",
                AccountStatus.ACTIVE
        );

        CreateTransferRequest request = new CreateTransferRequest(
                senderAccount.getId(),
                settlementAccount.getId(),
                new BigDecimal("500.00"),
                "INR",
                "Settlement transfer attempt"
        );

        when(accountRepository.findById(settlementAccount.getId())).thenReturn(Optional.of(settlementAccount));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                transferService.executeTransfer(request, null, senderPrincipal));

        assertTrue(ex.getMessage().contains("Destination account must be a valid customer account"));
    }
}


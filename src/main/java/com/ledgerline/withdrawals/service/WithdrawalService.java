package com.ledgerline.withdrawals.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.audit.service.AuditService;
import com.ledgerline.common.exception.AccountOwnershipException;
import com.ledgerline.common.exception.InsufficientBalanceException;
import com.ledgerline.common.exception.ResourceNotFoundException;
import com.ledgerline.idempotency.service.IdempotencyResult;
import com.ledgerline.idempotency.service.IdempotencyService;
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
import com.ledgerline.users.repository.UserRepository;
import com.ledgerline.withdrawals.dto.CreateWithdrawalRequest;
import com.ledgerline.withdrawals.dto.WithdrawalResponse;
import com.ledgerline.withdrawals.entity.Withdrawal;
import com.ledgerline.withdrawals.enums.WithdrawalStatus;
import com.ledgerline.withdrawals.repository.WithdrawalRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class WithdrawalService {

    private static final Logger log = LoggerFactory.getLogger(WithdrawalService.class);
    private static final String SYSTEM_SETTLEMENT_ACCOUNT_NUMBER = "SYSTEM_SETTLEMENT";
    private static final String SUPPORTED_CURRENCY = "INR";

    private final WithdrawalRepository withdrawalRepository;
    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final FinancialTransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final AuditService auditService;
    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    @Autowired
    public WithdrawalService(WithdrawalRepository withdrawalRepository,
                             AccountRepository accountRepository,
                             UserRepository userRepository,
                             FinancialTransactionRepository transactionRepository,
                             LedgerEntryRepository ledgerEntryRepository,
                             AuditService auditService,
                             IdempotencyService idempotencyService,
                             ObjectMapper objectMapper) {
        this.withdrawalRepository = withdrawalRepository;
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.auditService = auditService;
        this.idempotencyService = idempotencyService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
    }

    public WithdrawalService(WithdrawalRepository withdrawalRepository,
                             AccountRepository accountRepository,
                             UserRepository userRepository,
                             FinancialTransactionRepository transactionRepository,
                             LedgerEntryRepository ledgerEntryRepository,
                             AuditService auditService) {
        this(withdrawalRepository, accountRepository, userRepository, transactionRepository, ledgerEntryRepository, auditService, null, new ObjectMapper().findAndRegisterModules());
    }

    @Transactional
    public WithdrawalResponse executeWithdrawal(CreateWithdrawalRequest request, String idempotencyKeyHeader, UserPrincipal principal) {
        String idempotencyKey = (idempotencyKeyHeader != null && !idempotencyKeyHeader.isBlank())
                ? idempotencyKeyHeader.trim()
                : (request.getIdempotencyKey() != null && !request.getIdempotencyKey().isBlank())
                ? request.getIdempotencyKey().trim()
                : null;

        BigDecimal normalizedAmount = request.getAmount() != null
                ? request.getAmount().setScale(4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        String currency = (request.getCurrency() != null && !request.getCurrency().isBlank())
                ? request.getCurrency().trim().toUpperCase()
                : SUPPORTED_CURRENCY;

        String canonicalPayload = String.format("acc:%s|amt:%s|curr:%s",
                request.getAccountId(), normalizedAmount.toPlainString(), currency);
        String payloadHash = idempotencyService != null ? idempotencyService.computeSha256(canonicalPayload) : null;

        if (idempotencyKey != null && idempotencyService != null) {
            User user = userRepository.findById(principal.getId()).orElse(null);
            IdempotencyResult result = idempotencyService.startOrCheck(idempotencyKey, user, "/api/withdrawals", payloadHash);
            if (result.isCached()) {
                try {
                    log.info("Returning cached withdrawal response for idempotency key: {}", idempotencyKey);
                    return objectMapper.readValue(result.getCachedRecord().getResponseBody(), WithdrawalResponse.class);
                } catch (Exception e) {
                    log.error("Failed to deserialize cached withdrawal response", e);
                }
            }
        }

        try {
            if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Withdrawal amount must be greater than zero");
            }

            if (!SUPPORTED_CURRENCY.equalsIgnoreCase(currency)) {
                throw new IllegalArgumentException("Only " + SUPPORTED_CURRENCY + " currency is supported for withdrawals");
            }

            // Acquire exclusive pessimistic write lock on the customer's account row immediately
            Account lockedAccount = accountRepository.findByIdForUpdate(request.getAccountId())
                    .orElseThrow(() -> new ResourceNotFoundException("Account not found with ID: " + request.getAccountId()));

            // Validate account ownership
            if (lockedAccount.getUser() == null || !lockedAccount.getUser().getId().equals(principal.getId())) {
                throw new AccountOwnershipException("Access denied: You do not have ownership of account " + request.getAccountId());
            }

            // Validate account status
            if (lockedAccount.getStatus() != AccountStatus.ACTIVE) {
                throw new IllegalStateException("Cannot withdraw from non-active account. Current status: " + lockedAccount.getStatus());
            }

            User user = userRepository.findById(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + principal.getId()));

            // Under lock: validate sufficient available balance (zero overdraft tolerance)
            if (lockedAccount.getBalance().compareTo(normalizedAmount) < 0) {
                throw new InsufficientBalanceException("Insufficient funds for withdrawal. Available balance: "
                        + lockedAccount.getBalance() + ", Requested amount: " + normalizedAmount);
            }

            // Deduct balance immediately
            lockedAccount.setBalance(lockedAccount.getBalance().subtract(normalizedAmount));
            accountRepository.save(lockedAccount);

            // Fetch SYSTEM_SETTLEMENT account
            Account settlementAccount = accountRepository.findByAccountNumber(SYSTEM_SETTLEMENT_ACCOUNT_NUMBER)
                    .orElseThrow(() -> new ResourceNotFoundException("System settlement account not found: " + SYSTEM_SETTLEMENT_ACCOUNT_NUMBER));

            // Create completed FinancialTransaction
            String refNumber = "TX-WTH-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
            FinancialTransaction transaction = new FinancialTransaction(
                    UUID.randomUUID(),
                    refNumber,
                    TransactionType.WITHDRAWAL,
                    lockedAccount,
                    settlementAccount,
                    normalizedAmount,
                    currency,
                    TransactionStatus.COMPLETED,
                    "Instant withdrawal from account " + lockedAccount.getAccountNumber()
            );
            transaction.setCompletedAt(Instant.now());
            FinancialTransaction savedTransaction = transactionRepository.save(transaction);

            // Create balanced double-entry ledger records
            LedgerEntry debitEntry = new LedgerEntry(
                    UUID.randomUUID(),
                    savedTransaction,
                    lockedAccount,
                    LedgerEntryType.DEBIT,
                    normalizedAmount
            );

            LedgerEntry creditEntry = new LedgerEntry(
                    UUID.randomUUID(),
                    savedTransaction,
                    settlementAccount,
                    LedgerEntryType.CREDIT,
                    normalizedAmount
            );

            ledgerEntryRepository.save(debitEntry);
            ledgerEntryRepository.save(creditEntry);

            // Persist Withdrawal record
            Withdrawal withdrawal = new Withdrawal(
                    UUID.randomUUID(),
                    lockedAccount,
                    savedTransaction,
                    normalizedAmount,
                    currency,
                    WithdrawalStatus.COMPLETED,
                    user
            );
            Withdrawal savedWithdrawal = withdrawalRepository.save(withdrawal);

            // Record audit event
            auditService.logEvent(
                    principal.getId().toString(),
                    principal.getRole().name(),
                    "WITHDRAWAL_COMPLETED",
                    "WITHDRAWAL",
                    savedWithdrawal.getId().toString(),
                    "COMPLETED",
                    null,
                    "Instant withdrawal of " + normalizedAmount + " " + currency + " from account "
                            + lockedAccount.getAccountNumber() + " with reference " + refNumber
            );

            log.info("Instant withdrawal [{}] processed for user [{}] from account [{}] amount [{}] with reference [{}]",
                    savedWithdrawal.getId(), user.getEmail(), lockedAccount.getAccountNumber(), normalizedAmount, refNumber);

            WithdrawalResponse response = WithdrawalResponse.fromEntity(savedWithdrawal);

            if (idempotencyKey != null && idempotencyService != null) {
                try {
                    String responseJson = objectMapper.writeValueAsString(response);
                    idempotencyService.completeOperation(idempotencyKey, 201, responseJson);
                } catch (Exception e) {
                    log.error("Failed to serialize withdrawal response for idempotency", e);
                }
            }

            return response;
        } catch (RuntimeException ex) {
            if (idempotencyKey != null && idempotencyService != null) {
                idempotencyService.failOperation(idempotencyKey);
            }
            throw ex;
        }
    }

    @Transactional
    public WithdrawalResponse executeWithdrawal(CreateWithdrawalRequest request, UserPrincipal principal) {
        return executeWithdrawal(request, null, principal);
    }

    @Transactional(readOnly = true)
    public List<WithdrawalResponse> getMyWithdrawals(UserPrincipal principal) {
        return withdrawalRepository.findByRequestedByUserIdOrderByCreatedAtDesc(principal.getId())
                .stream()
                .map(WithdrawalResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public WithdrawalResponse getWithdrawalById(UUID id, UserPrincipal principal) {
        Withdrawal withdrawal = withdrawalRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Withdrawal record not found with ID: " + id));

        if (principal.getRole() != UserRole.ROLE_ADMIN && !withdrawal.getRequestedByUser().getId().equals(principal.getId())) {
            throw new AccountOwnershipException("Access denied: You can only view your own withdrawal records");
        }

        return WithdrawalResponse.fromEntity(withdrawal);
    }
}

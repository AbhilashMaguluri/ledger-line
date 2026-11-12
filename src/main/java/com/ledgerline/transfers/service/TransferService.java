package com.ledgerline.transfers.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.enums.AccountType;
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
import com.ledgerline.transfers.dto.CreateTransferRequest;
import com.ledgerline.transfers.dto.TransferResponse;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);
    private static final String SUPPORTED_CURRENCY = "INR";

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final FinancialTransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final AuditService auditService;
    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    public TransferService(AccountRepository accountRepository,
                           UserRepository userRepository,
                           FinancialTransactionRepository transactionRepository,
                           LedgerEntryRepository ledgerEntryRepository,
                           AuditService auditService,
                           IdempotencyService idempotencyService,
                           ObjectMapper objectMapper) {
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.auditService = auditService;
        this.idempotencyService = idempotencyService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
    }

    @Transactional
    public TransferResponse executeTransfer(CreateTransferRequest request, String idempotencyKeyHeader, UserPrincipal principal) {
        // 1. Resolve idempotency key (header takes precedence over body)
        String idempotencyKey = (idempotencyKeyHeader != null && !idempotencyKeyHeader.isBlank())
                ? idempotencyKeyHeader.trim()
                : (request.getIdempotencyKey() != null && !request.getIdempotencyKey().isBlank())
                ? request.getIdempotencyKey().trim()
                : null;

        // 2. Validate transfer amount
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Transfer amount must be greater than zero");
        }

        // 3. Validate currency
        String currency = (request.getCurrency() != null && !request.getCurrency().isBlank())
                ? request.getCurrency().trim().toUpperCase()
                : SUPPORTED_CURRENCY;

        if (!SUPPORTED_CURRENCY.equalsIgnoreCase(currency)) {
            throw new IllegalArgumentException("Only " + SUPPORTED_CURRENCY + " currency is supported for internal transfers");
        }

        BigDecimal normalizedAmount = request.getAmount().setScale(4, RoundingMode.HALF_UP);

        // 4. Resolve destination account identity
        Account preflightDest;
        if (request.getDestinationAccountId() != null) {
            preflightDest = accountRepository.findById(request.getDestinationAccountId())
                    .orElseThrow(() -> new ResourceNotFoundException("Destination account not found with ID: " + request.getDestinationAccountId()));
        } else if (request.getDestinationAccountNumber() != null && !request.getDestinationAccountNumber().isBlank()) {
            preflightDest = accountRepository.findByAccountNumber(request.getDestinationAccountNumber().trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Destination account not found with account number: " + request.getDestinationAccountNumber()));
        } else {
            throw new IllegalArgumentException("Destination account ID or destination account number must be provided");
        }

        if (preflightDest.getAccountType() != AccountType.USER) {
            throw new IllegalArgumentException("Destination account must be a valid customer account");
        }

        UUID sourceAccountId = request.getSourceAccountId();
        UUID destinationAccountId = preflightDest.getId();

        // 5. Reject transfers to the same account
        if (sourceAccountId.equals(destinationAccountId)) {
            throw new IllegalArgumentException("Cannot transfer funds to the same account");
        }

        // 6. Compute canonical payload hash for idempotency validation
        String canonicalPayload = String.format("src:%s|dest:%s|amt:%s|curr:%s",
                sourceAccountId, destinationAccountId, normalizedAmount.toPlainString(), currency);
        String payloadHash = idempotencyService.computeSha256(canonicalPayload);

        // 7. Check or acquire idempotency lease
        if (idempotencyKey != null) {
            User user = userRepository.findById(principal.getId()).orElse(null);
            IdempotencyResult result = idempotencyService.startOrCheck(idempotencyKey, user, "/api/transfers", payloadHash);
            if (result.isCached()) {
                try {
                    log.info("Returning cached transfer response for idempotency key: {}", idempotencyKey);
                    return objectMapper.readValue(result.getCachedRecord().getResponseBody(), TransferResponse.class);
                } catch (JsonProcessingException e) {
                    log.error("Failed to deserialize cached response body for idempotency key: {}", idempotencyKey, e);
                }
            }
        }

        try {
            // 8. Deterministic pessimistic locking order to prevent circular deadlocks
            UUID firstLockId = sourceAccountId.compareTo(destinationAccountId) < 0 ? sourceAccountId : destinationAccountId;
            UUID secondLockId = sourceAccountId.compareTo(destinationAccountId) < 0 ? destinationAccountId : sourceAccountId;

            Account firstLocked = accountRepository.findByIdForUpdate(firstLockId)
                    .orElseThrow(() -> new ResourceNotFoundException("Account not found with ID: " + firstLockId));
            Account secondLocked = accountRepository.findByIdForUpdate(secondLockId)
                    .orElseThrow(() -> new ResourceNotFoundException("Account not found with ID: " + secondLockId));

            Account lockedSource = sourceAccountId.equals(firstLockId) ? firstLocked : secondLocked;
            Account lockedDest = destinationAccountId.equals(firstLockId) ? firstLocked : secondLocked;

            // 9. Enforce account ownership on source account
            if (lockedSource.getUser() == null || !lockedSource.getUser().getId().equals(principal.getId())) {
                throw new AccountOwnershipException("Access denied: You do not have ownership of source account " + sourceAccountId);
            }

            // 10. Enforce account status and type checks
            if (lockedDest.getAccountType() != AccountType.USER || lockedDest.getUser() == null) {
                throw new IllegalArgumentException("Destination account must be a valid customer account");
            }
            if (lockedSource.getStatus() != AccountStatus.ACTIVE) {
                throw new IllegalStateException("Cannot transfer from non-active source account. Current status: " + lockedSource.getStatus());
            }
            if (lockedDest.getStatus() != AccountStatus.ACTIVE) {
                throw new IllegalStateException("Cannot transfer to non-active destination account. Current status: " + lockedDest.getStatus());
            }

            // 11. Enforce zero-overdraft invariant
            if (lockedSource.getBalance().compareTo(normalizedAmount) < 0) {
                throw new InsufficientBalanceException("Insufficient funds for transfer. Available balance: "
                        + lockedSource.getBalance() + ", Requested amount: " + normalizedAmount);
            }

            // 12. Update balances atomically
            lockedSource.setBalance(lockedSource.getBalance().subtract(normalizedAmount));
            lockedDest.setBalance(lockedDest.getBalance().add(normalizedAmount));
            accountRepository.save(lockedSource);
            accountRepository.save(lockedDest);

            // 13. Create completed FinancialTransaction
            String refNumber = "TX-TRF-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
            String description = (request.getDescription() != null && !request.getDescription().isBlank())
                    ? request.getDescription().trim()
                    : "Internal transfer from " + lockedSource.getAccountNumber() + " to " + lockedDest.getAccountNumber();

            FinancialTransaction transaction = new FinancialTransaction(
                    UUID.randomUUID(),
                    refNumber,
                    TransactionType.TRANSFER,
                    lockedSource,
                    lockedDest,
                    normalizedAmount,
                    currency,
                    TransactionStatus.COMPLETED,
                    description
            );
            transaction.setCompletedAt(Instant.now());
            FinancialTransaction savedTransaction = transactionRepository.save(transaction);

            // 14. Create balanced double-entry ledger records
            LedgerEntry debitEntry = new LedgerEntry(
                    UUID.randomUUID(),
                    savedTransaction,
                    lockedSource,
                    LedgerEntryType.DEBIT,
                    normalizedAmount
            );
            LedgerEntry creditEntry = new LedgerEntry(
                    UUID.randomUUID(),
                    savedTransaction,
                    lockedDest,
                    LedgerEntryType.CREDIT,
                    normalizedAmount
            );
            ledgerEntryRepository.save(debitEntry);
            ledgerEntryRepository.save(creditEntry);

            // 15. Record in append-only audit trail
            auditService.logEvent(
                    principal.getId().toString(),
                    principal.getRole().name(),
                    "TRANSFER_COMPLETED",
                    "TRANSACTION",
                    savedTransaction.getId().toString(),
                    "COMPLETED",
                    null,
                    "Transfer of " + normalizedAmount + " " + currency + " from " + lockedSource.getAccountNumber()
                            + " to " + lockedDest.getAccountNumber() + " with reference " + refNumber
            );

            log.info("Internal transfer [{}] completed: [{}] -> [{}], amount: [{}] {}",
                    refNumber, lockedSource.getAccountNumber(), lockedDest.getAccountNumber(), normalizedAmount, currency);

            TransferResponse response = TransferResponse.fromEntity(savedTransaction);

            // 16. Complete idempotency record
            if (idempotencyKey != null) {
                try {
                    String responseBodyJson = objectMapper.writeValueAsString(response);
                    idempotencyService.completeOperation(idempotencyKey, 201, responseBodyJson);
                } catch (JsonProcessingException e) {
                    log.error("Failed to serialize transfer response for idempotency caching", e);
                }
            }

            return response;
        } catch (RuntimeException ex) {
            if (idempotencyKey != null) {
                idempotencyService.failOperation(idempotencyKey);
            }
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public List<TransferResponse> getMyTransfers(UserPrincipal principal) {
        return transactionRepository.findTransfersByUserId(principal.getId())
                .stream()
                .map(TransferResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public TransferResponse getTransferById(UUID id, UserPrincipal principal) {
        FinancialTransaction transaction = transactionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Transfer transaction not found with ID: " + id));

        if (transaction.getTransactionType() != TransactionType.TRANSFER) {
            throw new ResourceNotFoundException("Transaction " + id + " is not an internal transfer");
        }

        // Authorisation: Caller must be sender, recipient, or an administrator
        if (principal.getRole() != UserRole.ROLE_ADMIN) {
            boolean isSender = transaction.getSourceAccount() != null
                    && transaction.getSourceAccount().getUser() != null
                    && transaction.getSourceAccount().getUser().getId().equals(principal.getId());

            boolean isRecipient = transaction.getDestinationAccount() != null
                    && transaction.getDestinationAccount().getUser() != null
                    && transaction.getDestinationAccount().getUser().getId().equals(principal.getId());

            if (!isSender && !isRecipient) {
                throw new AccountOwnershipException("Access denied: You can only view your own transfer records");
            }
        }

        return TransferResponse.fromEntity(transaction);
    }
}

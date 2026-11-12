package com.ledgerline.deposits.service;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.enums.AccountStatus;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.audit.service.AuditService;
import com.ledgerline.common.exception.AccountOwnershipException;
import com.ledgerline.common.exception.ForbiddenException;
import com.ledgerline.common.exception.ResourceNotFoundException;
import com.ledgerline.deposits.dto.CreateDepositRequest;
import com.ledgerline.deposits.dto.DepositResponse;
import com.ledgerline.deposits.dto.ReviewDepositRequest;
import com.ledgerline.deposits.entity.Deposit;
import com.ledgerline.deposits.enums.DepositStatus;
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
import com.ledgerline.users.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerline.idempotency.service.IdempotencyResult;
import com.ledgerline.idempotency.service.IdempotencyService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class DepositService {

    private static final Logger log = LoggerFactory.getLogger(DepositService.class);
    private static final String SYSTEM_SETTLEMENT_ACCOUNT_NUMBER = "SYSTEM_SETTLEMENT";

    private final DepositRepository depositRepository;
    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final FinancialTransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final AuditService auditService;
    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    @Autowired
    public DepositService(DepositRepository depositRepository,
                          AccountRepository accountRepository,
                          UserRepository userRepository,
                          FinancialTransactionRepository transactionRepository,
                          LedgerEntryRepository ledgerEntryRepository,
                          AuditService auditService,
                          IdempotencyService idempotencyService,
                          ObjectMapper objectMapper) {
        this.depositRepository = depositRepository;
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.auditService = auditService;
        this.idempotencyService = idempotencyService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper().findAndRegisterModules();
    }

    public DepositService(DepositRepository depositRepository,
                          AccountRepository accountRepository,
                          UserRepository userRepository,
                          FinancialTransactionRepository transactionRepository,
                          LedgerEntryRepository ledgerEntryRepository,
                          AuditService auditService) {
        this(depositRepository, accountRepository, userRepository, transactionRepository, ledgerEntryRepository, auditService, null, new ObjectMapper().findAndRegisterModules());
    }

    @Transactional
    public DepositResponse submitDeposit(CreateDepositRequest request, String idempotencyKeyHeader, UserPrincipal principal) {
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
                : "INR";
        String extRef = request.getExternalReference() != null ? request.getExternalReference().trim() : "";

        String canonicalPayload = String.format("acc:%s|amt:%s|curr:%s|ref:%s",
                request.getAccountId(), normalizedAmount.toPlainString(), currency, extRef);
        String payloadHash = idempotencyService != null ? idempotencyService.computeSha256(canonicalPayload) : null;

        if (idempotencyKey != null && idempotencyService != null) {
            User user = userRepository.findById(principal.getId()).orElse(null);
            IdempotencyResult result = idempotencyService.startOrCheck(idempotencyKey, user, "/api/deposits", payloadHash);
            if (result.isCached()) {
                try {
                    log.info("Returning cached deposit response for idempotency key: {}", idempotencyKey);
                    return objectMapper.readValue(result.getCachedRecord().getResponseBody(), DepositResponse.class);
                } catch (Exception e) {
                    log.error("Failed to deserialize cached deposit response", e);
                }
            }
        }

        try {
            if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Deposit amount must be greater than zero");
            }

            Account account = accountRepository.findById(request.getAccountId())
                    .orElseThrow(() -> new ResourceNotFoundException("Account not found with ID: " + request.getAccountId()));

            if (account.getUser() == null || !account.getUser().getId().equals(principal.getId())) {
                throw new AccountOwnershipException("Access denied: You do not have ownership of account " + request.getAccountId());
            }

            if (account.getStatus() != AccountStatus.ACTIVE) {
                throw new IllegalStateException("Cannot submit deposit to non-active account. Status: " + account.getStatus());
            }

            User user = userRepository.findById(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + principal.getId()));

            Deposit deposit = new Deposit(
                    UUID.randomUUID(),
                    account,
                    normalizedAmount,
                    currency,
                    request.getExternalReference(),
                    user
            );
            Deposit savedDeposit = depositRepository.save(deposit);

            auditService.logEvent(
                    principal.getId().toString(),
                    principal.getRole().name(),
                    "DEPOSIT_REQUESTED",
                    "DEPOSIT",
                    savedDeposit.getId().toString(),
                    "PENDING",
                    null,
                    "Requested deposit of " + normalizedAmount + " " + currency + " for account " + account.getAccountNumber()
            );

            log.info("Deposit request submitted [{}] by user [{}] for account [{}] amount [{}]",
                    savedDeposit.getId(), user.getEmail(), account.getAccountNumber(), normalizedAmount);

            DepositResponse response = DepositResponse.fromEntity(savedDeposit);

            if (idempotencyKey != null && idempotencyService != null) {
                try {
                    String responseJson = objectMapper.writeValueAsString(response);
                    idempotencyService.completeOperation(idempotencyKey, 201, responseJson);
                } catch (Exception e) {
                    log.error("Failed to serialize deposit response for idempotency", e);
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
    public DepositResponse submitDeposit(CreateDepositRequest request, UserPrincipal principal) {
        return submitDeposit(request, null, principal);
    }

    @Transactional(readOnly = true)
    public List<DepositResponse> getMyDeposits(UserPrincipal principal) {
        return depositRepository.findByRequestedByUserIdOrderByCreatedAtDesc(principal.getId())
                .stream()
                .map(DepositResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public DepositResponse getDepositById(UUID id, UserPrincipal principal) {
        Deposit deposit = depositRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Deposit not found with ID: " + id));

        if (principal.getRole() != UserRole.ROLE_ADMIN && !deposit.getRequestedByUser().getId().equals(principal.getId())) {
            throw new AccountOwnershipException("Access denied: You can only view your own deposit requests");
        }

        return DepositResponse.fromEntity(deposit);
    }

    @Transactional(readOnly = true)
    public List<DepositResponse> getPendingDeposits() {
        return depositRepository.findByStatusOrderByCreatedAtDesc(DepositStatus.PENDING)
                .stream()
                .map(DepositResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DepositResponse> getAllDeposits() {
        return depositRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(DepositResponse::fromEntity)
                .toList();
    }

    @Transactional
    public DepositResponse approveDeposit(UUID depositId, UserPrincipal adminPrincipal) {
        Deposit deposit = depositRepository.findByIdForUpdate(depositId)
                .orElseThrow(() -> new ResourceNotFoundException("Deposit not found with ID: " + depositId));

        if (deposit.getStatus() != DepositStatus.PENDING) {
            throw new IllegalStateException("Deposit cannot be approved. Current status: " + deposit.getStatus());
        }

        if (deposit.getRequestedByUser().getId().equals(adminPrincipal.getId())) {
            throw new ForbiddenException("Administrators cannot approve their own deposit requests");
        }

        User adminUser = userRepository.findById(adminPrincipal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Admin user not found with ID: " + adminPrincipal.getId()));

        // Pessimistic write lock on destination user account
        Account destinationAccount = accountRepository.findByIdForUpdate(deposit.getAccount().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Destination account not found: " + deposit.getAccount().getId()));

        if (destinationAccount.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalStateException("Cannot credit non-active account. Status: " + destinationAccount.getStatus());
        }

        // Fetch SYSTEM_SETTLEMENT account
        Account settlementAccount = accountRepository.findByAccountNumber(SYSTEM_SETTLEMENT_ACCOUNT_NUMBER)
                .orElseThrow(() -> new ResourceNotFoundException("System settlement account not found: " + SYSTEM_SETTLEMENT_ACCOUNT_NUMBER));

        // Credit destination account
        destinationAccount.setBalance(destinationAccount.getBalance().add(deposit.getAmount()));
        accountRepository.save(destinationAccount);

        // Create FinancialTransaction
        String refNumber = "TX-DEP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        FinancialTransaction transaction = new FinancialTransaction(
                UUID.randomUUID(),
                refNumber,
                TransactionType.DEPOSIT,
                settlementAccount,
                destinationAccount,
                deposit.getAmount(),
                deposit.getCurrency(),
                TransactionStatus.COMPLETED,
                "Approved deposit to account " + destinationAccount.getAccountNumber()
        );
        transaction.setCompletedAt(Instant.now());
        FinancialTransaction savedTransaction = transactionRepository.save(transaction);

        // Create balanced double-entry ledger records
        // DEBIT: SYSTEM_SETTLEMENT (Platform asset increases)
        LedgerEntry debitEntry = new LedgerEntry(
                UUID.randomUUID(),
                savedTransaction,
                settlementAccount,
                LedgerEntryType.DEBIT,
                deposit.getAmount()
        );

        // CREDIT: Destination Account (Customer liability increases)
        LedgerEntry creditEntry = new LedgerEntry(
                UUID.randomUUID(),
                savedTransaction,
                destinationAccount,
                LedgerEntryType.CREDIT,
                deposit.getAmount()
        );

        ledgerEntryRepository.save(debitEntry);
        ledgerEntryRepository.save(creditEntry);

        // Update deposit status
        deposit.setStatus(DepositStatus.APPROVED);
        deposit.setReviewedByUser(adminUser);
        deposit.setReviewedAt(Instant.now());
        deposit.setTransaction(savedTransaction);
        Deposit savedDeposit = depositRepository.save(deposit);

        // Audit log
        auditService.logEvent(
                adminPrincipal.getId().toString(),
                adminPrincipal.getRole().name(),
                "DEPOSIT_APPROVED",
                "DEPOSIT",
                savedDeposit.getId().toString(),
                "APPROVED",
                null,
                "Approved deposit " + savedDeposit.getId() + " amount " + deposit.getAmount() + " credited to " + destinationAccount.getAccountNumber()
        );

        log.info("Deposit [{}] APPROVED by admin [{}]. Credited [{}] to account [{}] with transaction [{}]",
                deposit.getId(), adminUser.getEmail(), deposit.getAmount(), destinationAccount.getAccountNumber(), refNumber);

        return DepositResponse.fromEntity(savedDeposit);
    }

    @Transactional
    public DepositResponse rejectDeposit(UUID depositId, ReviewDepositRequest reviewRequest, UserPrincipal adminPrincipal) {
        Deposit deposit = depositRepository.findByIdForUpdate(depositId)
                .orElseThrow(() -> new ResourceNotFoundException("Deposit not found with ID: " + depositId));

        if (deposit.getStatus() != DepositStatus.PENDING) {
            throw new IllegalStateException("Deposit cannot be rejected. Current status: " + deposit.getStatus());
        }

        if (deposit.getRequestedByUser().getId().equals(adminPrincipal.getId())) {
            throw new ForbiddenException("Administrators cannot reject their own deposit requests");
        }

        User adminUser = userRepository.findById(adminPrincipal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Admin user not found with ID: " + adminPrincipal.getId()));

        String reason = (reviewRequest != null && reviewRequest.getRejectionReason() != null && !reviewRequest.getRejectionReason().isBlank())
                ? reviewRequest.getRejectionReason().trim()
                : "Rejected by administrator";

        deposit.setStatus(DepositStatus.REJECTED);
        deposit.setRejectionReason(reason);
        deposit.setReviewedByUser(adminUser);
        deposit.setReviewedAt(Instant.now());
        Deposit savedDeposit = depositRepository.save(deposit);

        auditService.logEvent(
                adminPrincipal.getId().toString(),
                adminPrincipal.getRole().name(),
                "DEPOSIT_REJECTED",
                "DEPOSIT",
                savedDeposit.getId().toString(),
                "REJECTED",
                null,
                "Rejected deposit " + savedDeposit.getId() + ". Reason: " + reason
        );

        log.info("Deposit [{}] REJECTED by admin [{}]. Reason: [{}]", deposit.getId(), adminUser.getEmail(), reason);

        return DepositResponse.fromEntity(savedDeposit);
    }
}


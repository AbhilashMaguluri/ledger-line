# LedgerLine — Financial Transaction Lifecycle

## 1. Overview

LedgerLine processes three distinct classes of financial transactions:
1. **Simulated External Deposits** (Customer submission $\rightarrow$ Administrative review $\rightarrow$ Ledger settlement).
2. **Instant Withdrawals** (Pessimistic lock $\rightarrow$ Overdraft validation $\rightarrow$ Atomic disbursement).
3. **Internal Account-to-Account Transfers** (Acyclic two-row lock $\rightarrow$ Atomic double-entry settlement $\rightarrow$ Dual journal update).

Every transaction is executed within a Spring declarative transaction boundary (`@Transactional`) ensuring atomic completion: either all account balances, ledger entries, transaction statuses, and audit records succeed together, or the entire operation rolls back cleanly.

---

## 2. Deposit Lifecycle (Two-Phase Administrative Review)

```mermaid
sequenceDiagram
    autonumber
    actor Customer as Customer (ROLE_USER)
    participant DepAPI as DepositController
    participant DepSvc as DepositService
    participant DB as PostgreSQL Database
    actor Admin as Administrator (ROLE_ADMIN)
    participant AdminAPI as AdminDepositController
    participant LedgerSvc as DoubleEntryLedgerService

    Customer->>DepAPI: POST /api/deposits (amount, externalReference)
    DepAPI->>DepSvc: submitDeposit(accountId, amount, ref)
    DepSvc->>DB: INSERT into deposits (status='PENDING')
    DB-->>DepSvc: Deposit Entity Created
    DepSvc-->>Customer: DepositResponse (status=PENDING, balance unchanged)

    Note over Admin, AdminAPI: Administrative Review Workflow
    Admin->>AdminAPI: GET /api/admin/deposits (view queue)
    AdminAPI-->>Admin: List of Pending Deposits

    alt Administrator Approves Deposit
        Admin->>AdminAPI: POST /api/admin/deposits/{id}/approve?reviewNotes=...
        AdminAPI->>DepSvc: approveDeposit(id, adminUserId, notes)
        DepSvc->>DB: SELECT account FOR UPDATE (Pessimistic Lock)
        DepSvc->>DB: UPDATE account SET balance = balance + amount
        DepSvc->>LedgerSvc: recordDeposit(customerAccount, amount, ref)
        LedgerSvc->>DB: INSERT into financial_transactions (type=DEPOSIT, status=COMPLETED)
        LedgerSvc->>DB: INSERT into ledger_entries (CREDIT customer, DEBIT system_settlement)
        DepSvc->>DB: UPDATE deposits SET status='APPROVED'
        DepSvc-->>Admin: DepositResponse (status=APPROVED)
        Customer->>DepAPI: GET /api/accounts/my-account
        DepAPI-->>Customer: AccountSummary (Updated Settled Balance)
    else Administrator Rejects Deposit
        Admin->>AdminAPI: POST /api/admin/deposits/{id}/reject {rejectionReason}
        AdminAPI->>DepSvc: rejectDeposit(id, adminUserId, reason)
        DepSvc->>DB: UPDATE deposits SET status='REJECTED', reason=...
        DepSvc-->>Admin: DepositResponse (status=REJECTED)
        Note over Customer: Balance remains unchanged at ₹0.00
    end
```

### Invariants:
- **Zero Premature Credit**: Customer balances are never adjusted when a deposit is submitted. Funds are only credited when an administrator explicitly approves the request.
- **Double-Entry Balance**:
  - `CREDIT` Customer Operational Account: $+ \text{Amount}$
  - `DEBIT` `SYSTEM_SETTLEMENT` Account: $- \text{Amount}$
  - Sum of Debits equals sum of Credits.

---

## 3. Withdrawal Lifecycle (Instant Disbursement with Overdraft Prevention)

```mermaid
sequenceDiagram
    autonumber
    actor Customer as Customer (ROLE_USER)
    participant WdrAPI as WithdrawalController
    participant WdrSvc as WithdrawalService
    participant DB as PostgreSQL Database
    participant LedgerSvc as DoubleEntryLedgerService

    Customer->>WdrAPI: POST /api/withdrawals {accountId, amount}
    WdrAPI->>WdrSvc: processWithdrawal(accountId, amount)
    WdrSvc->>DB: SELECT account WHERE id = accountId FOR UPDATE
    DB-->>WdrSvc: Account Row Locked

    alt Insufficient Balance (balance < amount)
        WdrSvc-->>Customer: HTTP 400 Bad Request ("Insufficient funds")
        Note over WdrSvc, DB: Transaction aborted; zero state modification
    else Sufficient Balance (balance >= amount)
        WdrSvc->>DB: UPDATE account SET balance = balance - amount
        WdrSvc->>LedgerSvc: recordWithdrawal(customerAccount, amount)
        LedgerSvc->>DB: INSERT into financial_transactions (type=WITHDRAWAL, status=COMPLETED)
        LedgerSvc->>DB: INSERT into ledger_entries (DEBIT customer, CREDIT system_settlement)
        WdrSvc->>DB: INSERT into withdrawals (status=COMPLETED)
        WdrSvc-->>Customer: WithdrawalResponse (status=COMPLETED, new balance)
    end
```

### Invariants:
- **Pessimistic Row Locking**: Row lock acquired immediately via `SELECT ... FOR UPDATE` before balance evaluation. Prevents race conditions during rapid consecutive withdrawal requests.
- **Hardware & Database Enforced Floor**: In addition to application-level checks, PostgreSQL enforces `CHECK (balance >= 0.0000)`.

---

## 4. Internal Account-to-Account Transfer Lifecycle

```mermaid
sequenceDiagram
    autonumber
    actor Sender as Customer A (Sender)
    participant TrfAPI as TransferController
    participant IdemSvc as IdempotencyService
    participant TrfSvc as TransferService
    participant DB as PostgreSQL Database
    participant LedgerSvc as DoubleEntryLedgerService
    actor Recipient as Customer B (Recipient)

    Sender->>TrfAPI: POST /api/transfers [Header: Idempotency-Key: UUID]<br/>{sourceAccountId, destinationAccountNumber, amount}
    TrfAPI->>IdemSvc: acquireOrValidateLease(key, payloadHash)
    
    alt Duplicate Request with Completed Key
        IdemSvc-->>Sender: Return Cached TransferResponse (Zero Duplicate Debit)
    else Payload Hash Mismatch (Tampering / Key Reuse)
        IdemSvc-->>Sender: HTTP 422 Unprocessable Entity
    else New Valid Logical Transfer
        IdemSvc->>DB: INSERT into idempotency_keys (status=PENDING)
        TrfAPI->>TrfSvc: executeTransfer(sourceId, destNum, amount, description)
        
        Note over TrfSvc: Validate Account Ownership & Non-Self Transfer
        TrfSvc->>DB: SELECT * FROM accounts WHERE id IN (sourceId, destId) ORDER BY id FOR UPDATE
        DB-->>TrfSvc: Both Account Rows Locked Acyclically

        alt Sender Balance < Amount
            TrfSvc-->>Sender: HTTP 400 Bad Request ("Insufficient funds")
        else Valid Balance
            TrfSvc->>DB: UPDATE source_account SET balance = balance - amount
            TrfSvc->>DB: UPDATE dest_account SET balance = balance + amount
            TrfSvc->>LedgerSvc: recordTransfer(sourceAcc, destAcc, amount)
            LedgerSvc->>DB: INSERT into financial_transactions (type=TRANSFER, status=COMPLETED)
            LedgerSvc->>DB: INSERT into ledger_entries (DEBIT sourceAcc, CREDIT destAcc)
            TrfSvc->>DB: UPDATE idempotency_keys SET status='COMPLETED', response_body=...
            TrfSvc-->>Sender: TransferResponse (Ref: TX-TRF-..., status=COMPLETED)
            
            Note over Sender, Recipient: Consolidated History Synchronization
            Sender->>TrfAPI: GET /api/transactions/my-transactions
            TrfAPI-->>Sender: Record with Direction=DEBIT, Counterparty=Customer B Account
            Recipient->>TrfAPI: GET /api/transactions/my-transactions
            TrfAPI-->>Recipient: Record with Direction=CREDIT, Counterparty=Customer A Account
        end
    end
```

### Invariants:
- **Deadlock-Free Two-Row Locking**: Locks are strictly acquired in ascending UUID order, eliminating bidirectional locking deadlocks between simultaneous cross-transfers.
- **Idempotency Guarantee**: The combination of `Idempotency-Key` header and payload SHA-256 hash guarantees that retrying an identical request across transient network drops will never result in multiple debits.
- **Symmetric Consolidated Feeds**: A single transfer generates a DEBIT entry in the sender's consolidated transaction feed and an exact matching CREDIT entry in the recipient's feed.

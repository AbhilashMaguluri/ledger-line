
# LedgerLine — Edge Cases and Failure Scenarios

This document records the transaction failure scenarios, edge cases and expected system behaviour discussed during LedgerLine design.

These scenarios must guide implementation and testing.

---

## 1. Duplicate Transaction Requests

### Scenario

A user submits a transfer request. Due to a network issue, the frontend sends the same request again.

### Risk

The same transfer could execute twice, resulting in duplicate money movement.

### Expected Behaviour

- The backend must identify duplicate logical requests.
- The same idempotency key must not execute the transaction more than once.
- The original transaction result should be returned for a valid retry.

### Related Mechanism

Idempotency key with database uniqueness enforcement.

### Status

Discussed — implementation pending.

---

## 2. Transaction Succeeds but HTTP Response Is Lost

### Scenario

1. Alice initiates a ₹2,000 transfer to Bob.
2. The backend processes the transfer.
3. The database transaction commits successfully.
4. The HTTP response is lost due to a network failure.
5. The frontend cannot determine whether the transaction succeeded.

### Risk

The user may incorrectly assume the transfer failed and submit another transfer.

### Expected Behaviour

- A lost HTTP response must not be treated as proof of transaction failure.
- The frontend should display an uncertain status rather than incorrectly showing failure.
- The frontend can query transaction status or transaction history.
- Retrying the original request with its original idempotency key must not execute the transfer again.

### Important Distinction

A retry of the original logical transaction is different from initiating a genuinely new transaction.

Two transactions with the same amount are not necessarily duplicates.

### Status

Discussed — implementation pending.

---

## 3. Retrying a Request vs Initiating a New Transaction

### Scenario A: Retry

A user initiates a ₹2,000 transfer but does not receive a response.

The user retries the same logical request.

### Expected Behaviour

Reuse the original idempotency key.

### Scenario B: New Transaction

The user intentionally initiates another ₹2,000 transfer.

### Expected Behaviour

Generate a new idempotency key.

### Important Rule

The transaction amount alone must never be used to identify duplicate transactions.

### Status

Discussed — implementation pending.

---

## 4. Same Idempotency Key with Different Request Payload

### Scenario

A request is submitted using an idempotency key.

Later, the same key is reused with a different transaction payload.

For example:

Original request:
- Amount: ₹2,000

Reused key:
- Amount: ₹5,000

### Risk

The system may incorrectly associate two different requests with one transaction.

### Expected Behaviour

Reject the reused key when its associated request payload differs.

### Related Mechanism

Persist the idempotency key and validate the associated request details or payload hash.

### Status

Discussed — implementation pending.

---

## 5. Debit Succeeds but Credit Fails

### Scenario

Alice transfers ₹2,000 to Bob.

The backend:
1. Debits ₹2,000 from Alice.
2. Attempts to credit ₹2,000 to Bob.
3. The credit operation fails.

### Risk

Money could disappear if the debit remains committed without the credit.

### Expected Behaviour

The entire financial operation must roll back.

The following operations must participate in the same database transaction:
- Debit.
- Credit.
- Ledger entry creation.
- Transaction status update.

If any operation fails before commit, none of the financial changes should remain committed.

### Related Mechanism

Spring `@Transactional` with PostgreSQL.

### Status

Discussed — implementation pending.

---

## 6. Concurrent Withdrawals

### Scenario

Alice has ₹5,000.

Two withdrawal requests arrive simultaneously:

- Request A: ₹4,000.
- Request B: ₹3,000.

### Risk

Both requests might read the original ₹5,000 balance and independently pass balance validation.

This could result in an invalid negative balance.

### Expected Behaviour

- The account row must be locked during the financial operation.
- One request processes first.
- The other waits until the first transaction completes.
- The second request must read the updated balance.
- If insufficient funds remain, the second request must be rejected.

### Related Mechanism

PostgreSQL row-level locking using `SELECT FOR UPDATE`.

### Status

Discussed — implementation pending.

---

## 7. Concurrent Transfers Involving Two Accounts

### Scenario

Multiple transfers involve overlapping accounts at the same time.

### Risk

Inconsistent lock ordering can cause database deadlocks.

### Expected Behaviour

When locking two account rows, acquire locks in a consistent deterministic order.

### Related Mechanism

PostgreSQL row-level locking.

### Status

Discussed — implementation pending.

---

## 8. Transaction Response and Transaction Status

### Scenario

The frontend does not receive a response for a submitted transaction.

### Expected Behaviour

The frontend must distinguish between:
- A transaction confirmed as successful.
- A transaction confirmed as failed.
- A transaction whose outcome is not yet known.

Transaction status lookup and transaction history can help the frontend determine the actual result.

### Important Distinction

A transaction status lookup is not a replacement for idempotency.

Both address different problems.

### Status

Discussed — implementation pending.

---

## 9. Simulated Deposit

### Scenario

An account holder submits a deposit request.

### Expected Behaviour

- The account holder submits the request through a form.
- The admin reviews the request.
- The admin approves or rejects it.
- An approved deposit is processed.
- Financial records must remain consistent.

### Scope Limitation

No real bank, UPI or payment gateway integration is involved.

### Status

Discussed — workflow agreed, implementation pending.

---

## 10. Money Conservation

### Scenario

Alice transfers ₹2,000 to Bob.

### Expected Behaviour

The transaction must produce:

- Debit: Alice — ₹2,000.
- Credit: Bob — ₹2,000.

Total debit must equal total credit.

The transfer must not create or destroy money.

### Related Mechanism

Double-entry ledger.

### Status

Discussed — implementation pending.

---

## 11. Unauthorised Transactions

### Scenario

A user attempts to perform an operation without the required authorisation.

### Expected Behaviour

The system must enforce role-based authorisation and account ownership checks.

Unauthorised operations must not be allowed to modify financial records.

### Status

Required by project scope — detailed implementation pending.

---

## 12. Important Implementation Constraints

- Financial database operations must be atomic.
- Concurrent account operations must be protected.
- Duplicate requests must not cause duplicate financial execution.
- Ledger entries must remain balanced.
- Audit records must be append-only.
- Monetary calculations must use appropriate decimal types.
- No unnecessary message queues or background jobs are required for the core synchronous transaction flow.

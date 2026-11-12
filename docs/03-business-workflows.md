
# LedgerLine — Business Workflows

## 1. Deposit Workflow

### Agreed Behaviour

1. An account holder submits a deposit request through a form.
2. The request goes to the admin for review.
3. The admin can approve or reject the request.
4. An approved deposit is processed.
5. The financial changes and ledger records must be reliable and consistent.

### Important Scope Limitation

Deposits are simulated.

There is no real bank transfer, UPI transaction or payment gateway integration.

## 2. Withdrawal Workflow

Withdrawal functionality is required by the project.

The exact approval policy for withdrawals has not yet been finalised.

Do not assume that withdrawal approval follows the deposit workflow until that decision is confirmed.

## 3. Internal Transfer Workflow

Example:

Alice transfers ₹2,000 to Bob.

The system must:

- Debit ₹2,000 from Alice's account.
- Credit ₹2,000 to Bob's account.
- Record corresponding debit and credit ledger entries.
- Preserve money conservation.
- Ensure the operation is atomic.

The transfer is internal to LedgerLine. It does not move real money through a bank.

## 4. Double-Entry Ledger

Every financial transaction must have corresponding debit and credit entries.

The total debit amount must equal the total credit amount.

Example:

Debit: Alice — ₹2,000
Credit: Bob — ₹2,000

## 5. Transaction Atomicity

A financial operation must not partially succeed.

If a debit succeeds but the corresponding credit or ledger operation fails before commit, the entire database transaction must roll back.

## 6. Transaction Response Failure

A transaction may successfully commit even if the HTTP response is lost.

In that situation:

- The transaction may already have succeeded.
- The frontend must not automatically assume it failed.
- The frontend can check transaction status or history.
- Retrying the original request must not execute the same transaction twice.

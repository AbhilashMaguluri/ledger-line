
# LedgerLine — Project Scope

## 1. Project Goal

Build a system where money movement is accurate, authorised, traceable, and reliably recorded.

## 2. Problems the System Must Address

- Duplicate requests causing the same transaction to execute more than once.
- Simultaneous withdrawals and transaction concurrency.
- Unauthorised transactions.
- Incorrect account balances.
- Money conservation and balanced ledger entries.
- Idempotency.
- Database atomicity.
- Append-only audit trail.
- Complete role-based authorisation.

## 3. Agreed Project Scope

- LedgerLine is an internal simulated financial transaction platform.
- Transactions represent money movement between accounts within LedgerLine.
- Deposits are simulated; no real bank, UPI or payment gateway integration.
- Account holders submit deposit requests.
- Admins approve or reject deposit requests.
- Financial transactions must be reliably recorded.

## 4. Out of Scope

- Real UPI integration.
- Real bank integration.
- Real payment gateway integration.

## 5. Scope Rule

All implementation decisions must remain within the original challenge requirements.

Do not introduce unnecessary features or infrastructure.

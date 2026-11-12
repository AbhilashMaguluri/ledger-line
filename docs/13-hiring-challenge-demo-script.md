# LedgerLine — Snovasys Fresher Hiring Challenge 2026: Live Demonstration Script

## Purpose & Overview

This document provides an end-to-end evaluation script designed for hiring evaluators and technical interviewers. It walks through every customer and administrator financial capability in LedgerLine, verifying both UI/UX ergonomics and underlying engineering principles.

- **Frontend URL**: `http://localhost:5173`
- **Backend API URL**: `http://localhost:8080/api`
- **Swagger Documentation**: `http://localhost:8080/swagger-ui/index.html`

---

## 1. Step-by-Step Demonstration Journey

### Step 1: Customer Onboarding & Self-Registration
- **Actor**: New Customer ("Customer Alice")
- **Screen**: Registration Page (`/register`)
- **Action**: Fill in Name ("Alice Sharma"), Email (`alice.demo@ledgerline.com`), Password (`Password123!`), and click **"Create Account"**.
- **Expected Result**: 
  - Immediate redirection to the Customer Dashboard (`/app/dashboard`).
  - Welcome banner with live status badge (`ACTIVE`).
  - Automatically provisioned unique account number (format: `LL-XXXXXXXXXX`).
  - Initial settled balance displays exactly **₹0.00**.
- **Technical Concept Demonstrated**:
  - Stateless JWT token generation and storage in `localStorage`.
  - Automatic database account provisioning with zero initial balance and default INR currency.

---

### Step 2: Second Customer Onboarding
- **Actor**: New Customer ("Customer Bob")
- **Screen**: Registration Page in Incognito / Separate Tab (`/register`)
- **Action**: Register Customer Bob (`bob.demo@ledgerline.com`, `Password123!`).
- **Expected Result**:
  - Customer Bob is provisioned with his own independent account number (e.g., `LL-YYYYYYYYYY`) and balance **₹0.00**.
  - Note down Bob's account number for the subsequent transfer step.
- **Technical Concept Demonstrated**:
  - Isolated multi-tenant customer state and distinct account container ownership.

---

### Step 3: Deposit Submission (Customer Alice)
- **Actor**: Customer Alice (`alice.demo@ledgerline.com`)
- **Screen**: Deposits Page (`/app/deposits`)
- **Action**: Enter Amount (`10,000.00`), External Reference / Slip Number (`SLIP-DEMO-10000`), and click **"Submit Deposit Request"**.
- **Expected Result**:
  - Deposit appears instantly in Alice's deposit history table with a yellow status badge: **`PENDING`**.
  - Alice's account balance on the dashboard remains unchanged at **₹0.00**.
- **Technical Concept Demonstrated**:
  - Financial two-phase deposit workflow: zero balance modification before verified administrative clearing.

---

### Step 4: Administrative Review & Deposit Approval
- **Actor**: System Administrator
- **Screen**: Admin Login (`/login`) $\rightarrow$ Admin Deposits Review (`/admin/deposits`)
  - *Admin Credentials*: Email: `admin@ledgerline.com` | Password: configured via `INITIAL_ADMIN_PASSWORD` (default: `change_this_secure_admin_password`)
- **Action**: 
  - Locate Alice's pending deposit (`SLIP-DEMO-10000`).
  - Click **"Approve"**, enter review notes: *"Verified bank counterfoil payment receipt"*, and confirm approval.
- **Expected Result**:
  - Deposit status changes immediately to green badge: **`APPROVED`**.
  - Deposit moves out of the pending queue.
- **Technical Concept Demonstrated**:
  - Role-Based Access Control (`ROLE_ADMIN` vs `ROLE_USER`).
  - Atomic double-entry ledger settlement posting credit against Alice and debit against `SYSTEM_SETTLEMENT`.

---

### Step 5: Settled Balance Verification (Customer Alice)
- **Actor**: Customer Alice
- **Screen**: Customer Dashboard (`/app/dashboard`)
- **Action**: Refresh dashboard or click **"Refresh Balance"**.
- **Expected Result**:
  - Settled available balance updates from ₹0.00 to **₹10,000.00**.
  - Recent activity feed displays the approved deposit.
- **Technical Concept Demonstrated**:
  - Live balance synchronization reflecting actual PostgreSQL ledger state.

---

### Step 6: Negative Transfer Validations (Safety Checks)
- **Actor**: Customer Alice
- **Screen**: Transfers Page (`/app/transfers`)
- **Action & Verifications**:
  1. **Self-Transfer**: Enter Alice's own account number as recipient $\rightarrow$ Form shows inline validation error: *"Cannot transfer funds to your own account"*, and submit button is disabled.
  2. **Overdraft Protection**: Enter Bob's account number with amount `₹50,000.00` (> ₹10,000.00) $\rightarrow$ Form shows red warning banner: *"Amount exceeds available balance"*, and submit button is disabled.
  3. **Zero / Negative Amount**: Enter `0.00` or `-500.00` $\rightarrow$ Submit disabled.
- **Technical Concept Demonstrated**:
  - Client-side pre-flight validation preventing invalid financial requests, mirrored by server-side database check constraints.

---

### Step 7: Internal Account-to-Account Transfer
- **Actor**: Customer Alice
- **Screen**: Transfers Page (`/app/transfers`)
- **Action**: Enter Bob's account number (`LL-YYYYYYYYYY`), Amount (`3,500.00`), Description (*"Project Collaboration Share"*), verify Idempotency Key displayed, and click **"Execute Transfer"**.
- **Expected Result**:
  - Green settlement confirmation banner appears with transaction reference (e.g., `TX-TRF-XXXXXXXX`).
  - Alice's available balance immediately reflects **₹6,500.00** (₹10,000.00 - ₹3,500.00).
- **Technical Concept Demonstrated**:
  - Pessimistic row-locking in ascending UUID order (deadlock prevention).
  - RFC4122 v4 UUID idempotency key preventing double execution on network retry.

---

### Step 8: Multi-Party Journal Synchronization (Customer Bob)
- **Actor**: Customer Bob
- **Screen**: Customer Dashboard & Transaction Ledger (`/app/transactions`)
- **Action**: Switch to Bob's browser window and navigate to `/app/transactions`.
- **Expected Result**:
  - Bob's balance reflects **₹3,500.00**.
  - Bob's transaction history shows a green **`CREDIT`** row with amount `+₹3,500.00`, status `COMPLETED`, and counterparty account showing Alice's account number.
  - Alice's transaction history shows a red **`DEBIT`** row with amount `-₹3,500.00`, status `COMPLETED`, and counterparty account showing Bob's account number.
- **Technical Concept Demonstrated**:
  - Symmetric double-entry ledger journal feeds with accurate counterparty attribution.

---

### Step 9: Instant Customer Withdrawal
- **Actor**: Customer Alice
- **Screen**: Withdrawals Page (`/app/withdrawals`)
- **Action**: Enter Amount (`1,500.00`), click **"Withdraw Funds"**.
- **Expected Result**:
  - Instant confirmation modal with withdrawal reference `TX-WDR-XXXXXXXX`.
  - Alice's balance instantly decreases to **₹5,000.00** (₹6,500.00 - ₹1,500.00).
  - Withdrawal appears in withdrawal journal.
- **Technical Concept Demonstrated**:
  - Immediate operational debiting balanced against system settlement offset.

---

### Step 10: Consolidated Ledger Audit Inspection
- **Actor**: Customer Alice
- **Screen**: Transaction Ledger (`/app/transactions`)
- **Action**: 
  - Inspect the table: contains 3 distinct transaction types: Deposit (`+₹10,000.00`), Transfer (`-₹3,500.00`), and Withdrawal (`-₹1,500.00`).
  - Click on the Transfer row to open the **Transaction Audit Record Modal**.
  - Test filter pills: Click **"Transfers"**, **"Deposits"**, and **"Withdrawals"** to see dynamic filtering.
- **Expected Result**:
  - Modal displays the underlying financial transaction UUID, exact timestamps, status `COMPLETED`, direction `DEBIT`, and double-entry invariants.
- **Technical Concept Demonstrated**:
  - Consolidated financial audit trail and multi-journal ledger transparency.

---

### Step 11: Administrative Platform Inspection
- **Actor**: System Administrator
- **Screen**: Admin Portal (`/admin/dashboard`, `/admin/users`, `/admin/accounts`)
- **Action**:
  - Open `/admin/users`: Inspect registered users list with role badges and client-side pagination.
  - Open `/admin/accounts`: Inspect all accounts including `SYSTEM_SETTLEMENT` clearing account balance offsetting all customer funds.
- **Technical Concept Demonstrated**:
  - Zero-sum platform balance verification across customer accounts and the central clearing account.

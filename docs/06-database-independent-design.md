# LedgerLine — Database-Independent Design Specification

This document defines the conceptual, functional, and architectural design for LedgerLine (BalanceVault Hiring Challenge).
In accordance with `AGENTS.md` and Task 002 restrictions:
- No database tables, columns, constraints, or JPA entities are defined here.
- The design focuses strictly on domain boundaries, state machines, business invariants, security, and concurrency controls.
- Unresolved decisions are explicitly documented in Section 12.

---

## 1. User Onboarding and Account Management Workflows

### 1.1 Conceptual Entities
- **User**: Represents a human identity in the system with credentials, personal details, lifecycle state, and assigned roles.
- **Account**: Represents an internal financial ledger container capable of holding balance, participating in transfers, and recording debits/credits.

### 1.2 User Lifecycle States
1. `REGISTERED`: User has completed sign-up, pending activation or email verification.
2. `ACTIVE`: User is authenticated and permitted to manage accounts and initiate transactions.
3. `SUSPENDED`: User access is revoked by an administrator; all outgoing transactions are blocked.
4. `CLOSED`: User account is terminated; cannot initiate or receive funds.

### 1.3 Account Lifecycle States
1. `ACTIVE`: Standard operational state; accepts deposits, withdrawals, and transfers.
2. `FROZEN`: Account is locked by an administrator or compliance event; all debits blocked; credits may be restricted.
3. `CLOSED`: Account balance is zeroed and closed; no further transactions allowed.

### 1.4 Onboarding & Account Association Rules
- **Account Ownership Invariant**: Every user account is strictly bound to exactly one `User`. Cross-user access is prohibited.
- **Account Provisioning**: Upon user activation, the system provisions a default operational account.
- **Multi-Account Policy**: A user may request additional accounts (e.g. secondary operational accounts), subject to open decision (Section 12.1).
- **Initial Account Balance**: All newly provisioned accounts start with a strict balance of `₹0.00`. No fictitious balances are generated.

---

## 2. Role-Based Access Control (RBAC) & Authorization

### 2.1 Roles
1. `ROLE_USER`: Standard customer / account holder.
2. `ROLE_ADMIN`: Platform operations, administrative review, compliance, and system management.
3. `ROLE_AUDITOR` (Optional / Read-Only): Compliance personnel with read-only access to audit trails and transaction logs.

### 2.2 Domain Permissions Matrix

| Operation / Capability | `ROLE_USER` | `ROLE_ADMIN` | `ROLE_AUDITOR` | Anonymous |
|---|:---:|:---:|:---:|:---:|
| System Health (`/api/health`) | Allowed | Allowed | Allowed | **Allowed** |
| User Self-Registration | Denied (Already registered) | Allowed (Manage users) | Denied | **Allowed** |
| User Login / Token Refresh | Allowed | Allowed | Allowed | **Allowed** |
| View Own Accounts & Balances | **Allowed (Own only)** | Allowed (All) | Allowed (All) | Denied |
| Submit Deposit Request | **Allowed (Own only)** | Denied (Separation of duties) | Denied | Denied |
| Review / Approve / Reject Deposit | Denied | **Allowed** | Denied | Denied |
| Initiate Internal Transfer | **Allowed (From own account)** | Denied (Administrative accounts cannot transfer) | Denied | Denied |
| Initiate Withdrawal | **Allowed (From own account)** | Denied | Denied | Denied |
| Review / Approve Withdrawal | Denied | **Allowed** | Denied | Denied |
| View Audit Trail | Denied | **Allowed** | **Allowed** | Denied |

### 2.3 Account Ownership Authorization Principle
- In addition to standard role checks (`@PreAuthorize("hasRole('USER')")`), all financial operations enforce an **Account Ownership Check**:
  $$\text{authenticatedUserId} == \text{targetAccount.ownerId}$$
- If an authenticated user attempts to debit, view history, or withdraw from an account owned by another user, the request must fail with `HTTP 403 Forbidden`.

---

## 3. Account and Financial Transaction Workflows

### 3.1 Financial Transaction Lifecycle States
- `PENDING`: Transaction created, idempotency validated, awaiting execution or approval.
- `PROCESSING`: Transaction actively executing inside the transactional boundary under row locks.
- `COMPLETED`: Money moved, ledger entries posted, committed to database.
- `FAILED`: Transaction rolled back due to insufficient balance, lock timeout, or validation error.
- `REJECTED`: Transaction rejected by administrator or security policy.

### 3.2 Internal Transfer Workflow (Alice $\to$ Bob)
1. **Pre-flight Validation**:
   - Verify source and destination accounts exist.
   - Verify source account $\neq$ destination account.
   - Verify transfer amount $> 0.00$.
   - Verify authenticated user owns the source account.
   - Verify both accounts are in `ACTIVE` state.
2. **Transaction Boundary Initiation (`@Transactional`)**:
   - Begin database transaction.
   - Register idempotency key in `IN_PROGRESS` state.
3. **Pessimistic Concurrency Locking**:
   - Acquire row-level locks on source and destination accounts in deterministic order.
4. **Balance & Overdraft Validation**:
   - Verify source account available balance $\ge$ transfer amount.
   - If insufficient: mark transaction `FAILED`, record audit log, release locks, and throw `InsufficientFundsException`.
5. **Balance Update**:
   - Deduct transfer amount from source account balance.
   - Add transfer amount to destination account balance.
6. **Double-Entry Ledger Posting**:
   - Create `DEBIT` entry for source account.
   - Create `CREDIT` entry for destination account.
   - Assert $\sum \text{Debits} == \sum \text{Credits}$.
7. **Commit & Response**:
   - Mark transaction `COMPLETED`.
   - Update idempotency record with completed status and response payload.
   - Commit database transaction.
   - Return transaction summary to caller.

---

## 4. Double-Entry Ledger Rules

### 4.1 Core Accounting Principles
1. **Strict Balance Conservation**:
   Every financial event must consist of at least one debit and at least one credit entry such that:
   $$\sum \text{Debit Amounts} = \sum \text{Credit Amounts}$$
2. **Append-Only Immutability**:
   - Ledger entries can **never** be updated (`UPDATE`) or deleted (`DELETE`).
   - If a transaction must be corrected or reversed, a new compensating transaction with opposing entries must be posted.
3. **Atomic Ledger Boundary**:
   - Account balance modifications and ledger entry postings must occur within the exact same database transaction boundary. A balance update without matching ledger records is strictly invalid.

### 4.2 System Settlement Account (Clearing Account)
In an internal transfer between users, Alice is debited and Bob is credited ($\sum \text{debits} = \sum \text{credits}$).
However, for **deposits** (simulated funds entering the platform) and **withdrawals** (simulated funds leaving the platform), a balancing counterpart is required to preserve double-entry integrity.

- **System Settlement Account (`SYSTEM_SETTLEMENT`)**:
  A designated internal system account representing the simulated fiat clearing pool.
  - **Deposit Posting**:
    - `DEBIT`: `SYSTEM_SETTLEMENT` (Asset increases for the platform)
    - `CREDIT`: `User Account` (Liability increases to the user)
    - Balance preserved: $\text{Debit} = \text{Credit}$.
  - **Withdrawal Posting**:
    - `DEBIT`: `User Account` (Liability decreases)
    - `CREDIT`: `SYSTEM_SETTLEMENT` (Asset decreases)
    - Balance preserved: $\text{Debit} = \text{Credit}$.

---

## 5. Deposit and Withdrawal Workflows

### 5.1 Deposit Workflow (Simulated Maker-Checker)
1. **Submission**: Account holder submits deposit request (amount, destination account, simulated bank reference).
2. **Validation**: Amount $> 0$, destination account is active and owned by caller.
3. **Queueing**: Deposit record created in `PENDING` status. No account balance is altered.
4. **Administrative Action**:
   - **Rejection**: Admin supplies rejection reason. Deposit marked `REJECTED`. Audit log recorded. No ledger entries created.
   - **Approval**:
     - Inside atomic transaction:
       - Lock destination user account.
       - Credit user account balance.
       - Post `DEBIT` to `SYSTEM_SETTLEMENT` and `CREDIT` to user account in ledger.
       - Mark deposit status `COMPLETED`.
       - Record audit event.
       - Commit transaction.

### 5.2 Withdrawal Workflow & Approval Policy Options
Withdrawal functionality requires a finalised approval policy (see Section 12.2).
- **Option A (Maker-Checker / Admin Approval Required)**:
  1. User submits withdrawal request.
  2. System checks available balance and places funds on `HOLD` (reducing available balance immediately to prevent overdraft).
  3. Admin reviews request:
     - If approved: Funds deducted from account, posted to ledger against `SYSTEM_SETTLEMENT`, marked `COMPLETED`.
     - If rejected: `HOLD` is released, funds returned to available balance, marked `REJECTED`.
- **Option B (Instant Withdrawal / Automated)**:
  1. User submits withdrawal request.
  2. System acquires account lock, validates available balance $\ge$ amount.
  3. Deducts balance immediately, posts `DEBIT` user and `CREDIT` `SYSTEM_SETTLEMENT`, marks `COMPLETED`.
- **Option C (Tiered Approval)**:
  - Withdrawals below a configurable threshold (e.g., ₹10,000) are processed instantly (Option B).
  - Withdrawals at or above threshold require Admin review with balance hold (Option A).

---

## 6. Idempotency Requirements

### 6.1 Purpose & Guarantees
- Guarantees that executing the same API request multiple times (e.g. due to client retries, network dropouts, or timeout recovery) results in **exactly one** financial execution.

### 6.2 Idempotency Protocol
1. Client generates a unique UUID `Idempotency-Key` and attaches it via HTTP header:
   `Idempotency-Key: 9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d`
2. **State Machine**:
   - `IN_PROGRESS`: The request is currently being processed by the backend.
   - `COMPLETED`: The request successfully committed; the response is cached.
   - `FAILED`: The request terminated abnormally without committing financial changes.
3. **Conflict & Duplicate Handling**:
   - **Scenario 1 (New Key)**: Register key as `IN_PROGRESS` with request payload hash (SHA-256). Proceed with execution.
   - **Scenario 2 (Key is IN_PROGRESS)**: Another request with the same key arrives while the original is still executing. Return `HTTP 409 Conflict` (`"Transaction currently in progress. Please retry shortly."`).
   - **Scenario 3 (Key is COMPLETED with Identical Payload)**: The client retried a committed transaction. Return the previously cached HTTP status code and response body. Do **not** re-execute financial movement.
   - **Scenario 4 (Key Reused with Different Payload)**: An idempotency key is reused with differing parameters (e.g. different amount or destination). Return `HTTP 422 Unprocessable Entity` (`"Idempotency key reused with different request payload."`).

### 6.3 Key Retention & Scope
- Idempotency keys must be persisted with an expiration policy (e.g. 48 hours minimum for active client retry windows, permanent reference in financial audit records).

---

## 7. Concurrency and Overdraft Prevention

### 7.1 The Race Condition Threat Model
Two concurrent withdrawal or transfer requests on an account with balance ₹5,000:
- Request 1: Withdraw ₹4,000
- Request 2: Withdraw ₹3,000
If both read balance ₹5,000 concurrently, both would pass validation and debit the account, yielding an illegal negative balance (-₹2,000).

### 7.2 Concurrency Protection Architecture
1. **Pessimistic Row-Level Locking**:
   - All balance reads and updates must occur under PostgreSQL row-level locks:
     `SELECT balance, status FROM accounts WHERE id = ? FOR UPDATE`
2. **Deterministic Lock Ordering (Deadlock Prevention)**:
   - When a transaction involves two accounts (Account A and Account B), locks must be acquired in a strictly sorted, deterministic order:
     $$\text{firstLockId} = \min(\text{accountId}_A, \text{accountId}_B)$$
     $$\text{secondLockId} = \max(\text{accountId}_A, \text{accountId}_B)$$
   - This eliminates circular wait conditions and completely prevents database deadlocks between concurrent transfers.
3. **Zero Overdraft Invariant**:
   - Under row lock:
     $$\text{availableBalance} - \text{requestedAmount} \ge 0.00$$
   - Any transaction violating this condition throws `InsufficientFundsException` and aborts immediately.

---

## 8. Append-Only Audit Requirements

### 8.1 Audit Log Scope
The audit system records an immutable chronological log of:
- Authentication events (Login success, login failure, token issuance).
- Authorization failures (Attempt to access another user's account).
- Financial events (Deposit requested, deposit approved/rejected, transfer completed/failed, withdrawal requested/completed).
- Account management (Account opened, frozen, closed).

### 8.2 Audit Record Attributes
- `event_id`: Unique identifier (UUID).
- `timestamp`: UTC ISO-8601 timestamp generated at server.
- `actor_id`: User ID of initiator (or `SYSTEM` for automated tasks).
- `actor_role`: Role of initiator at time of action.
- `action`: Specific action code (e.g. `TRANSFER_EXECUTE`, `DEPOSIT_APPROVE`).
- `resource_type`: Affected domain entity (`ACCOUNT`, `TRANSACTION`, `USER`).
- `resource_id`: Identifier of affected resource.
- `status`: Outcome (`SUCCESS`, `FAILURE`, `DENIED`).
- `ip_address`: Client IP address.
- `details`: Structured JSON metadata (e.g. amount, failure reason).

### 8.3 Immutability Enforcements
- Service layer exposes only append operations: `logEvent(...)`.
- No repository methods or REST endpoints for update or delete.

---

## 9. Rate Limiting Requirements & Architectural Options

### 9.1 Rate Limiting Policy
To protect against brute-force attacks, denial-of-service, and duplicate submission spam:
1. **Authentication Endpoints** (`/api/auth/**`):
   - 5 requests per minute per IP address.
2. **Financial Transaction Endpoints** (`/api/transfers`, `/api/deposits`, `/api/withdrawals`):
   - 10 requests per minute per authenticated user account.
3. **Public / Health Endpoints** (`/api/health`):
   - 60 requests per minute per IP address.

### 9.2 Rate Limiting Implementation Dilemma: Redis vs In-Memory
- **Constraint in `AGENTS.md` & `docs/04-technical-decisions.md`**:
  > *"Do not introduce microservices, Kafka, RabbitMQ, Redis or Kubernetes without a demonstrated requirement."*
- **Comparison**:
  - **Option 1 (In-Memory Token Bucket / Bucket4j)**:
    - Runs directly inside the Spring Boot JVM memory.
    - Zero external infrastructure, zero extra Docker containers, perfectly suited for the approved Modular Monolith.
    - Limitation: Rate counters reset if the application restarts; not distributed across multiple JVM instances.
  - **Option 2 (Redis with Spring Data Redis / Redisson)**:
    - Distributed, persistent counter storage.
    - Requires provisioning a Redis container, adding Redis connection credentials, and introducing new infrastructure dependencies.
- **Architectural Recommendation**:
  - Standardise on Option 1 (In-Memory Token Bucket via Bucket4j) for the single-instance modular monolith.
  - Keep Option 2 (Redis) explicitly marked as an **unresolved decision** requiring user authorization before adding Redis infrastructure.

---

## 10. First-Admin Bootstrap Requirements

### 10.1 The Bootstrap Problem
- The application starts with an empty database.
- Deposits and administrative functions require an account with `ROLE_ADMIN`.
- Regular user registration creates only `ROLE_USER`.

### 10.2 Recommended Bootstrap Specification
- **Mechanism**: A Spring Boot `ApplicationRunner` component (`AdminBootstrapRunner`).
- **Execution Lifecycle**:
  1. On application startup, query user repository: does any user with `ROLE_ADMIN` exist?
  2. If yes: exit runner; do nothing.
  3. If no:
     - Read bootstrap credentials from environment variables:
       - `INITIAL_ADMIN_EMAIL` (e.g. `admin@ledgerline.com`)
       - `INITIAL_ADMIN_PASSWORD` (secure placeholder in `.env.example`)
       - `INITIAL_ADMIN_NAME` (e.g. `System Administrator`)
     - Hash password using `BCryptPasswordEncoder`.
     - Persist the first admin user with `ROLE_ADMIN` and `ACTIVE` status.
     - Record `ADMIN_BOOTSTRAPPED` event in the audit log.
- **Security Rule**: Credentials must never be hardcoded in Java source or committed migration scripts.

---

## 11. Database Roles & Deployment Health Checks

### 11.1 Principle of Least Privilege: Database Roles
In a secure deployment, database operations are divided between two roles:
1. **Migration Role (`ledgerline_migrator`)**:
   - Used exclusively during deployment by Flyway.
   - Privileges: `CREATE TABLE`, `ALTER TABLE`, `DROP TABLE`, `CREATE INDEX`, `REFERENCES`.
2. **Application Runtime Role (`ledgerline_app`)**:
   - Used by the Spring Boot application during active runtime.
   - Privileges: `SELECT`, `INSERT`, `UPDATE` on tables and sequences.
   - Explicitly lacks `DROP`, `ALTER`, or `TRUNCATE` permissions.
   - On `audit_logs` and `ledger_entries`, `UPDATE` and `DELETE` privileges should be revoked at the PostgreSQL database level to guarantee append-only immutability.

### 11.2 Deployment Health Checks
- **Liveness Probe** (`/api/health`):
  - Returns HTTP 200 with status `UP` if the web container is responsive. Does not fail if dependent external services are experiencing intermittent connectivity.
- **Readiness Probe** (`/api/health/ready` or Spring Actuator `/actuator/health`):
  - Verifies database connectivity by executing a quick query (`SELECT 1`) or testing DataSource connection pool validity.
  - Returns HTTP 200 if ready to receive traffic; returns HTTP 503 if database connection cannot be established.

---

## 12. List of Unresolved Decisions & Open Questions

The following decisions remain unresolved and require explicit user / decision-maker approval:

| # | Topic | Current Status | Alternatives / Options |
|---|---|---|---|
| **12.1** | **User & Account Creation Policy** | Open | **A**: Public self-registration with automatic default account creation.<br>**B**: Admin-only user provisioning.<br>**C**: Self-registration with manual admin account approval. |
| **12.2** | **Withdrawal Approval Policy** | Open | **A**: Mandatory Admin approval with balance `HOLD`.<br>**B**: Instant automated withdrawal based on available balance.<br>**C**: Tiered approval (instant below ₹X, admin approval above ₹X). |
| **12.3** | **Rate Limiting Infrastructure (Redis vs In-Memory)** | Open | **A**: In-Memory Token Bucket (Bucket4j) — fits Modular Monolith, zero infrastructure overhead.<br>**B**: Introduce Redis — requires approval per AGENTS.md Rule 9. |
| **12.4** | **First-Admin Bootstrap Method** | Proposed | **A**: Startup `ApplicationRunner` via environment variables (`INITIAL_ADMIN_*`).<br>**B**: Seeded initial SQL migration.<br>**C**: First-run setup endpoint. |
| **12.5** | **Double-Entry Clearing Account Identification** | Proposed | Use dedicated `SYSTEM_SETTLEMENT` account to balance simulated deposits and withdrawals. Awaiting confirmation. |
| **12.6** | **Hiring Challenge Prisma Compatibility** | Unresolved | Hiring team confirmed PostgreSQL / Prisma as mandatory requirement, but ORM equivalency (Spring Data JPA) remains unconfirmed by hiring team. |


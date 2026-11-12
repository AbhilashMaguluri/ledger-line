# LedgerLine — Technical Interview Preparation & Architecture Defense

This document prepares candidates and evaluators for in-depth technical discussions on LedgerLine's architectural design, financial safety mechanisms, concurrency controls, and engineering trade-offs.

---

## 1. Core Engineering Decisions & Technology Choices

### Q1: Why was a Modular Monolith chosen over a Microservices Architecture?
> **Answer**: Financial transactional systems require absolute consistency, atomicity, and strong audit guarantees. Microservices introduce network boundaries between domain entities, forcing reliance on distributed transactions (Two-Phase Commit / 2PC) or asynchronous Saga patterns with eventual consistency. In a money management platform, eventual consistency creates windows where users could exploit latency to double-spend funds. 
> A Modular Monolith built on Spring Boot and PostgreSQL allows us to enforce **true ACID transaction atomicity**, **pessimistic row locking without distributed deadlock risk**, and **instant ledger settlement** within a single, highly maintainable deployment artifact. The package-by-feature structure maintains clean boundaries so modules could be separated in the future if organizational scaling requires it.

### Q2: Why PostgreSQL instead of a NoSQL or NewSQL document store?
> **Answer**: PostgreSQL provides mature, battle-tested ACID compliance, serializable transaction isolation, partial indexing, and strictly typed constraint enforcement (`CHECK (balance >= 0.0000)`, `CHECK (amount > 0.0000)`). Relational tables mapped with strict foreign key constraints guarantee that orphan ledger entries or negative balances cannot exist even under application failure. Document databases lack transactional isolation across multiple collections without severe throughput penalties.

### Q3: Why React 19 + TypeScript on the frontend?
> **Answer**: TypeScript provides compile-time type safety that guarantees 1:1 parity with backend DTOs, catching contract mismatches before code reaches production. React 19's declarative component model, coupled with Tailwind CSS for deterministic styling and Vite for sub-second build times, delivers a fast, responsive, and accessible user experience across mobile and desktop devices.

---

## 2. Financial Mechanics & Consistency Guarantees

### Q4: How is Double-Entry Bookkeeping implemented in LedgerLine?
> **Answer**: Every financial transaction generates at least two immutable, append-only entries in the `ledger_entries` table: one or more `DEBIT` entries and one or more `CREDIT` entries. The fundamental accounting rule $\sum \text{Debits} = \sum \text{Credits}$ is enforced within every database transaction:
> - **Deposit**: Operational Account is Credited; `SYSTEM_SETTLEMENT` clearing account is Debited.
> - **Withdrawal**: Operational Account is Debited; `SYSTEM_SETTLEMENT` clearing account is Credited.
> - **Transfer**: Source Account is Debited; Destination Account is Credited.
> The ledger is append-only: entries are never updated or deleted. Corrections are made via compensatory reversal entries, maintaining a mathematically provable audit trail.

### Q5: How do you prevent race conditions and overdrafts during concurrent transfers or withdrawals?
> **Answer**: We use a two-tier defense:
> 1. **Pessimistic Write Locking (`SELECT ... FOR UPDATE`)**: Before evaluating a balance or modifying funds, the account row is locked at the database level. For single-account operations (withdrawals), `findByIdForUpdate` is acquired.
> 2. **Deterministic Locking Order (Deadlock Prevention)**: In multi-account operations (transfers between Account A and Account B), locks are always acquired in strictly sorted ascending UUID order (`firstLock = idA < idB ? A : B`). This eliminates cyclic wait graphs, mathematically preventing database deadlocks even when two accounts initiate simultaneous cross-transfers.
> 3. **Database Check Constraint**: The `accounts` table schema enforces `CHECK (balance >= 0.0000)`. Even if application-level validation were somehow bypassed, PostgreSQL physically rejects any transaction resulting in a negative balance.

### Q6: How does Idempotency protect against duplicate requests and network retries?
> **Answer**: Financial APIs must safely handle uncertain network drops. When a customer submits a transfer, the frontend generates an RFC4122 v4 UUID passed via the `Idempotency-Key` header.
> - On the backend, `IdempotencyService` creates a database record with a computed SHA-256 hash of the request payload and status `PENDING`.
> - If an identical request arrives while processing, the database unique key constraint rejects it with `409 Conflict`.
> - If an identical request arrives after completion, the service returns the cached `TransferResponse` directly without re-executing ledger operations.
> - If a request arrives with the same key but modified payload (e.g., changed amount or recipient), it is rejected with `422 Unprocessable Entity` to prevent payload tampering.
> - On the frontend, if a network timeout occurs, the client retains the identical idempotency key across retries, guaranteeing zero duplicate debits.

---

## 3. Security, Authorization & Infrastructure

### Q7: How does LedgerLine defend against Insecure Direct Object References (IDOR)?
> **Answer**: Every customer request targeting an account resource (such as querying transaction history via `GET /api/accounts/{id}/transactions` or initiating a withdrawal) passes through `AccountOwnershipService.validateAccountOwnership()`.
> The service retrieves the authenticated `UserPrincipal` from Spring Security's `SecurityContext` and verifies that the account's owning `user_id` strictly matches the principal's ID. Administrators (`ROLE_ADMIN`) are granted supervisory access, but unauthorized customers attempting to pass arbitrary foreign account UUIDs receive an immediate `403 Forbidden` and trigger an auditable security event.

### Q8: How does the Redis Rate Limiter handle Redis downtime?
> **Answer**: Peripheral infrastructure outages should not incapacitate a primary financial application. The `RateLimiterService` implements a configurable `RateLimitFailurePolicy`:
> - Under normal conditions, an atomic Lua script evaluates request frequencies inside a sliding-window log.
> - If Redis becomes unreachable (connection refused, timeout), the service catches the exception and evaluates `RATE_LIMIT_FAILURE_POLICY=FAIL_OPEN`.
> - Under `FAIL_OPEN`, it logs a warning, attaches `X-RateLimit-Status: bypass-redis-unavailable` to the response headers, and allows the request through to the application filter chain.
> - Critically, it **never falls back to an in-memory map**, which in a clustered or high-volume scenario could cause inconsistent quotas or memory exhaustion.

### Q9: What is the Principle of Least Privilege in the database design?
> **Answer**: LedgerLine configures two distinct database roles:
> 1. `ledgerline_migration`: Used exclusively by Flyway on startup to execute DDL (`CREATE`, `ALTER`, `DROP`) and maintain schema migrations.
> 2. `ledgerline_app`: Used by the Spring Boot application runtime via HikariCP. It is granted strictly DML permissions (`SELECT`, `INSERT`, `UPDATE`, `DELETE`) and sequence usage. It has zero DDL privileges. Even if an attacker executed arbitrary SQL injection, they could not drop tables, alter schema definitions, or bypass constraints.

---

## 4. Key Engineering Trade-Offs

| Decision | Chosen Approach | Alternative Considered | Trade-Off Rationale |
| :--- | :--- | :--- | :--- |
| **Monolith vs Microservices** | Modular Monolith | Distributed Microservices | Prioritized ACID consistency and zero double-spending vulnerabilities over independent service deployability. |
| **Concurrency Control** | Pessimistic Row Locking | Optimistic Locking (`@Version`) | Optimistic locking fails and throws `OptimisticLockException` under high contention, forcing complex client retry loops. Pessimistic locking serializes competing transactions deterministically. |
| **Rate Limiter Failure** | Fail-Open with Headers | Fail-Closed or In-Memory Map | Fail-closed risks total business outage during Redis restarts. In-memory fallback risks memory leaks and per-node quota drift. Fail-open with telemetry provides high availability. |
| **Monetary Types** | `NUMERIC(19, 4)` & `BigDecimal` | `DOUBLE` / Floating Point | Floating-point types suffer from binary IEEE 754 precision loss. `BigDecimal` and SQL `NUMERIC` guarantee exact base-10 arithmetic. |
| **Database Tooling** | Spring Data JPA + Flyway | Prisma / Node.js ORM | Java/Spring Boot provides mature enterprise connection pooling (HikariCP), declarative transactions, and row-locking primitives required for financial safety. |

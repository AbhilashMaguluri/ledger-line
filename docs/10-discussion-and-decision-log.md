
## 13. Database Entity Identification

### Question

Which entities are required to support LedgerLine's financial operations?

### Discussion

The initial conceptual entities identified are:

- Users
- Accounts
- Transactions
- Ledger entries
- Deposits
- Withdrawals
- Idempotency records
- Audit logs

Their relationships have been drafted, but exact cardinalities and database constraints have not been finalised.

### Current Decision

Use these eight entities as the starting point for detailed database design.

### Open Questions

Refer to `docs/03-database-design.md`, Section 6.

### Status

Initial entity inventory agreed for review. Final schema not yet approved.

---

## 14. Task 002 — Database-Independent Design Unresolved Decisions

### 14.1 User and Account Provisioning Policy
- **Question**: Can users self-register via a public endpoint, and are operational accounts auto-provisioned upon registration?
- **Decision**: APPROVED by User — Public self-registration (`/api/auth/register`) automatically provisions a default active account with `₹0.00` balance.
- **Status**: Decided.

### 14.2 Withdrawal Approval Policy
- **Question**: What is the approval policy for withdrawals?
- **Decision**: APPROVED by User — Instant withdrawals with pessimistic account row locking (`SELECT FOR UPDATE`), balance validation under lock, atomic ledger entries, and overdraft prevention.
- **Status**: Decided.

### 14.3 Rate Limiting Infrastructure: In-Memory vs. Redis
- **Question**: Should rate limiting be implemented in-memory (e.g. Bucket4j / Token Bucket) or via an external Redis instance?
- **Decision**: APPROVED by User — Redis is explicitly approved for API rate limiting. `AGENTS.md` Rule 9 updated. Docker Compose configuration included for PostgreSQL and Redis.
- **Status**: Decided.

### 14.4 First-Admin Bootstrap Mechanism
- **Question**: How should the initial administrator account be created?
- **Decision**: APPROVED by User — Startup `ApplicationRunner` reading `INITIAL_ADMIN_EMAIL` and `INITIAL_ADMIN_PASSWORD` from environment variables, using BCrypt password hashing.
- **Status**: Decided.

### 14.5 Double-Entry System Clearing Account
- **Question**: What account is used to offset simulated deposits and withdrawals to maintain $\sum \text{debits} == \sum \text{credits}$?
- **Decision**: APPROVED by User — Seed a system-owned `SYSTEM_SETTLEMENT` account during database initialization.
- **Status**: Decided.

### 14.6 Hiring Challenge Prisma Compatibility
- **Question**: Hiring team confirmed PostgreSQL / Prisma as mandatory requirement, but ORM equivalency for Java / Spring Boot remains unclarified.
- **Decision**: Retain Java 21, Spring Boot, Spring Data JPA, and Flyway. Keep the Prisma requirement explicitly marked as unresolved pending official clarification.
- **Status**: Unresolved — retained as recorded issue.

---

## 15. Task 010 — Database Roles & Deployment Health Checks

### 15.1 Database Roles Separation (Principle of Least Privilege)
- **Question**: How should database credentials and privileges be divided between Flyway migrations and runtime application access?
- **Decision**: Implemented two separate PostgreSQL roles:
  1. `ledgerline_migration`: Possesses `USAGE, CREATE ON SCHEMA public` and full DDL/DML on all tables/sequences for executing Flyway migrations.
  2. `ledgerline_app`: Restricted strictly to `USAGE ON SCHEMA public`, `SELECT, INSERT, UPDATE, DELETE` on application tables, and `USAGE, SELECT` on sequences. Schema creation (`CREATE TABLE`), altering, dropping, and table truncation (`TRUNCATE`) are strictly forbidden.
- **Status**: Implemented and verified by automated tests (`DatabaseRoleSecurityTest`).

### 15.2 Spring Boot Actuator Health Probes & Failure Isolation
- **Question**: How should liveness and readiness probes be partitioned to ensure liveness does not fail during downstream Redis or PostgreSQL outages?
- **Decision**: Configured Spring Boot Actuator with separate health groups:
  1. Liveness (`/actuator/health/liveness`): Includes only `livenessState`, returning `200 UP` as long as the application JVM is operational.
  2. Readiness (`/actuator/health/readiness`): Evaluates `readinessState`, PostgreSQL connection (`db`), and Redis connectivity (`redis`), accurately signaling readiness to ingress proxies.
- **Status**: Implemented and verified by automated tests (`HealthCheckIntegrationTest`).

### 15.3 Production Docker Compose Port Hardening
- **Question**: Should PostgreSQL and Redis ports be exposed to host network interfaces in production?
- **Decision**: In production configuration, PostgreSQL and Redis communicate with the application container strictly over an internal Docker bridge network (`ledgerline-net`). Host bindings are restricted to `127.0.0.1` for local administrative inspection and not exposed publicly.
- **Status**: Implemented in `docker-compose.yml` and documented in `docs/07-deployment-guide.md`.



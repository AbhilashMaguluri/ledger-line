
# LedgerLine — Technical Decisions

## 1. Technology Stack

### Frontend
- React
- Vite

### Backend
- Java 21
- Spring Boot
- Maven

### Database
- PostgreSQL

## 2. Database Transaction Management

Use Spring's @Transactional for financial transaction boundaries.

TransactionService is responsible for coordinating the financial operation.

AccountService and LedgerService participate in the same database transaction.

## 3. Concurrency Control

Use PostgreSQL row-level locking for concurrent account operations.

SELECT FOR UPDATE is the discussed locking approach.

For transfers involving two accounts, acquire locks in a consistent order to reduce deadlock risk.

## 4. Idempotency

Idempotency is required to prevent duplicate transaction execution.

Agreed principles:

- Each logical transaction has an idempotency key.
- The backend persists the key and associates it with the transaction result.
- A database uniqueness constraint prevents duplicate key registration.
- Reusing a key with a different request payload must be rejected.
- Retrying the same logical request must not execute the financial operation again.
- A genuinely new transaction must use a new key.

## 5. Money Handling

Financial amounts must not use floating-point arithmetic.

Use Java BigDecimal and PostgreSQL NUMERIC for monetary values.

## 6. Audit Trail

Maintain an append-only audit trail.

Audit records must not be casually modified or deleted.

## 7. Background Processing

Queues and background jobs are not required for the core synchronous financial transaction flow.

## 8. Architecture Constraint & Approved Infrastructure

- Redis is explicitly approved for API rat*e limiting.
- Do not introduce microservices, Kafka, RabbitMQ or Kubernetes without a demonstrated requirement.

## 9. Hiring Challenge Compatibility (PostgreSQL / Prisma)

The hiring challenge specification for BalanceVault mentions PostgreSQL / Prisma.
The approved LedgerLine backend stack uses Java 21, Spring Boot, Maven, Spring Data JPA, and Flyway.
This requirement is logged as an unresolved compatibility issue:
- Spring Data JPA is not claimed as a drop-in replacement or satisfying a mandatory Prisma requirement.
- The stack decision remains Java / Spring Boot / Spring Data JPA + Flyway for the backend foundation, with resolution pending before database entity implementation.

## 10. Approved Task 002 Architectural Decisions

1. **User Onboarding**: Public self-registration (`/api/auth/register`) automatically provisions a default active user account with starting balance `₹0.00`.
2. **Withdrawal Policy**: Instant withdrawals with pessimistic account row locking (`SELECT FOR UPDATE`), balance check under lock, zero overdraft tolerance, and atomic ledger entries.
3. **Double-Entry Settlement Account**: Dedicated system-owned account (`SYSTEM_SETTLEMENT`) seeded during initialization to balance simulated deposits and withdrawals so $\sum \text{debits} == \sum \text{credits}$ is preserved across all financial operations.
4. **First-Admin Bootstrap**: Automated `ApplicationRunner` (`AdminBootstrapRunner`) checking on startup if any administrator exists; if none exists, securely provisions the first admin from `INITIAL_ADMIN_*` environment variables using BCrypt hashing.
5. **Rate Limiting**: Redis is approved for token bucket / sliding window rate limiting.

## 11. Redis API Rate Limiting & Failure Policy Design (Task 009)

- **Algorithm**: Redis Sliding Window Log executed via atomic Lua script (`ZREMRANGEBYSCORE`, `ZCARD`, `ZADD`, `PEXPIRE`).
- **Client Identification**:
  - Authenticated callers are keyed by user ID (`rl:user:{userId}:{tier}`), preventing shared IP / NAT / proxy cross-blocking.
  - Unauthenticated callers are keyed by client IP (`rl:ip:{clientIp}:{tier}`) parsed from `X-Forwarded-For` or remote address.
- **Configurable Tiers**:
  - `AUTH`: Registration and login endpoints (`POST /api/auth/*`), strictly constrained (default 10 req / 60s).
  - `FINANCIAL`: Critical write transactions (`POST /api/deposits`, `POST /api/withdrawals`, `POST /api/transfers`, deposit review), protected from abuse (default 30 req / 60s).
  - `GENERAL`: All other platform API endpoints (default 120 req / 60s).
  - Excluded: `/api/health`, `/swagger-ui/**`, `/v3/api-docs/**`.
- **Standard Rate Limit Response Headers**:
  - `X-RateLimit-Limit`, `X-RateLimit-Remaining`, `X-RateLimit-Reset`, and `Retry-After` (on HTTP 429).
- **Redis Failure Policy**:
  - Explicitly configurable via `RATE_LIMIT_FAILURE_POLICY` (`FAIL_OPEN` vs `FAIL_CLOSED`).
  - `FAIL_OPEN` (default): Cache connection failures or timeouts allow requests to proceed in degraded mode with header `X-RateLimit-Status: bypass-redis-unavailable` to prevent total denial of service for banking customers.
  - `FAIL_CLOSED`: Cache failures reject requests with HTTP 503 Service Unavailable.
  - **Strictly No Silent In-Memory Fallback**: Multi-node consistency is preserved by avoiding local memory caches that drift or violate container statelessness.

## 12. Database Roles, Health Probes & Deployment Architecture (Task 010)

- **Database Least Privilege**:
  - `ledgerline_app`: Restricted strictly to Data Manipulation Language (`SELECT`, `INSERT`, `UPDATE`, `DELETE`) on application tables and sequence usage. Denied DDL (`CREATE TABLE`, `ALTER TABLE`, `DROP TABLE`, `TRUNCATE TABLE`) and superuser privileges.
  - `ledgerline_migration`: Dedicated migration role with schema `public` DDL and DML privileges used by Flyway.
  - Separation configured via dual Spring Boot properties: `spring.flyway.user`/`spring.flyway.password` vs `spring.datasource.username`/`spring.datasource.password`.
- **Health Probes Architecture**:
  - Spring Boot Actuator `/actuator/health/liveness` checks only internal `livenessState`, preventing container restarts when external downstream dependencies (PostgreSQL or Redis) experience temporary outages.
  - `/actuator/health/readiness` aggregates `readinessState`, PostgreSQL database connection (`db`), and Redis connectivity (`redis`), accurately signaling reverse proxies and orchestrators whether instances can accept financial traffic.
  - `/actuator/health/**` is publicly accessible without JWT token requirements.
- **Production Container Hardening**:
  - Docker Compose isolates PostgreSQL and Redis within an internal bridge network (`ledgerline-net`).
  - Database and Redis ports are not exposed on public network interfaces.
  - Container service dependencies enforce health checks before the application starts (`condition: service_healthy`).



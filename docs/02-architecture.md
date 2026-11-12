# LedgerLine — System Architecture

## 1. Architectural Philosophy & Style

LedgerLine is engineered as a **Modular Monolith** adhering to **Package-by-Feature** conventions. 

Financial systems require strict transactional atomicity, deterministic consistency, and audit integrity. Distributed architectures (such as microservices or event-driven sagas) introduce network partitioning vulnerabilities, eventual consistency delays, and complex distributed rollback scenarios. By employing a modular monolith within a single Java/Spring Boot deployment unit and a unified PostgreSQL database, LedgerLine guarantees **ACID transaction guarantees**, **pessimistic row locking without distributed deadlocks**, and **strict double-entry bookkeeping**.

```mermaid
flowchart TD
    subgraph Client ["Client Layer"]
        SPA["React 19 + TypeScript SPA\n(Vite, Tailwind CSS, Lucide Icons)"]
    end

    subgraph Security ["Security & Gateway"]
        RL["RateLimitingFilter\n(Redis Sliding-Window Token Bucket)"]
        JWT["JwtAuthenticationFilter\n(Stateless Bearer Token Validation)"]
        RBAC["Role-Based Access Control\n(ROLE_USER, ROLE_ADMIN)"]
    end

    subgraph AppCore ["LedgerLine Core Application (Spring Boot 3.3.5)"]
        subgraph Web ["Web / API Layer"]
            AC["Account Controllers"]
            TC["Transaction & Transfer Controllers"]
            DC["Deposit Controllers (Customer & Admin)"]
            WC["Withdrawal Controllers"]
            HC["Actuator / Health Probes"]
        end

        subgraph Services ["Domain Service Layer"]
            AS["AccountService & OwnershipValidator"]
            TS["TransferService (Pessimistic Locking)"]
            DS["DepositService (Approval Workflow)"]
            WS["WithdrawalService (Zero-Overdraft Check)"]
            LS["DoubleEntryLedgerService"]
            IS["IdempotencyService (Payload Hash & Leases)"]
            AUD["AuditService (Immutable Trail)"]
        end

        subgraph Persistence ["Persistence Layer (Spring Data JPA / Hibernate)"]
            AR["AccountRepository"]
            TR["FinancialTransactionRepository"]
            LR["LedgerEntryRepository"]
            DR["DepositRepository"]
            WR["WithdrawalRepository"]
            IR["IdempotencyKeyRepository"]
            AUR["AuditLogRepository"]
        end
    end

    subgraph Infrastructure ["Infrastructure Services"]
        PG[("PostgreSQL 18.0 Database\n(ACID Engine, Partial Indexes, Check Constraints)")]
        RD[("Redis 7.x In-Memory Store\n(Atomic Lua Sliding-Window Rate Limiter)")]
    end

    SPA -->|HTTPS / REST API| RL
    RL --> JWT
    JWT --> RBAC
    RBAC --> Web
    Web --> Services
    Services --> Persistence
    Persistence -->|JDBC Connection Pool (HikariCP)| PG
    RL -.->|Redis Lua Scripts| RD
    LS -.->|Append Balanced Entries| LR
    AUD -.->|Append Audit Records| AUR
```

---

## 2. Component Layers & Boundaries

### 2.1 Frontend Single Page Application (React 19 + Vite)
- **Framework**: React 19 with TypeScript in strict mode.
- **Routing**: Client-side declarative routing via `react-router-dom` with `ProtectedRoute` guards distinguishing unauthenticated visitors, customers (`ROLE_USER`), and platform operators (`ROLE_ADMIN`).
- **State & Context**: Modular React Contexts (`AuthContext`, `HealthContext`) managing global user authentication sessions, live account state, and backend connection telemetry.
- **Styling**: Tailwind CSS utilizing an accessible, high-contrast slate and emerald design system complying with `FRONTEND_UIUX.md`.
- **API Client**: Axios HTTP client (`apiClient`) configured with automated request interceptors for `Authorization: Bearer <token>` injection, response normalization, and deterministic error parsing.

### 2.2 Security & Rate Limiting Filter Chain
- **`RateLimitingFilter`**: Extends Spring's `OncePerRequestFilter`. Evaluates incoming HTTP traffic against Redis using an atomic Lua sliding-window script before executing business logic. Isolates authenticated user identities (`rl:user:{userId}:{tier}`) from public IP addresses (`rl:ip:{ip}:{tier}`). Configured with a resilient `FAIL_OPEN` fallback policy to guarantee high availability during transient Redis outages.
- **`JwtAuthenticationFilter`**: Validates cryptographically signed HMAC-SHA256 JWT tokens extracted from the `Authorization: Bearer` header, establishing the `SecurityContext` with authenticated `UserPrincipal` and granted authorities.
- **`AccountOwnershipService`**: Enforces strict domain authorization ensuring customers can only inspect or transact against accounts they legally own, while granting administrators supervisory access.

### 2.3 Core Domain Modules (Package-by-Feature)
```
com.ledgerline
├── accounts        # Account entity, balance state, and ownership validation
├── audit           # Append-only compliance audit trail recording financial events
├── auth            # Customer registration, credential verification, and token issuance
├── common          # Standardized ApiResponse envelope, GlobalExceptionHandler, and monetary utils
├── config          # Application configuration, HikariCP, Actuator probes, and admin bootstrap
├── deposits        # Deposit request lifecycle: submission, admin review, approval, and rejection
├── idempotency     # RFC4122 v4 UUID idempotency leases, payload SHA-256 hashing, and conflict detection
├── ledger          # Fundamental double-entry bookkeeping engine ensuring zero-sum balance invariants
├── ratelimit       # Redis sliding window algorithm, tier definitions, and web filter
├── security        # Spring Security 6, JWT token provider, and authentication entrypoints
├── transactions    # Consolidated multi-journal transaction feed and audit modal queries
├── transfers       # Account-to-account transfer orchestration with deterministic deadlock-free locking
├── users           # User identity entities, roles (ROLE_USER, ROLE_ADMIN), and operator directories
└── withdrawals     # Instant withdrawal processing with row locking and zero-overdraft verification
```

---

## 3. Communication Patterns & Invariants

### 3.1 Synchronous REST API Communication
All client-to-backend communication utilizes JSON over HTTP/1.1 REST endpoints adhering to the uniform `ApiResponse<T>` envelope:
```json
{
  "success": true,
  "data": { ... },
  "message": "Operation completed successfully.",
  "timestamp": "2026-11-12T17:48:00Z"
}
```
Validation failures and business constraint rejections return structured error envelopes with specific HTTP status codes:
- `400 Bad Request`: Business rule violations (self-transfer, overdraft attempt, invalid currency).
- `401 Unauthorized`: Missing, expired, or invalid JWT authentication token.
- `403 Forbidden`: Account ownership violation or insufficient role privilege.
- `404 Not Found`: Non-existent account, transaction, or user resource.
- `409 Conflict`: Concurrent idempotency lease acquisition in progress.
- `422 Unprocessable Entity`: Idempotency key payload mismatch (same key reused with altered amount or recipient).
- `429 Too Many Requests`: Redis sliding-window quota exhausted.

### 3.2 Double-Entry Accounting Invariant
Every financial operation affecting balances—whether an external deposit, a withdrawal, or an internal transfer—must produce balanced ledger entries satisfying the fundamental accounting equation:
$$\sum \text{Debits} = \sum \text{Credits}$$
- **Deposit**: System Settlement Clearing Account is Credited; Customer Operational Account is Debited.
- **Withdrawal**: Customer Operational Account is Credited; System Settlement Clearing Account is Debited.
- **Transfer**: Source Customer Account is Credited; Destination Customer Account is Debited.

### 3.3 Concurrency & Deadlock Prevention
To prevent race conditions during concurrent transfers (e.g., Alice sending funds to Bob while Bob simultaneously sends funds to Alice), LedgerLine uses **Deterministic Resource Ordering**:
```java
// Always acquire pessimistic write locks in strict alphabetical/UUID order:
Account firstLock = sourceAccountId.compareTo(destAccountId) < 0 ? sourceAccount : destAccount;
Account secondLock = sourceAccountId.compareTo(destAccountId) < 0 ? destAccount : sourceAccount;
accountRepository.findByIdForUpdate(firstLock.getId());
accountRepository.findByIdForUpdate(secondLock.getId());
```
This guarantees an acyclic wait graph, mathematically eliminating database deadlocks under high concurrency.

# LedgerLine — Security Architecture

## 1. Security Principles

LedgerLine implements a **Defense-in-Depth** security architecture designed for financial transactional workloads. Security controls are enforced at multiple levels:
1. **Network & Edge**: Redis-backed sliding-window rate limiting to prevent brute-force attacks and denial-of-service.
2. **Transport & Gateway**: Stateless JWT authentication with strict signature validation and automatic expiration.
3. **Application & Domain**: Role-Based Access Control (RBAC) and explicit account ownership verification.
4. **Data Persistence**: Principle of Least Privilege PostgreSQL database roles and database check constraints.

```mermaid
flowchart TD
    Client["Client Request"] --> Filter1["1. RateLimitingFilter\n(Redis Sliding Window Token Bucket)"]
    Filter1 --> Filter2["2. JwtAuthenticationFilter\n(HMAC-SHA256 Token Validation)"]
    Filter2 --> Guard1["3. Spring Security RBAC Guard\n(@PreAuthorize / AntMatchers)"]
    Guard1 --> Guard2["4. Domain Ownership Guard\n(AccountOwnershipService)"]
    Guard2 --> Guard3["5. Financial Business Invariants\n(Overdraft, Self-Transfer, Idempotency)"]
    Guard3 --> DB["6. Database Layer\n(Least-Privilege Roles & CHECK Constraints)"]
```

---

## 2. Authentication & JWT Token Management

- **Algorithm**: HMAC-SHA256 with a 256-bit cryptographically random secret key (`JWT_SECRET`).
- **Token Format**: Standard RFC7519 JSON Web Token:
  - Subject (`sub`): User UUID.
  - Claims: `email`, `role`, `authorities`.
  - Expiration (`exp`): 24 hours (`JWT_EXPIRATION_MS=86400000`).
- **Stateless Verification**: No session state is held in memory or database for token verification. The `JwtTokenProvider` validates the digital signature, extracts the user subject, and populates the `SecurityContextHolder` with an authenticated `UserPrincipal`.
- **Password Hashing**: BCrypt hashing with configurable cost factor (`BCryptPasswordEncoder(12)`), incorporating cryptographically secure random per-password salts to defend against rainbow table and preimage attacks.

---

## 3. Role-Based Access Control (RBAC)

The platform distinguishes two explicit administrative and customer authority boundaries:

| Role Identifier | Permissions & Capabilities | Restricted Boundaries |
| :--- | :--- | :--- |
| **`ROLE_USER`** (Customer) | - Self-registration and login.<br/>- View owned account balance and ledger entries.<br/>- Submit deposit requests.<br/>- Execute instant withdrawals on owned accounts.<br/>- Execute internal transfers to arbitrary valid accounts.<br/>- Inspect owned transaction history. | - **Cannot** approve or reject deposits.<br/>- **Cannot** view other customers' account numbers or balances.<br/>- **Cannot** access `/api/admin/**` endpoints. |
| **`ROLE_ADMIN`** (Operator) | - Review all pending deposits across the platform.<br/>- Approve deposits with administrative notes.<br/>- Reject deposits with auditable rejection reasons.<br/>- Inspect user registry (`/api/admin/users`).<br/>- Inspect all system and settlement accounts (`/api/admin/accounts`). | - **Cannot** submit fake transfers on behalf of customers without authorization.<br/>- Audited on every state modification. |

---

## 4. Account Ownership Validation (`AccountOwnershipService`)

A critical vulnerability in financial web applications is **Insecure Direct Object Reference (IDOR)**, where a malicious customer substitutes another user's account UUID into a request payload.

LedgerLine prevents IDOR through mandatory domain-level ownership validation:
```java
public void validateAccountOwnership(UUID accountId, UserPrincipal principal) {
    if (principal.getAuthorities().contains(new SimpleGrantedAuthority("ROLE_ADMIN"))) {
        return; // Administrators possess supervisory read access
    }
    
    Account account = accountRepository.findById(accountId)
        .orElseThrow(() -> new ResourceNotFoundException("Account not found"));
        
    if (!account.getUser().getId().equals(principal.getId())) {
        auditService.recordSecurityViolation(principal.getId(), "UNAUTHORIZED_ACCOUNT_ACCESS", accountId);
        throw new AccessDeniedException("Access denied: You do not own this account");
    }
}
```
- Verified on all customer account queries (`GET /api/accounts/{id}/transactions`), withdrawals, and transfer source account bindings.

---

## 5. Redis API Rate Limiting & Fail-Open Resilience

To prevent credential stuffing on authentication endpoints and transaction spam on financial endpoints, LedgerLine implements an atomic Redis Lua sliding-window rate limiter:

### Rate Limiting Tiers:
- **`AUTH` Tier**: 10 requests / 60 seconds (`POST /api/auth/login`, `POST /api/auth/register`).
- **`FINANCIAL` Tier**: 30 requests / 60 seconds (`POST /api/transfers`, `POST /api/withdrawals`, `POST /api/deposits`).
- **`GENERAL` Tier**: 120 requests / 60 seconds (all other endpoints).
- **Excluded**: Health check probes (`/api/health`, `/actuator/**`) and OpenAPI documentation.

### Safe Client Identification:
- Authenticated requests are keyed by `rl:user:{userId}:{tier}`.
- Unauthenticated requests are keyed by `rl:ip:{clientIp}:{tier}`, extracting client IP from `X-Forwarded-For` with trusted proxy validation.

### Fail-Open High-Availability Policy:
Financial systems must maintain operational continuity during peripheral infrastructure interruptions. If Redis becomes temporarily unreachable, the `RateLimitingFilter` enforces a configurable `FAIL_OPEN` policy:
- Bypasses rate limiting and attaches `X-RateLimit-Status: bypass-redis-unavailable` header.
- **Never falls back to unsafe in-memory maps** that could leak memory under load.

---

## 6. Principle of Least Privilege Database Security

Even if application security controls were breached, the database architecture enforces strict boundary isolation:
1. **Application Runtime Role (`ledgerline_app`)**:
   - Strictly granted DML operations: `SELECT`, `INSERT`, `UPDATE`, `DELETE`, and `USAGE` on sequences.
   - **Zero DDL rights**: Cannot execute `CREATE TABLE`, `ALTER TABLE`, `DROP TABLE`, or `TRUNCATE`.
2. **Schema Migration Role (`ledgerline_migration`)**:
   - Used solely during startup by Flyway to apply schema changes.
3. **Database Check Constraints**:
   - Negative balances are physically impossible at the storage engine level via `CHECK (balance >= 0.0000)`.
   - Positive deposit, withdrawal, and transfer amounts are enforced via `CHECK (amount > 0.0000)`.

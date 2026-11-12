# LedgerLine — Final BalanceVault Challenge Compliance Audit

**Audit Date**: 2026-11-12T17:45:00+05:30  
**Project**: LedgerLine (BalanceVault Hiring Challenge)  
**Auditor**: Antigravity Assistant  
**Evaluated Branch**: `main` (`commit 1c05703`)  
**Operating Environment**: Windows 11 Home, OpenJDK 21.0.13, PostgreSQL 18.4, Maven 3.9.9, Node.js 20+

---

## 1. Executive Summary

This audit evaluates the current state of the LedgerLine repository against the complete Snovasys BalanceVault hiring challenge specification.

- **Backend Core Financial Architecture**: **PASS** (100% compliant with financial safety standards, zero overdrafts, double-entry bookkeeping, pessimistic locking, idempotency across deposits/withdrawals/transfers, and append-only audit trail).
- **Automated Verification**: **PASS** (146 automated backend tests passing against live PostgreSQL 18.4 with 0 failures, 0 errors, 0 skipped).
- **Challenge Deliverables**: **PARTIAL / BLOCKER** (Missing root-level challenge deliverables: `README.md`, `THREATS.md`, `PROMPTS.md`, demo video/link, and `.gitignore` currently excludes `docs/` and `editor/` from Git tracking).
- **Technology Stack Compatibility**: **UNCONFIRMED RISK** (The hiring specification cites PostgreSQL / Prisma. The implemented solution is Java 21 / Spring Boot 3.3.5 / Spring Data JPA + Flyway. No explicit hiring team waiver has been recorded).
- **Deployment & Live Verification**: **PARTIAL** (PostgreSQL roles and Actuator health probes verified live. Redis live cluster and Docker Compose container builds unverified on host due to Docker Desktop / local Redis service absence).

---

## 2. Mandatory Core Requirements Matrix

| # | Requirement | Status | Evidence | Remaining Action | Submission Risk |
|---|---|---|---|---|---|
| **1** | **Double-Entry Accounting & Balanced Ledger** | **PASS** | [`FinancialTransaction.java`](../src/main/java/com/ledgerline/transactions/entity/FinancialTransaction.java), [`LedgerEntry.java`](../src/main/java/com/ledgerline/transactions/entity/LedgerEntry.java), `SYSTEM_SETTLEMENT` account in Flyway [`V1__initial_schema.sql`](../src/main/resources/db/migration/V1__initial_schema.sql). Tested in [`FinancialIntegrityIntegrationTest.java`](../src/test/java/com/ledgerline/audit/FinancialIntegrityIntegrationTest.java). | None. Fully verified. | **Low** |
| **2** | **Idempotency Across Deposits, Withdrawals & Transfers** | **PASS** | [`IdempotencyRecord.java`](../src/main/java/com/ledgerline/common/idempotency/entity/IdempotencyRecord.java), [`IdempotencyService.java`](../src/main/java/com/ledgerline/common/idempotency/service/IdempotencyService.java) with SHA-256 payload hashing, lease locking, HTTP 422 mismatch rejection, HTTP 409 conflict, and failure recovery. Tested in [`IdempotencyIntegrationTest.java`](../src/test/java/com/ledgerline/common/idempotency/IdempotencyIntegrationTest.java) (10 tests). | None. Fully verified. | **Low** |
| **3** | **Concurrency Safety & Deterministic Locking** | **PASS** | `AccountRepository.findByIdWithLock` using `@Lock(LockModeType.PESSIMISTIC_WRITE)` (`SELECT FOR UPDATE`). Transfer lock acquisition ordered deterministically by UUID. Deposit review locks deposit row. Tested in [`DepositConcurrencyTest.java`](../src/test/java/com/ledgerline/deposits/DepositConcurrencyTest.java), [`WithdrawalConcurrencyTest.java`](../src/test/java/com/ledgerline/withdrawals/WithdrawalConcurrencyTest.java), and [`TransferConcurrencyTest.java`](../src/test/java/com/ledgerline/transfers/TransferConcurrencyTest.java). | None. Verified against live PostgreSQL. | **Low** |
| **4** | **Zero-Overdraft Prevention** | **PASS** | Database constraint `chk_accounts_balance CHECK (balance >= 0)` in `V1__initial_schema.sql` combined with pre-condition checks under pessimistic write lock in `WithdrawalService` and `TransferService`. | None. Fully verified. | **Low** |
| **5** | **Append-Only Audit Trail** | **PASS** | [`AuditLog.java`](../src/main/java/com/ledgerline/audit/entity/AuditLog.java), [`AuditService.java`](../src/main/java/com/ledgerline/audit/service/AuditService.java). Schema contains no modification/deletion endpoints. `ledgerline_app` role has `REVOKE TRUNCATE`. Tested in [`FinancialIntegrityIntegrationTest.java`](../src/test/java/com/ledgerline/audit/FinancialIntegrityIntegrationTest.java). | None. Fully verified. | **Low** |
| **6** | **Authentication and RBAC** | **PASS** | Spring Security 6, BCrypt hashing, stateless JWT with `ROLE_ADMIN` and `ROLE_USER`. Ownership enforcement via [`AccountOwnershipService.java`](../src/main/java/com/ledgerline/accounts/service/AccountOwnershipService.java). Tested in [`SecurityIntegrationTest.java`](../src/test/java/com/ledgerline/security/SecurityIntegrationTest.java) (12 tests). | None. Fully verified. | **Low** |
| **7** | **Customer Onboarding & Account Management** | **PASS** | Public self-registration (`POST /api/auth/register`) auto-provisions active account with ₹0.00 balance. Customer my-account query (`GET /api/accounts/my-account`) and admin account query (`GET /api/admin/accounts`). Tested in [`AuthServiceTest.java`](../src/test/java/com/ledgerline/auth/service/AuthServiceTest.java) and [`AuthControllerTest.java`](../src/test/java/com/ledgerline/auth/controller/AuthControllerTest.java). | None. Fully verified. | **Low** |
| **8** | **Redis-Backed Rate Limiting** | **PARTIAL** | [`RateLimiterService.java`](../src/main/java/com/ledgerline/ratelimit/service/RateLimiterService.java) (atomic Lua sliding window, user vs IP keying, configurable tiers, fail-open/fail-closed policies). Unit & integration tests pass with mocked Redis and offline fail-open verification. Live Redis cluster not tested. | Run integration test against a live running Redis daemon if desired. | **Medium** (Core logic verified; live Redis container unverified on Windows host). |
| **9** | **First-Admin Bootstrap** | **PASS** | [`AdminBootstrapRunner.java`](../src/main/java/com/ledgerline/config/AdminBootstrapRunner.java) securely seeds initial admin from `INITIAL_ADMIN_*` environment variables on first boot if no admin exists. Tested in [`AdminBootstrapRunnerTest.java`](../src/test/java/com/ledgerline/config/AdminBootstrapRunnerTest.java). | None. Fully verified. | **Low** |
| **10** | **PostgreSQL Database Roles & Health Checks** | **PASS** | Separate `ledgerline_migration` (DDL+DML) and `ledgerline_app` (strict DML only) roles created via [`scripts/db-init-roles.sql`](../scripts/db-init-roles.sql). Tested in [`DatabaseRoleSecurityTest.java`](../src/test/java/com/ledgerline/database/DatabaseRoleSecurityTest.java) (SQLState 42501 on DDL). Actuator liveness/readiness configured in [`application.yml`](../src/main/resources/application.yml) and tested in [`HealthCheckIntegrationTest.java`](../src/test/java/com/ledgerline/health/HealthCheckIntegrationTest.java). | None. Fully verified against live PostgreSQL. | **Low** |
| **11** | **API Documentation** | **PASS** | SpringDoc OpenAPI 3 / Swagger UI (`/swagger-ui/index.html`, `/v3/api-docs`). Postman collection created at `docs/postman/LedgerLine.postman_collection.json`. | Ensure Postman collection and Swagger guide are exposed in Git. | **Low** |
| **12** | **Automated Concurrency & Idempotency Tests** | **PASS** | Automated test suite contains 146 passing tests covering concurrent deposit approvals, simultaneous withdrawals, bidirectional transfer deadlock prevention, idempotent replays, and payload hash mismatches. | None. Fully verified. | **Low** |

---

## 3. Challenge Deliverables & Artefacts Matrix

| Deliverable | Required By | Status | Current State | Missing Action | Submission Risk |
|---|---|---|---|---|---|
| **`README.md`** | Standard Challenge Spec | **FAIL** | Not present in project root. | Create comprehensive root `README.md` documenting project overview, tech stack, architecture, quick start, API endpoints, testing, and deployment. | **HIGH (Blocker)** |
| **`THREATS.md`** | BalanceVault Security Deliverable | **FAIL** | Not present in project. | Create `THREATS.md` documenting threat model (STRIDE / financial vectors: double spending, race conditions, replay attacks, negative balance attacks, privilege escalation, rate-limit bypassing, and mitigations). | **HIGH (Blocker)** |
| **`PROMPTS.md`** | Challenge Transparency Spec | **PARTIAL** | Prompt history is stored internally in `editor/prompt-history/prompt-*.md`, but `PROMPTS.md` does not exist in root. | Generate root `PROMPTS.md` summarizing the AI collaboration trajectory, prompt history index, and tooling attribution. | **HIGH (Blocker)** |
| **API Documentation** | Challenge Spec | **PASS (Local) / PARTIAL (Git)** | OpenAPI 3 at `/swagger-ui/index.html` and Postman collection at `docs/postman/LedgerLine.postman_collection.json`. However, `docs/` is currently ignored by `.gitignore`! | Decide whether to un-ignore `docs/postman/` or include Postman collection and API docs in the tracked repository. | **HIGH (Blocker)** |
| **Automated Test Evidence** | Challenge Spec | **PASS** | 146 tests executed with 0 failures, logged in `editor/implementation-logs/` and Surefire reports. | Summarize test command and pass matrix in `README.md`. | **Low** |
| **Technical Write-Up** | Challenge Spec | **PARTIAL** | Extensive architecture docs exist in `docs/` (`01-project-scope.md` through `07-deployment-guide.md`), but they are currently ignored in `.gitignore`. | Un-ignore `docs/` or consolidate architectural write-up into root deliverables. | **HIGH (Blocker)** |
| **Demo Video & Accessible Link** | Submission Requirement | **UNVERIFIED** | No demo video recorded; no hosted public URL provided. | User must record application walkthrough video and host if required by evaluators. | **HIGH (Blocker)** |
| **GitHub Repository & Submission Links** | Submission Requirement | **PASS (Local)** | Remote `origin/main` configured; initial commit `1c05703` pushed. | Verify final deliverables are committed and pushed. | **Medium** |

---

## 4. Critical Compliance Discrepancies & Clarifications

### 4.1 Prisma Requirement vs Spring Data JPA

- **Specification Requirement**: The hiring challenge brief mentions `PostgreSQL / Prisma`.
- **Actual Implementation**: Java 21, Spring Boot 3.3.5, Spring Data JPA (Hibernate 6.5), and Flyway.
- **Hiring Team Status**: **UNCONFIRMED**. The hiring team has not issued an official written waiver or clarification confirming Spring Data JPA as a direct substitute for Prisma.
- **Compliance Position**:
  - We do **not** claim Spring Data JPA satisfies a literal Prisma requirement.
  - However, Spring Data JPA + Flyway fulfills all architectural and functional goals (strict typing, schema migrations, parameterized queries, connection pooling, pessimistic locking, atomic transactions).
  - **Action**: Must be explicitly documented in `README.md` and submission notes under "Technology Stack & Architecture Justification" so evaluators understand the deliberate enterprise modular monolith design.

### 4.2 Redis Testing: Mocked/Degraded vs Live Cluster

- **Specification Requirement**: Redis-backed API rate limiting.
- **Actual Implementation**:
  - `RateLimiterService` executes an atomic Lua script sliding-window log.
  - Tests verify sliding window logic with Mockito-mocked Redis template (`RateLimiterServiceTest`).
  - Web filter tests verify tier selection, header population, and HTTP 429 generation (`RateLimitingFilterTest`, `RateLimitingIntegrationTest`).
  - Failure isolation tests verify that when Redis is offline on `127.0.0.1:6379`, requests proceed in degraded mode under `FAIL_OPEN` policy with `X-RateLimit-Status: bypass-redis-unavailable`, while Actuator readiness reports `503 DOWN` and liveness remains `200 UP`.
- **Limitation**: A live standalone Redis server was not active on the host machine during test execution.
- **Compliance Position**: Fully compliant logically and architecturally. Live Redis cluster execution is ready via `docker compose up` once Docker is available.

### 4.3 Docker Deployment Limitations

- **Specification Requirement**: Dockerized deployment with health checks.
- **Actual Implementation**:
  - Multi-stage `Dockerfile` created with non-root security.
  - `docker-compose.yml` configures `postgres`, `redis`, and `app` services, container health checks, and `service_healthy` dependencies.
  - Database and Redis ports are bound strictly to `127.0.0.1` and isolated on `ledgerline-net`.
- **Limitation**: Docker Desktop is not running/installed on the Windows host. Therefore, `docker compose up` could not be executed or verified on this machine.
- **Compliance Position**: Docker configuration files are syntactically and structurally correct. The deployment guide [`docs/07-deployment-guide.md`](07-deployment-guide.md) provides exact steps for evaluators to run the containerized stack.

### 4.4 `.gitignore` Masking of `docs/` and Evaluator Visibility

- **Critical Finding**:
  In `.gitignore`, lines 2 and 5 contain:
  ```gitignore
  /docs/
  /editor/
  ```
  Consequently:
  - All architecture documentation (`docs/01-project-scope.md` through `docs/07-deployment-guide.md`), database schema docs, postman collections, and technical decision logs are **ignored by Git**!
  - When the hiring team clones the GitHub repository, they will see only source code, but **zero documentation**, **no Postman collection**, **no prompt history**, and **no deployment guide**.
- **Action**: Must be resolved before submission. Either remove `/docs/` from `.gitignore` so project documentation is tracked, or copy the essential submission artefacts (`README.md`, `THREATS.md`, `PROMPTS.md`, Postman collection) into tracked locations.

---

## 5. Prioritized Action Plan & Remaining Work

### Priority 1: Mandatory Blockers (Must Complete Before Final Submission)

1. **Create Root `README.md`**:
   - Project name, problem statement, and executive architecture summary.
   - Technology stack justification (Java 21 / Spring Boot / Spring Data JPA + Flyway vs Prisma note).
   - Setup & Quickstart guide (Docker Compose and local Maven).
   - Core financial safety highlights (Double-entry, pessimistic locking, zero overdraft, idempotency).
   - API endpoints overview with Swagger and Postman links.
   - Test execution instructions and pass summary.
2. **Create Root `THREATS.md`**:
   - Threat modeling document addressing financial fraud vectors:
     - Race conditions in simultaneous withdrawals / deposit approvals.
     - Bidirectional transfer deadlocks.
     - Negative balance / integer overflow / floating-point rounding attacks.
     - Idempotency replay attacks and payload tampering.
     - Horizontal privilege escalation (account ownership bypass).
     - Rate limit bypass / brute-force authentication attacks.
     - Audit log tampering.
3. **Create Root `PROMPTS.md`**:
   - Compilation and index of all prompt engineering sessions (Tasks 001–011), preserving AI transparency and evaluation integrity.
4. **Resolve Documentation Tracking in Git**:
   - Update `.gitignore` to allow tracking of `docs/` (including `docs/postman/` and architecture guides) so evaluators receive the complete submission.
5. **Record Demo Video & Submission Form**:
   - Record a 3–5 minute video walking through customer registration, deposit request, admin approval, double-entry verification, instant withdrawal, internal transfer, idempotency replay, and rate limiting.

### Priority 2: Optional Improvements (Nice-to-Have, Non-Blocking)

1. **Frontend Polish & Error Handling**:
   - Ensure rate limit HTTP 429 notifications display user-friendly toast messages.
2. **Live Redis Smoke Test**:
   - If Redis is installed in a staging/evaluator environment, run end-to-end smoke tests against live Redis.

---

## 6. Conclusion & Recommendation

The core LedgerLine banking engine is **technically robust, financially sound, and verified by 146 automated tests**.

However, from a **challenge submission completeness** standpoint, the project is currently at risk due to missing root deliverables (`README.md`, `THREATS.md`, `PROMPTS.md`, demo video) and the fact that `docs/` is ignored by `.gitignore`.

**Recommendation**:
Wait for user decision and approval on:
1. Creating `README.md`, `THREATS.md`, and `PROMPTS.md` in the repository root.
2. Un-ignoring `docs/` in `.gitignore` so all architectural documentation and the Postman collection are included in Git.
3. Final verification and commit push.


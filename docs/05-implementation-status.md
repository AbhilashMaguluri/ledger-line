
# LedgerLine — Implementation Status

## 1. Project Setup

- [x] React + Vite frontend created.
- [x] Java 21 configured (Eclipse Temurin JDK 21).
- [x] Maven configured (Maven Wrapper 3.3.2 / Apache Maven 3.9.9).
- [x] Spring Boot backend foundation created (v3.3.5).
- [x] PostgreSQL database datasource configured via environment variables.
- [x] Flyway migrations configured.
- [x] Spring Security configuration started (stateless, `/api/health` permitted).
- [x] /api/health endpoint implemented and verified.
- [x] Frontend foundation, configuration, routing, and shared components implemented.

## 2. Architecture

- [x] Modular Monolith selected.
- [x] Package-by-Feature architecture selected.
- [x] Backend package structure created under `com.ledgerline`.

## 3. Documentation

- [x] Project scope documented.
- [x] Architecture documented.
- [x] Business workflows documented.
- [x] Technical decisions documented.
- [x] Database-independent design documented (`docs/06-database-independent-design.md`).
- [x] Implementation status maintained.

## 4. Pending Implementation

- [x] Database schema design (Flyway `V1__initial_schema.sql` with tables, checks, indexes, and seeded settlement account).
- [x] JPA entities and repositories implemented across all 8 core modules.
- [x] First-admin bootstrap runner implemented and tested.
- [x] Authentication endpoints & JWT/session tokens.
- [x] Role-based authorisation guards (ROLE_ADMIN, ROLE_USER).
- [x] Account management service & endpoints (Customer my-account and admin accounts query).
- [x] Deposit workflow service & endpoints (submit, review, approval, rejection, and balanced ledger posting).
- [x] Withdrawal workflow service & endpoints (instant withdrawals, pessimistic row locking, zero-overdraft balance validation, and balanced ledger posting).
- [x] Internal transfers & transaction service (deterministic row locking, zero-overdraft balance validation, balanced ledger entries, and audit logging).
- [x] Double-entry ledger service (integrated with deposit, withdrawal, and transfer processing balancing against SYSTEM_SETTLEMENT and user counterparties).
- [x] Idempotency service & integrity audit (IdempotencyService with lease management, payload hash matching, HTTP 422 mismatch rejection, HTTP 409 conflict, failure recovery, and coverage across deposits, withdrawals, and transfers).
- [x] Concurrency control & row-locking tests (automated concurrency tests for concurrent deposit approvals, simultaneous withdrawals, and bidirectional transfer deadlocks verified against PostgreSQL).
- [x] Append-only audit trail service (AuditService recording deposit, withdrawal, transfer, and governance events with immutable schema).
- [x] Account ownership checks (verified with customer and admin bypass).
- [x] Backend tests executed and passing (146 unit, security, concurrency, idempotency, rate limiting, health probes, and database role/integration tests passing against live PostgreSQL).
- [x] PostgreSQL Flyway migrations and schema validation verified against live database.
- [x] Redis API Rate Limiting implemented and verified (RateLimiterService with atomic Lua sliding window, RateLimitingFilter with user vs. IP client keying, configurable tiers, fail-open/fail-closed policies, HTTP 429 response, and standard headers).
- [x] Frontend Stage 1: API Contract Correction & Live Verification (Auth, Customer Accounts, Deposits submit/history, Admin Deposit review/approval/rejection, and Instant Withdrawals submit/history connected to real Spring Boot endpoints and verified against PostgreSQL).
- [x] Backend Stage 2: Internal Transfers & Consolidated Transaction History Endpoints (implemented, security hardened, and verified with 117 unit/integration tests and live PowerShell end-to-end verification).
- [x] Frontend Stage 3: Internal Transfers & Unified Transaction Ledger Feed Integration (connected POST /api/transfers, GET /api/transactions/my-transactions, GET /api/accounts/{id}/transactions, and GET /api/transactions/{id} with idempotency, direction indicators, pagination, live dashboard feed, and 12/12 verified tests).
- [x] Frontend Stage 4: Final Frontend QA, Contract Audit & Release Readiness (comprehensive API contract audit, 14-step browser end-to-end QA with visual evidence, responsive testing across mobile/tablet/desktop, health probe alignment, client-side pagination for admin directories, zero-error production build, and 135/135 backend tests passing).
- [x] Deployment configuration, Database Roles & Health Checks (Task 010: separate least-privilege roles `ledgerline_app` and `ledgerline_migration`, `scripts/db-init-roles.sql`, Spring Boot Actuator `/actuator/health/liveness` and `/actuator/health/readiness` probes with resilient failure isolation, production Docker Compose networking and health checks, and `docs/07-deployment-guide.md`).
- [x] API documentation (OpenAPI 3 / Swagger UI and Postman collection at docs/postman/LedgerLine.postman_collection.json).
- [x] Final BalanceVault Challenge Compliance Audit (Task 011: comprehensive audit against Snovasys challenge requirements, deliverables gap analysis, Prisma/Redis/Docker discrepancy analysis, and prioritized action plan documented in `docs/11-final-challenge-compliance-audit.md`).
- [x] Challenge Deliverables Finalization (Task 012 / Stage 5: comprehensive root `README.md`, System Architecture `docs/02-architecture.md`, Database Architecture `docs/08-database-architecture.md`, Financial Lifecycle `docs/11-financial-transaction-lifecycle.md`, Security Architecture `docs/12-security-architecture.md`, Live Demo Script `docs/13-hiring-challenge-demo-script.md`, Technical Interview Guide `docs/14-technical-interview-prep.md`, and Git hygiene configuration).
- [x] Stage 5: Final Hiring Challenge Preparation & Submission Readiness (12/12 automated end-to-end financial verification tests passing against clean test accounts, verified DEBIT/CREDIT journals, deposit approval/rejection, instant withdrawals, idempotency, overdraft blocks, self-transfer blocks, and unauthorized access rejections).
- [x] Cloud Deployment Preparation (Task 013: Render + Neon + Upstash + Vercel compatibility; dynamic `PORT` binding; Neon direct compute `FLYWAY_URL` vs. pooled runtime `DB_URL`; dynamic `current_database()` in `scripts/db-init-roles.sql`; Upstash `rediss://` TLS parsing; Spring Security configurable CORS `CORS_ALLOWED_ORIGINS`; Vercel SPA rewrites via `frontend/vercel.json` and `VITE_API_BASE_URL` client routing; multi-provider `.env.example`; 147 passing tests).
- [ ] Demo video recording and final challenge submission upload.

## 5. Resolved and Open Decisions

- [x] User and account provisioning policy: RESOLVED (Public self-registration auto-creates ₹0.00 default account).
- [x] Withdrawal policy: RESOLVED (Instant withdrawal with pessimistic locking and zero-overdraft check).
- [x] Rate limiting infrastructure: RESOLVED (Redis sliding-window rate limiter implemented with configurable tiers and explicit fail-open/fail-closed policies).
- [x] First-admin bootstrap: RESOLVED (ApplicationRunner using environment variables).
- [x] Double-entry settlement account: RESOLVED (`SYSTEM_SETTLEMENT` pre-seeded).
- [ ] PostgreSQL / Prisma challenge specification vs Spring Data JPA backend stack unresolved.

## 6. Documentation Rule

Update this file whenever implementation progress changes.

Never mark functionality complete until it has actually been implemented and verified.

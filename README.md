# LedgerLine — Personal Money Management & Double-Entry Ledger Platform

> **Snovasys Fresher Hiring Challenge 2026**  
> *Production-grade financial transaction engine and personal money management application built with Spring Boot, PostgreSQL, and React.*

---

## 1. Project Overview & Problem Statement

Modern financial systems require absolute data integrity, deterministic concurrency control, strict double-entry accounting, and robust defense against fraud and double-spending. Many consumer money management tools rely on loose balance columns and optimistic client calculations that break down under concurrent transactions, network latency, or duplicate submissions.

**LedgerLine** solves this by implementing an enterprise-grade banking and money management application adhering to the core tenets of financial engineering:
- **Zero-Sum Double-Entry Bookkeeping**: Every financial adjustment is backed by equal and opposite debits and credits.
- **Pessimistic Concurrency & Deadlock Prevention**: Acyclic row-level locking ensures race-condition-free transfers and withdrawals.
- **Strict Idempotency**: Cryptographically hashed RFC4122 v4 UUID keys prevent duplicate execution during network retries.
- **Role-Based Governance**: Clear operational separation between retail customers (`ROLE_USER`) and platform supervisors (`ROLE_ADMIN`).
- **Least-Privilege Security**: Isolated database roles preventing runtime schema tampering.

---

## 2. Core Features

### 👤 Customer Capabilities
- **Frictionless Self-Registration & Onboarding**: Automatically provisioned account with unique account number (`LL-XXXXXXXXXX`) and settled initial balance of ₹0.00.
- **Two-Phase Deposit Workflow**: Submit deposit requests with bank counterfoil references; funds remain pending until administrative review.
- **Instant Withdrawals**: Real-time fund disbursements with instant balance reduction and strict overdraft prevention.
- **Internal Account-to-Account Transfers**: Fast, secure peer-to-peer transfers using account numbers or UUIDs with client-side idempotency protection.
- **Consolidated Financial Journal**: Unified transaction feed displaying deposits, withdrawals, and transfers with high-contrast `CREDIT` (+₹) and `DEBIT` (-₹) indicators, counterparty attribution, and interactive audit inspection modals.
- **Real-Time Telemetry**: Live connection status indicator monitoring Spring Boot Actuator health probes.

### 🛡️ Administrative Capabilities
- **Deposit Review & Clearing Queue**: Inspect pending customer deposits, review external references, and approve with clearing notes or reject with auditable reason codes.
- **User & Account Registries**: Paginated directories inspecting all platform users, roles, account statuses, and system settlement balances.
- **Zero-Sum Clearing Verification**: Track the central `SYSTEM_SETTLEMENT` clearing account balancing all customer assets.

---

## 3. Technology Stack

| Layer | Technologies & Tools |
| :--- | :--- |
| **Frontend** | React 19, TypeScript 5.8, Vite 8.3, Tailwind CSS 3.4, Lucide React Icons, Axios |
| **Backend** | Java 21 (Temurin), Spring Boot 3.3.5, Spring Security 6, Spring Data JPA, Hibernate 6, HikariCP |
| **Database** | PostgreSQL 18.0, Flyway 10 (Schema Migrations) |
| **Caching & Limiting** | Redis 7.x, Spring Data Redis, Atomic Redis Lua Scripts |
| **Testing** | JUnit 5, Mockito, Spring Boot MockMvc, AssertJ, PowerShell Test Automation |
| **DevOps & Containers**| Docker, Docker Compose, Multi-Stage Builds |

---

## 4. System Architecture

LedgerLine is engineered as a **Modular Monolith** organized by **Package-by-Feature** boundaries within a single deployable unit:

```mermaid
flowchart TD
    Client["React 19 + TypeScript SPA\n(Vite Dev / Nginx Production)"]
    
    subgraph SpringBoot ["LedgerLine Backend (Spring Boot 3.3.5)"]
        RLFilter["RateLimitingFilter\n(Redis Sliding Window)"]
        JWTFilter["JwtAuthenticationFilter\n(HMAC-SHA256 Token)"]
        
        subgraph Modules ["Domain Modules"]
            AuthMod["auth & users"]
            AccMod["accounts"]
            DepMod["deposits"]
            WdrMod["withdrawals"]
            TrfMod["transfers"]
            LedgerMod["ledger (Double-Entry Engine)"]
            IdemMod["idempotency"]
            AuditMod["audit"]
        end
    end
    
    subgraph Data ["Persistence & Cache"]
        Postgres[("PostgreSQL 18.0\nACID Relational Database")]
        RedisStore[("Redis 7.x\nRate Limiting Store")]
    end
    
    Client -->|REST API over HTTP| RLFilter
    RLFilter --> JWTFilter
    JWTFilter --> Modules
    RLFilter -.->|Atomic Lua| RedisStore
    Modules -->|HikariCP / JPA| Postgres
```

---

## 5. Directory & Package Structure

```
LedgerLine/
├── .env.example                     # Environment configuration template
├── docker-compose.yml               # Multi-container orchestration (DB, Redis, App)
├── Dockerfile                       # Multi-stage production container build
├── pom.xml                          # Maven build dependencies & plugins
├── README.md                        # Master project documentation
│
├── docs/                            # Comprehensive Project Documentation
│   ├── 01-project-scope.md          # Scope and requirements specification
│   ├── 02-architecture.md           # System architecture and layer boundaries
│   ├── 03-business-workflows.md     # Business requirements and flow definitions
│   ├── 04-technical-decisions.md    # Architecture decision records (ADRs)
│   ├── 05-implementation-status.md  # Detailed feature implementation tracking
│   ├── 06-database-independent.md   # SQL portability & schema independence
│   ├── 07-deployment-guide.md       # Operational deployment & runbook
│   ├── 08-database-architecture.md  # Detailed schema, constraints & least-privilege roles
│   ├── 09-edge-cases.md             # Edge case handling and failure resilience
│   ├── 10-decision-log.md           # Discussion and technical resolution log
│   ├── 12-security-architecture.md  # JWT, RBAC, IDOR guards & database roles
│   ├── 13-hiring-challenge-demo.md  # Step-by-step evaluator demonstration script
│   ├── 14-technical-interview.md    # Technical interview Q&A and architecture defenses
│   ├── 15-financial-lifecycle.md    # Financial transaction state machines & flows
│   └── postman/                     # Postman collections & environment files
│
├── frontend/                        # React 19 Frontend Application
│   ├── src/
│   │   ├── api/                     # Axios API clients (auth, accounts, financial, admin)
│   │   ├── components/              # Common UI controls, cards, layouts, and tables
│   │   ├── context/                 # AuthContext and HealthContext
│   │   ├── pages/                   # Landing, Auth, Dashboard, Transfers, Admin pages
│   │   ├── types/                   # TypeScript DTO interfaces
│   │   └── utils/                   # Currency formatters, UUID validators
│   ├── package.json
│   └── vite.config.ts
│
├── scripts/
│   └── db-init-roles.sql            # PostgreSQL role provisioning (least privilege)
│
└── src/main/java/com/ledgerline/    # Spring Boot Core Application
    ├── accounts/                    # Account entities, balance queries, ownership checks
    ├── audit/                       # Immutable security & financial audit trail
    ├── auth/                        # Registration, login, and JWT tokens
    ├── common/                      # ApiResponse envelope, GlobalExceptionHandler
    ├── config/                      # Web, Security, Actuator, and Admin bootstrap
    ├── deposits/                    # Customer submission & Admin review workflow
    ├── idempotency/                 # RFC4122 v4 UUID deduplication engine
    ├── ledger/                      # Double-entry balanced journal engine
    ├── ratelimit/                   # Redis sliding-window filter & failure policy
    ├── security/                    # Spring Security filter chain & UserPrincipal
    ├── transactions/                # Consolidated transaction feed & detail views
    ├── transfers/                   # Internal account transfer service
    ├── users/                       # User identities, profiles, and directories
    └── withdrawals/                 # Instant withdrawal & overdraft protection
```

---

## 6. Financial Mechanics & Consistency

### Double-Entry Accounting
Every transaction records equal and opposite debits and credits satisfying $\sum \text{Debits} = \sum \text{Credits}$:
- **Deposit Approval**: Credits Customer Account ($+\text{INR}$); Debits `SYSTEM_SETTLEMENT` Clearing Account ($-\text{INR}$).
- **Withdrawal**: Debits Customer Account ($-\text{INR}$); Credits `SYSTEM_SETTLEMENT` Clearing Account ($+\text{INR}$).
- **Internal Transfer**: Debits Source Account ($-\text{INR}$); Credits Destination Account ($+\text{INR}$).

### Pessimistic Concurrency & Deadlock Prevention
To prevent race conditions during simultaneous bidirectional transfers (e.g., Alice sending to Bob while Bob sends to Alice), locks are always acquired in strictly sorted ascending UUID order:
```java
Account firstLock = sourceId.compareTo(destId) < 0 ? sourceAccount : destAccount;
Account secondLock = sourceId.compareTo(destId) < 0 ? destAccount : sourceAccount;
accountRepository.findByIdForUpdate(firstLock.getId());
accountRepository.findByIdForUpdate(secondLock.getId());
```
This guarantees an acyclic wait graph, mathematically eliminating database deadlocks.

### Idempotency Protection
Transfers pass an `Idempotency-Key` header with a client-generated RFC4122 v4 UUID. The backend stores a SHA-256 hash of the payload. If an identical request arrives while processing, it returns `409 Conflict`. If retried after completion, it serves the cached response without debiting twice. If a key is reused with modified amounts or recipients, it rejects with `422 Unprocessable Entity`.

---

## 7. Prerequisites

Before running LedgerLine, ensure you have the following installed:
- **Java Development Kit (JDK)**: OpenJDK 21 or higher.
- **Node.js**: v18.x, v20.x, or v22.x with `npm`.
- **PostgreSQL**: PostgreSQL 15, 16, 17, or 18.
- **Redis**: Redis 6.x or 7.x (optional for standalone dev; built-in `FAIL_OPEN` policy allows running without Redis).
- **Docker & Docker Compose**: Optional for containerized deployment.

---

## 8. Installation & Setup Instructions

### Step 1: Clone Repository
```bash
git clone https://github.com/AbhilashMaguluri/ledger-line.git
cd ledger-line
```

### Step 2: Database Configuration
Log into your local PostgreSQL instance and provision the database and least-privilege roles:
```bash
psql -U postgres -f scripts/db-init-roles.sql
```
*(Alternatively, create database `ledgerline` using standard postgres superuser).*

### Step 3: Configure Environment Variables
Copy `.env.example` to `.env`:
```bash
cp .env.example .env
```
Ensure database credentials match your local PostgreSQL configuration:
```env
DB_URL=jdbc:postgresql://localhost:5432/ledgerline
DB_APP_USER=ledgerline_app
DB_APP_PASSWORD=app_secure_password
FLYWAY_USER=ledgerline_migration
FLYWAY_PASSWORD=migration_secure_password
INITIAL_ADMIN_PASSWORD=change_this_secure_admin_password
```

---

## 9. Running the Application

### Option A: Running with Docker Compose (Recommended)
Launch the entire multi-tier stack (PostgreSQL, Redis, and Spring Boot backend) with one command:
```bash
docker-compose up -d
```

### Option B: Running Manually (Local Development)

#### 1. Start Spring Boot Backend:
```bash
# Windows
.\mvnw.cmd spring-boot:run

# Linux / macOS
./mvnw spring-boot:run
```
The backend initializes Flyway migrations, bootstraps the default administrator account, and starts listening on **`http://localhost:8080`**.

#### 2. Start React Frontend:
In a separate terminal window:
```bash
cd frontend
npm install
npm run dev
```
The frontend dev server starts on **`http://localhost:5173`** with an automated proxy forwarding `/api` calls to port 8080.

---

## 10. Running Automated Tests

LedgerLine includes a comprehensive automated test suite spanning unit, security, concurrency, idempotency, rate limiting, and end-to-end integration tests:

### Run Backend Regression Tests:
```bash
.\mvnw.cmd test
```
- **Total Tests**: 146 tests passing with 0 failures, 0 errors, and 0 skipped.
- Covers pessimistic locking, bidirectional transfer deadlock prevention, double-entry integrity, and database role restrictions.

### Run Frontend Verification & Build:
```bash
cd frontend
npm run build
```
- Executes strict TypeScript compilation (`tsc`) and Vite production bundle packaging with 0 errors.

---

## 11. Quick Demonstration Scenario

For evaluators reviewing the platform:
1. Open `http://localhost:5173/register` and register **Customer Alice** (`alice@ledgerline.com`). Note initial balance: **₹0.00**.
2. Go to **Deposits**, submit ₹10,000.00 (`SLIP-101`). Status appears as **`PENDING`**.
3. In a private tab, log in as **Admin** (`admin@ledgerline.com` / `change_this_secure_admin_password`).
4. Navigate to **Admin Deposits**, approve Alice's deposit with review note *"Verified"*.
5. Return to Alice's dashboard: settled balance updates instantly to **₹10,000.00**.
6. Register **Customer Bob** (`bob@ledgerline.com`).
7. From Alice's account, navigate to **Transfers**, enter Bob's account number, amount ₹3,500.00, and click **Execute Transfer**.
8. Verify Alice's balance drops to **₹6,500.00** and Bob's balance reflects **₹3,500.00**.
9. Navigate to **Transaction Ledger**: Alice sees `DEBIT` (-₹3,500.00) and Bob sees `CREDIT` (+₹3,500.00).
10. Click any row to view the full **Transaction Audit Record Modal**.

---

## 12. Known Limitations & Future Enhancements

- **Currency Support**: Core operations currently operate in Indian Rupees (`INR`). Cross-currency exchange rate conversions are architected in entities but reserved for future releases.
- **External Payment Gateways**: Deposits and withdrawals simulate core banking clearing queues; direct integration with external UPI / Razorpay / Stripe webhooks can be wired to the existing `DepositService`.
- **Two-Factor Authentication (2FA)**: Standard JWT authentication is active; TOTP / SMS 2FA can be incorporated into the Spring Security filter chain.

---

## 13. Documentation Index

For complete architectural and technical details, consult the `docs/` directory:
- [docs/02-architecture.md](docs/02-architecture.md) — System Architecture & Layer Boundaries
- [docs/08-database-architecture.md](docs/08-database-architecture.md) — Database Schema & Least-Privilege Roles
- [docs/12-security-architecture.md](docs/12-security-architecture.md) — Security, JWT, RBAC & Idempotency
- [docs/13-hiring-challenge-demo-script.md](docs/13-hiring-challenge-demo-script.md) — Evaluator Live Demonstration Script
- [docs/14-technical-interview-prep.md](docs/14-technical-interview-prep.md) — Technical Interview Q&A & Architecture Defenses
- [docs/15-financial-transaction-lifecycle.md](docs/15-financial-transaction-lifecycle.md) — Transaction State Machines & Workflows

---

## 14. License & Challenge Attribution

Developed for the **Snovasys Fresher Hiring Challenge 2026** (Challenge Name: *BalanceVault* / Implementation Project: *LedgerLine*).  
Author: **Abhilash Maguluri** (`abhilashmaguluri434@gmail.com`).

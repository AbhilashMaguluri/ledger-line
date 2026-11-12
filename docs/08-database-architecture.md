# LedgerLine — Database Architecture & Schema Design

## 1. Overview & Engine Specification

LedgerLine uses **PostgreSQL 18.0** as its foundational system of record. Financial ledgers demand strict serializability, check constraints, foreign key referential integrity, and atomic transactions that only a mature relational database can provide.

- **Schema Management**: Flyway migration scripts (`src/main/resources/db/migration/V1__initial_schema.sql`).
- **Isolation Level**: Read Committed with explicit `PESSIMISTIC_WRITE` row-level locks (`SELECT ... FOR UPDATE`).
- **Monetary Precision**: All currency balances and transaction quantities use `NUMERIC(19, 4)` to eliminate floating-point rounding errors.
- **Auditing**: Append-only ledger entries and security audit logs with database-enforced non-nullable foreign keys and check constraints.

---

## 2. Entity-Relationship Model

```mermaid
erDiagram
    USERS ||--o{ ACCOUNTS : "owns"
    ACCOUNTS ||--o{ DEPOSITS : "funds"
    ACCOUNTS ||--o{ WITHDRAWALS : "debits"
    ACCOUNTS ||--o{ FINANCIAL_TRANSACTIONS : "source of"
    ACCOUNTS ||--o{ FINANCIAL_TRANSACTIONS : "destination of"
    FINANCIAL_TRANSACTIONS ||--|{ LEDGER_ENTRIES : "contains balanced"
    ACCOUNTS ||--|{ LEDGER_ENTRIES : "posts against"
    USERS ||--o{ AUDIT_LOGS : "triggers"
    IDEMPOTENCY_KEYS ||--o| FINANCIAL_TRANSACTIONS : "deduplicates"

    USERS {
        uuid id PK
        varchar full_name
        varchar email UK
        varchar password_hash
        varchar role
        varchar status
        timestamp created_at
        timestamp updated_at
    }

    ACCOUNTS {
        uuid id PK
        uuid user_id FK
        varchar account_number UK
        numeric balance "CHECK (balance >= 0)"
        varchar currency
        varchar status
        timestamp created_at
        timestamp updated_at
    }

    DEPOSITS {
        uuid id PK
        uuid account_id FK
        numeric amount "CHECK (amount > 0)"
        varchar currency
        varchar external_reference
        varchar status
        varchar review_notes
        timestamp created_at
        timestamp reviewed_at
    }

    WITHDRAWALS {
        uuid id PK
        uuid account_id FK
        numeric amount "CHECK (amount > 0)"
        varchar currency
        varchar status
        timestamp created_at
    }

    FINANCIAL_TRANSACTIONS {
        uuid id PK
        varchar reference_number UK
        varchar transaction_type
        varchar status
        numeric amount "CHECK (amount > 0)"
        varchar currency
        uuid source_account_id FK
        uuid destination_account_id FK
        varchar description
        timestamp created_at
        timestamp completed_at
    }

    LEDGER_ENTRIES {
        uuid id PK
        uuid transaction_id FK
        uuid account_id FK
        varchar entry_type "DEBIT / CREDIT"
        numeric amount "CHECK (amount > 0)"
        varchar currency
        timestamp created_at
    }

    IDEMPOTENCY_KEYS {
        uuid id PK
        varchar key_value UK
        uuid user_id FK
        varchar request_path
        varchar payload_hash
        varchar status "PENDING / COMPLETED / FAILED"
        integer response_status_code
        text response_body
        timestamp expires_at
        timestamp created_at
    }

    AUDIT_LOGS {
        uuid id PK
        uuid user_id FK
        varchar event_type
        varchar resource_type
        varchar resource_id
        varchar ip_address
        text metadata_json
        timestamp created_at
    }
```

---

## 3. Table Schema & Constraints

### 3.1 `users`
Represents customer identities and administrative operators.
- `id`: `UUID PRIMARY KEY DEFAULT gen_random_uuid()`
- `email`: `VARCHAR(255) UNIQUE NOT NULL`
- `role`: `VARCHAR(32) NOT NULL CHECK (role IN ('ROLE_USER', 'ROLE_ADMIN'))`
- `status`: `VARCHAR(32) NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED', 'CLOSED'))`

### 3.2 `accounts`
Holds the operational balances and ledger containers for customers and clearing operations.
- `account_number`: `VARCHAR(32) UNIQUE NOT NULL`
- `balance`: `NUMERIC(19, 4) NOT NULL DEFAULT 0.0000 CHECK (balance >= 0.0000)`
- **Zero-Overdraft Check Constraint**: The database level strictly prevents negative balances via `CHECK (balance >= 0.0000)`. Even if application code attempted an overdraft, PostgreSQL aborts the transaction with an integrity violation.
- **System Settlement Account**: Pre-seeded during migration with `account_number = 'SYSTEM_SETTLEMENT'` and `user_id = NULL`. Acts as the clearing counterparty for all external deposits and withdrawals.

### 3.3 `financial_transactions`
The central business transaction record for deposits, withdrawals, and internal transfers.
- `reference_number`: `VARCHAR(64) UNIQUE NOT NULL` (e.g., `TX-TRF-XXXX`, `TX-DEP-XXXX`, `TX-WDR-XXXX`).
- `transaction_type`: `VARCHAR(32) NOT NULL CHECK (transaction_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER'))`.
- `status`: `VARCHAR(32) NOT NULL CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED', 'REJECTED'))`.

### 3.4 `ledger_entries` (Double-Entry Invariant)
Immutable, append-only journal entries representing individual balance adjustments.
- `entry_type`: `VARCHAR(16) NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT'))`.
- **Invariance Rule**: For every `financial_transaction_id`, the sum of `DEBIT` entries must equal the sum of `CREDIT` entries.
- **Append-Only Property**: No `UPDATE` or `DELETE` statements are ever executed against `ledger_entries`. Adjustments are represented by compensating reversal entries.

### 3.5 `idempotency_keys`
Protects against duplicate submissions, double-clicks, and network retry collisions.
- `key_value`: `VARCHAR(128) UNIQUE NOT NULL` (client-provided RFC4122 v4 UUID).
- `payload_hash`: `VARCHAR(64) NOT NULL` (SHA-256 hash of the normalized request JSON).
- `status`: `VARCHAR(32) NOT NULL CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED'))`.
- `expires_at`: `TIMESTAMP WITH TIME ZONE NOT NULL` (TTL enforcement).

### 3.6 `audit_logs`
Immutable compliance trail tracking all authentication, authorization, financial approvals, and administrative mutations.
- `metadata_json`: Structured context including IP addresses, user agents, counterparty accounts, and monetary amounts.

---

## 4. Principle of Least Privilege Database Roles

LedgerLine provisions two separate database roles with distinct, non-overlapping privileges (`scripts/db-init-roles.sql`):

```mermaid
flowchart LR
    Flyway["Flyway Migration Engine\n(Runs during startup)"] -->|Authenticates as| RoleMig["ledgerline_migration\nRole"]
    App["Spring Boot Application\n(HikariCP Runtime Pool)"] -->|Authenticates as| RoleApp["ledgerline_app\nRole"]

    subgraph PostgreSQL ["PostgreSQL Database Server"]
        Schema["Schema: public"]
        Tables["Tables & Sequences"]
    end

    RoleMig -->|DDL Privileges: CREATE, ALTER, DROP\nDML Privileges: SELECT, INSERT, UPDATE, DELETE| Schema
    RoleApp -->|Strictly DML Only: SELECT, INSERT, UPDATE, DELETE\nUSAGE on Sequences\nZERO DDL (No CREATE/ALTER/DROP/TRUNCATE)| Tables
```

1. **`ledgerline_migration` (Migration Role)**:
   - Used exclusively by Flyway to apply schema migrations (`V1__initial_schema.sql`).
   - Granted `CREATE`, `ALTER`, and `DROP` privileges on schema `public`.
2. **`ledgerline_app` (Application Runtime Role)**:
   - Used by the running Spring Boot application via HikariCP.
   - Granted **strictly DML permissions**: `SELECT`, `INSERT`, `UPDATE`, `DELETE`, and `USAGE` on sequences.
   - **Zero DDL privileges**: Cannot execute `CREATE TABLE`, `DROP TABLE`, `ALTER TABLE`, or `TRUNCATE`. Even if an SQL injection vulnerability were introduced into application code, an attacker cannot modify or destroy table structures.

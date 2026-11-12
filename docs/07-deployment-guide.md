# LedgerLine — Deployment & Operations Guide

## 1. Overview & Architecture

LedgerLine is built as a production-grade Modular Monolith utilizing:
- **Runtime**: Java 21 LTS with Spring Boot 3.3.x.
- **Database**: PostgreSQL 16+ using relational double-entry ledger bookkeeping, row-level locking (`SELECT FOR UPDATE`), and Flyway migrations.
- **Cache & Rate Limiting**: Redis 7+ for distributed token bucket / sliding window rate limiting.
- **Security & Authorization**: Stateless JWT authentication with dual roles (`ROLE_ADMIN` and `ROLE_USER`) and least-privilege PostgreSQL roles.

---

## 2. Database Roles & Principle of Least Privilege

To ensure defense-in-depth and prevent privilege escalation, LedgerLine strictly enforces separate database roles:

### 2.1 Role Specifications

| Role Name | Scope | Permitted Privileges | Prohibited Privileges |
|---|---|---|---|
| `ledgerline_migration` | Schema Migrations (Flyway) | `CREATE`, `USAGE` on schema `public`; `ALL` on tables and sequences; full DDL (`CREATE TABLE`, `ALTER TABLE`, `DROP TABLE`). | Superuser privileges. |
| `ledgerline_app` | Application Runtime | `USAGE` on schema `public`; `SELECT`, `INSERT`, `UPDATE`, `DELETE` on all application tables; `USAGE`, `SELECT` on sequences. | `CREATE`, `DROP`, `ALTER`, `TRUNCATE`, database superuser. Cannot modify schema. |
| `postgres` (Admin) | Initialization only | Superuser provisioning; executed once during database cluster setup via `scripts/db-init-roles.sql`. | Not used by runtime application or Flyway. |

### 2.2 Repeatable Role Provisioning

The role setup script is located at [`scripts/db-init-roles.sql`](../scripts/db-init-roles.sql). It is idempotent and safe to re-run:

```bash
# Provision or update roles in PostgreSQL using administrative credentials:
psql -U postgres -d ledgerline -f scripts/db-init-roles.sql
```

In Docker Compose, this script is automatically mounted to `/docker-entrypoint-initdb.d/01-init-roles.sql` so roles are initialized upon initial volume creation.

---

## 3. Environment Configuration

All operational parameters are configurable via environment variables or `.env`. Refer to [`.env.example`](../.env.example) for reference templates.

### Key Environment Variables

| Variable | Description | Default / Example |
|---|---|---|
| `SERVER_PORT` | HTTP port for LedgerLine web server | `8080` |
| `DB_URL` | JDBC connection URL | `jdbc:postgresql://postgres:5432/ledgerline` |
| `DB_APP_USER` | Runtime application database role | `ledgerline_app` |
| `DB_APP_PASSWORD` | Password for runtime application role | `app_secure_password` |
| `FLYWAY_USER` | Migration database role for Flyway | `ledgerline_migration` |
| `FLYWAY_PASSWORD` | Password for migration database role | `migration_secure_password` |
| `POSTGRES_USER` | PostgreSQL superuser for initialization | `postgres` |
| `POSTGRES_PASSWORD` | PostgreSQL superuser password | `postgres_superuser_password` |
| `REDIS_HOST` | Redis host | `redis` |
| `REDIS_PORT` | Redis port | `6379` |
| `REDIS_PASSWORD` | Redis password (optional) | *empty* |
| `RATE_LIMIT_ENABLED` | Enable/disable Redis rate limiting | `true` |
| `RATE_LIMIT_FAILURE_POLICY` | Fallback policy on Redis outage (`FAIL_OPEN` or `FAIL_CLOSED`) | `FAIL_OPEN` |
| `INITIAL_ADMIN_EMAIL` | Bootstrap admin email if no admin exists | `admin@ledgerline.com` |
| `INITIAL_ADMIN_PASSWORD` | Bootstrap admin initial password | `change_this_secure_admin_password` |
| `JWT_SECRET` | 256-bit hexadecimal or Base64 secret key | *Secure random string* |

---

## 4. Startup Procedures

### 4.1 Production Deployment via Docker Compose

Docker Compose coordinates service startup, health dependencies, and internal network isolation:

```bash
# 1. Clone the repository and configure environment
cp .env.example .env
# Edit .env with production passwords and secrets

# 2. Start services in detached mode
docker compose up -d --build

# 3. Verify container statuses
docker compose ps
```

**Service Startup Sequence**:
1. `ledgerline-postgres` and `ledgerline-redis` launch.
2. PostgreSQL initializes database roles via `scripts/db-init-roles.sql`.
3. Docker Compose waits until both `postgres` and `redis` pass their native health checks (`service_healthy`).
4. `ledgerline-app` starts, executes Flyway migrations as `ledgerline_migration`, establishes connection pool as `ledgerline_app`, bootstraps first administrator if required, and begins accepting HTTP requests on port 8080.

### 4.2 Local Development Startup (Without Full Docker)

If running PostgreSQL and Redis locally:

```bash
# 1. Initialize PostgreSQL roles
psql -U postgres -d ledgerline -f scripts/db-init-roles.sql

# 2. Build and run application via Maven
export JAVA_HOME="/path/to/jdk-21"
./mvnw clean spring-boot:run
```

---

## 5. Migration Procedures

1. **Automatic Migration (Default)**:
   - On application startup, Spring Boot invokes Flyway automatically using `FLYWAY_USER` (`ledgerline_migration`) and `FLYWAY_PASSWORD`.
   - Migration scripts are located in `src/main/resources/db/migration/`.
   - Applied migrations are recorded in the `flyway_schema_history` table.

2. **Manual Migration**:
   If policy prohibits application-triggered migrations at startup:
   - Set `spring.flyway.enabled=false` in `application.yml` or `FLYWAY_ENABLED=false`.
   - Run Flyway migrations manually via Maven or Flyway CLI before starting the application:
     ```bash
     ./mvnw flyway:migrate -Dflyway.user=ledgerline_migration -Dflyway.password=migration_secure_password
     ```

---

## 6. Health Verification Procedures

LedgerLine exposes Spring Boot Actuator health endpoints configured for Kubernetes, Docker, and infrastructure load balancers.

### 6.1 Liveness Probe (`/actuator/health/liveness`)

- **Purpose**: Verifies the application process is running and not in an unrecoverable deadlock or broken internal state.
- **Behavior**: Checks `livenessState` (`CORRECT`).
- **Resilience**: **Does NOT fail** if PostgreSQL or Redis is temporarily down or unreachable. This prevents orchestrators (Docker, Kubernetes) from entering restart loops during temporary downstream outages.
- **Verification**:
  ```bash
  curl -i http://localhost:8080/actuator/health/liveness
  # HTTP/1.1 200 OK
  # {"status":"UP"}
  ```

### 6.2 Readiness Probe (`/actuator/health/readiness`)

- **Purpose**: Verifies the application is healthy and capable of accepting and processing client traffic.
- **Behavior**: Evaluates `readinessState`, PostgreSQL database connection (`db`), and Redis cache connectivity (`redis`).
- **Response**:
  - **All components healthy**:
    ```json
    {
      "status": "UP",
      "components": {
        "db": { "status": "UP", "details": { "database": "PostgreSQL", "validationQuery": "isValid()" } },
        "readinessState": { "status": "UP" },
        "redis": { "status": "UP", "details": { "version": "7.2.4" } }
      }
    }
    ```
    Returns `HTTP 200 OK`.
  - **Dependency degraded/down**: Returns `HTTP 503 Service Unavailable` with degraded component status, signaling routers/load balancers to stop routing traffic to this instance.

### 6.3 Legacy Health Endpoint (`/api/health`)

- **Purpose**: Lightweight service heartbeat check.
- **Verification**:
  ```bash
  curl -i http://localhost:8080/api/health
  # HTTP/1.1 200 OK
  # {"service":"ledgerline","status":"UP","timestamp":"..."}
  ```

### 6.4 Docker Compose Health Status

Inspect the health status of all running containers:
```bash
docker compose ps
# Expected State:
# ledgerline-postgres   healthy
# ledgerline-redis      healthy
# ledgerline-app        healthy
```

---

## 7. Shutdown Procedures

### 7.1 Graceful Application Shutdown

When the application receives a termination signal (`SIGTERM` or `SIGINT`):
1. Spring Boot initiates a graceful shutdown sequence.
2. In-flight HTTP requests and active `@Transactional` database transactions are allowed to finish within the configured timeout.
3. HikariCP connection pool drains and closes connections cleanly to PostgreSQL.
4. Lettuce Redis connections are closed.

### 7.2 Docker Compose Teardown

```bash
# Gracefully stop containers (preserves database volumes)
docker compose stop

# Stop and remove containers and network (preserves database volumes)
docker compose down

# To completely purge all volumes (CAUTION: destroys all database records):
docker compose down -v
```


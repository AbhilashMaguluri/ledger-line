# LedgerLine — Deployment & Cloud Operations Guide

## 1. Overview & Cloud Architecture

LedgerLine is engineered for production deployment as a secure, distributed cloud application:
- **Backend Service**: Render (Docker-based Java 21 / Spring Boot 3.3.5 runtime, auto-scaling, automatic TLS).
- **Relational Database**: Neon Serverless PostgreSQL 16+ (dual connection architecture: direct compute for Flyway DDL migrations, connection-pooled for runtime DML application traffic).
- **Distributed Cache & Rate Limiter**: Upstash Serverless Redis (authenticated TLS via `rediss://` URI scheme).
- **Frontend Single Page Application**: Vercel (React 19, TypeScript, Tailwind CSS, global edge CDN).

---

## 2. PostgreSQL / Neon Database Setup & Roles

Neon provides hosted, serverless PostgreSQL with SSL enforcement. Neon does not automatically execute `/docker-entrypoint-initdb.d` scripts, so database roles must be provisioned before deploying the backend.

### 2.1 Least-Privilege Role Model

| Role Name | Scope | Permitted Privileges | Prohibited Privileges |
|---|---|---|---|
| `ledgerline_migration` | Schema Migrations (Flyway) | `CREATE`, `USAGE` on schema `public`; `ALL` on tables and sequences; full DDL (`CREATE TABLE`, `ALTER TABLE`, `DROP TABLE`). | Superuser privileges. |
| `ledgerline_app` | Application Runtime | `USAGE` on schema `public`; `SELECT`, `INSERT`, `UPDATE`, `DELETE` on all application tables; `USAGE`, `SELECT` on sequences. | `CREATE`, `DROP`, `ALTER`, `TRUNCATE`, superuser. Cannot modify schema. |
| `neondb_owner` / Admin | Project Owner | Superuser provisioning; used only once in Neon SQL Editor to execute role setup. | Not used by runtime application or Flyway. |

### 2.2 Provisioning Roles in Neon

1. Open your Neon Console -> Project -> **SQL Editor**.
2. Run the idempotent provisioning script [`scripts/db-init-roles.sql`](../scripts/db-init-roles.sql):
   ```sql
   -- Create migration role
   DO $$
   BEGIN
       IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'ledgerline_migration') THEN
           CREATE ROLE ledgerline_migration WITH LOGIN PASSWORD 'your_strong_neon_migration_password';
       ELSE
           ALTER ROLE ledgerline_migration WITH PASSWORD 'your_strong_neon_migration_password';
       END IF;
   END
   $$;

   -- Create application runtime role
   DO $$
   BEGIN
       IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'ledgerline_app') THEN
           CREATE ROLE ledgerline_app WITH LOGIN PASSWORD 'your_strong_neon_app_password';
       ELSE
           ALTER ROLE ledgerline_app WITH PASSWORD 'your_strong_neon_app_password';
       END IF;
   END
   $$;

   -- Grant connection dynamically on current database (e.g. neondb)
   DO $$
   BEGIN
       EXECUTE format('GRANT CONNECT ON DATABASE %I TO ledgerline_migration', current_database());
       EXECUTE format('GRANT CONNECT ON DATABASE %I TO ledgerline_app', current_database());
   END
   $$;

   -- Grant schema permissions
   GRANT USAGE, CREATE ON SCHEMA public TO ledgerline_migration;
   GRANT USAGE ON SCHEMA public TO ledgerline_app;
   REVOKE CREATE ON SCHEMA public FROM ledgerline_app;

   -- Grant table privileges
   GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO ledgerline_migration;
   ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO ledgerline_migration;

   GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ledgerline_app;
   ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ledgerline_app;
   ALTER DEFAULT PRIVILEGES FOR ROLE ledgerline_migration IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ledgerline_app;

   REVOKE TRUNCATE ON ALL TABLES IN SCHEMA public FROM ledgerline_app;

   -- Grant sequence privileges
   GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO ledgerline_migration;
   ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO ledgerline_migration;

   GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO ledgerline_app;
   ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO ledgerline_app;
   ALTER DEFAULT PRIVILEGES FOR ROLE ledgerline_migration IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO ledgerline_app;
   ```

### 2.3 Direct vs. Pooled Connection Strings in Neon

Neon generates two connection URLs in the Dashboard:
- **Direct Connection (Compute Endpoint)**:
  - Format: `jdbc:postgresql://ep-example.us-east-2.aws.neon.tech:5432/neondb?sslmode=require`
  - **Required for `FLYWAY_URL`**: Flyway requires session-level advisory locks (`pg_advisory_lock`) and DDL execution which are incompatible with transaction-level connection poolers.
- **Pooled Connection (PgBouncer Endpoint)**:
  - Format: `jdbc:postgresql://ep-example-pooler.us-east-2.aws.neon.tech:5432/neondb?sslmode=require`
  - **Used for `DB_URL`**: High-performance connection pooling for runtime HTTP queries.

---

## 3. Upstash Redis Setup

1. Log into the Upstash Console -> Create a **Redis Database**.
2. Select **Standard** or **Serverless** in the same cloud region as your Neon database (e.g., AWS `us-east-2`).
3. In the Database Details tab, locate the **Node / Java (rediss://)** connection string.
4. Format:
   ```
   rediss://default:your_upstash_secret_password@us1-example-12345.upstash.io:6379
   ```
5. Supply this exact string to Render as the `REDIS_URL` environment variable. The backend's `DotenvEnvironmentPostProcessor` automatically parses the URI and enables TLS/SSL.

---

## 4. Render Backend Deployment

1. Log into [Render](https://render.com) -> **New Web Service**.
2. Connect your Git repository (`LedgerLine`).
3. Configure the service:
   - **Environment**: `Docker`
   - **Dockerfile Path**: `./Dockerfile`
   - **Docker Context**: `.`
   - **Region**: Same region as Neon / Upstash (e.g., Ohio / `us-east`).
   - **Health Check Path**: `/actuator/health/liveness`
4. Add Environment Variables in Render Dashboard:

| Variable Name | Value | Description |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://ep-xyz-pooler.region.aws.neon.tech:5432/neondb?sslmode=require` | Neon pooled JDBC URL |
| `DB_APP_USER` | `ledgerline_app` | Runtime role |
| `DB_APP_PASSWORD` | `your_strong_neon_app_password` | Runtime role password |
| `FLYWAY_URL` | `jdbc:postgresql://ep-xyz.region.aws.neon.tech:5432/neondb?sslmode=require` | Neon direct compute JDBC URL |
| `FLYWAY_USER` | `ledgerline_migration` | Migration role |
| `FLYWAY_PASSWORD` | `your_strong_neon_migration_password` | Migration role password |
| `REDIS_URL` | `rediss://default:password@xyz.upstash.io:6379` | Upstash TLS Redis connection string |
| `CORS_ALLOWED_ORIGINS` | `https://your-app.vercel.app,http://localhost:5173` | Deployed frontend origin |
| `JWT_SECRET` | 256-bit secure hex string (e.g. `openssl rand -hex 32`) | Signing secret |
| `JWT_EXPIRATION_MS` | `86400000` | 24 hours |
| `INITIAL_ADMIN_EMAIL` | `admin@ledgerline.com` | First admin email |
| `INITIAL_ADMIN_PASSWORD` | Strong password | First admin password |
| `RATE_LIMIT_ENABLED` | `true` | Enable rate limiting |
| `RATE_LIMIT_FAILURE_POLICY` | `FAIL_OPEN` | Graceful degradation on Redis outage |

Render automatically sets the `PORT` variable. The application binds to `${PORT:8080}` automatically.

---

## 5. Vercel Frontend Deployment

1. Log into [Vercel](https://vercel.com) -> **Add New...** -> **Project**.
2. Import the Git repository (`LedgerLine`).
3. Configure the project:
   - **Framework Preset**: `Vite`
   - **Root Directory**: `frontend`
   - **Build Command**: `npm run build`
   - **Output Directory**: `dist`
4. In **Environment Variables**, add:
   - `VITE_API_BASE_URL`: Full URL of your deployed Render backend, e.g. `https://ledgerline.onrender.com` (no trailing slash).
5. Click **Deploy**.
6. Note your Vercel deployment URL (e.g., `https://ledgerline.vercel.app`) and update `CORS_ALLOWED_ORIGINS` in your Render backend settings.

---

## 6. Local Development Startup

If running locally with PostgreSQL and Redis:

```bash
# 1. Initialize PostgreSQL roles
psql -U postgres -d ledgerline -f scripts/db-init-roles.sql

# 2. Build and run backend
export JAVA_HOME="/path/to/jdk-21"
./mvnw clean spring-boot:run

# 3. In another terminal, run frontend
cd frontend
npm install
npm run dev
```

---

## 7. Health Verification & Probes

| Endpoint | Probe Type | Purpose | Resilient Failure Behavior |
|---|---|---|---|
| `GET /actuator/health/liveness` | Liveness | Checks JVM process health | **Never fails** if PostgreSQL or Redis is down, preventing restart loops. |
| `GET /actuator/health/readiness` | Readiness | Checks traffic readiness | Evaluates `db` and `redis`. Returns HTTP 503 if dependencies are offline. |
| `GET /api/health` | Service Heartbeat | Frontend heartbeat | Checks if core API is responding (`{"status":"UP"}`). |

---

## 8. Graceful Teardown

- **Graceful Shutdown**: When Render sends `SIGTERM`, Spring Boot allows active `@Transactional` operations to commit cleanly within configured timeouts before closing the HikariCP connection pool and Lettuce Redis connection.

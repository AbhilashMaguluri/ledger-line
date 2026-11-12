-- ==============================================================================
-- LedgerLine Database Roles Initialization Script
-- Creates separate roles for Schema Migrations and Application Runtime
-- Safe, repeatable, and idempotent.
-- ==============================================================================

-- 1. Create Migration Role (DDL + DML for Flyway schema management)
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'ledgerline_migration') THEN
        CREATE ROLE ledgerline_migration WITH LOGIN PASSWORD 'migration_secure_password';
    ELSE
        ALTER ROLE ledgerline_migration WITH PASSWORD 'migration_secure_password';
    END IF;
END
$$;

-- 2. Create Runtime Application Role (Strict DML only: SELECT, INSERT, UPDATE, DELETE)
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'ledgerline_app') THEN
        CREATE ROLE ledgerline_app WITH LOGIN PASSWORD 'app_secure_password';
    ELSE
        ALTER ROLE ledgerline_app WITH PASSWORD 'app_secure_password';
    END IF;
END
$$;

-- 3. Grant Database Connection
GRANT CONNECT ON DATABASE ledgerline TO ledgerline_migration;
GRANT CONNECT ON DATABASE ledgerline TO ledgerline_app;

-- 4. Schema Permissions
-- Migration role requires CREATE and USAGE to alter and create tables/indexes
GRANT USAGE, CREATE ON SCHEMA public TO ledgerline_migration;

-- Runtime application role gets ONLY USAGE (cannot create or drop schema objects)
GRANT USAGE ON SCHEMA public TO ledgerline_app;
REVOKE CREATE ON SCHEMA public FROM ledgerline_app;

-- 5. Table Permissions
-- Migration role has full privileges on all tables (including flyway_schema_history)
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO ledgerline_migration;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO ledgerline_migration;

-- Runtime application role has strictly DML (SELECT, INSERT, UPDATE, DELETE)
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ledgerline_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ledgerline_app;
ALTER DEFAULT PRIVILEGES FOR ROLE ledgerline_migration IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ledgerline_app;

-- Explicitly ensure runtime role CANNOT DROP or TRUNCATE
REVOKE TRUNCATE ON ALL TABLES IN SCHEMA public FROM ledgerline_app;

-- 6. Sequence Permissions
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO ledgerline_migration;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO ledgerline_migration;

GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO ledgerline_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO ledgerline_app;
ALTER DEFAULT PRIVILEGES FOR ROLE ledgerline_migration IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO ledgerline_app;

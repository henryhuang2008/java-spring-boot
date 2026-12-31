#!/bin/sh
set -eu
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" -v tenant_b="$TENANT_B_DB_NAME" <<'SQL'
SELECT format('CREATE DATABASE %I', :'tenant_b')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = :'tenant_b')
\gexec
SQL

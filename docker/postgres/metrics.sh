#!/bin/sh
# Lets the exporter of the profile "monitoring" read statistics, and nothing else. Changes nothing the second time.
set -eu

psql -v ON_ERROR_STOP=1 -v password="$METRICS_DB_PASSWORD" <<-'EOSQL'
	CREATE EXTENSION IF NOT EXISTS pg_stat_statements;
	SELECT 'CREATE ROLE metrics LOGIN' WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'metrics') \gexec
	ALTER ROLE metrics PASSWORD :'password';
	GRANT pg_monitor TO metrics;
EOSQL

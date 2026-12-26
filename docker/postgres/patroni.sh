#!/bin/sh
# Starts Patroni, also with the data of the setup with one PostgreSQL: the databases stay as they are.
set -eu

DATA=/var/lib/postgresql/18/docker

if [ -s "$DATA/PG_VERSION" ] && [ ! -e "$DATA/patroni.dynamic.json" ]; then
  echo "Taking over the data of the setup with one PostgreSQL"
  pg_ctl -D "$DATA" -w -o "-c listen_addresses='' -c synchronous_standby_names=''" start
  psql -v ON_ERROR_STOP=1 -v password="$PATRONI_REPLICATION_PASSWORD" <<-'EOSQL'
	SELECT 'CREATE ROLE replicator REPLICATION LOGIN' WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'replicator') \gexec
	ALTER ROLE replicator PASSWORD :'password';
EOSQL
  pg_ctl -D "$DATA" -w -m fast stop
fi

exec /opt/patroni/bin/patroni /etc/patroni.yml

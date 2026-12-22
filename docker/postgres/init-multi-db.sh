#!/bin/sh
set -eu

create_isolated_db() {
  db_name="$1"
  db_user="$2"
  db_pass="$3"

  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<-EOSQL
    CREATE ROLE ${db_user} WITH LOGIN PASSWORD '${db_pass}';
    CREATE DATABASE ${db_name} OWNER ${db_user};
    REVOKE CONNECT ON DATABASE ${db_name} FROM PUBLIC;
    GRANT CONNECT, TEMP ON DATABASE ${db_name} TO ${db_user};
EOSQL

  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$db_name" <<-EOSQL
    REVOKE ALL ON SCHEMA public FROM PUBLIC;
    GRANT ALL ON SCHEMA public TO ${db_user};
EOSQL
}

# One isolated database + role per service (no cross-service JOIN or shared tables)
create_isolated_db "keycloak_db"  "keycloak_svc"  "keycloak_svc_dev"
create_isolated_db "user_db"      "user_svc"      "user_svc_dev"
create_isolated_db "catalog_db"   "catalog_svc"   "catalog_svc_dev"
create_isolated_db "inventory_db" "inventory_svc" "inventory_svc_dev"
create_isolated_db "order_db"     "order_svc"     "order_svc_dev"
create_isolated_db "payment_db"   "payment_svc"   "payment_svc_dev"

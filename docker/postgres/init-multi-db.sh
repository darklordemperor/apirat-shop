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

# One isolated database + role per service (no cross-service JOIN or shared tables). compose.yaml has the passwords
create_isolated_db "keycloak_db"  "keycloak_svc"  "$KEYCLOAK_DB_PASSWORD"
create_isolated_db "user_db"      "user_svc"      "$USER_DB_PASSWORD"
create_isolated_db "catalog_db"   "catalog_svc"   "$CATALOG_DB_PASSWORD"
create_isolated_db "inventory_db" "inventory_svc" "$INVENTORY_DB_PASSWORD"
create_isolated_db "order_db"     "order_svc"     "$ORDER_DB_PASSWORD"
create_isolated_db "payment_db"   "payment_svc"   "$PAYMENT_DB_PASSWORD"

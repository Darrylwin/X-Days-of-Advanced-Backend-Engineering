#!/usr/bin/env bash
# Database helpers: psql runs inside the compose container, so nothing is installed locally.
# Expects SCRIPT_DIR to be defined by the caller.

COMPOSE_FILE="${COMPOSE_FILE:-$SCRIPT_DIR/../../docker-compose.yml}"
DB_NAME="${DB_NAME:-day03}"

# psql_query <sql> [database]: unaligned, tuples-only output, easy to parse.
psql_query() {
  docker compose -f "$COMPOSE_FILE" exec -T postgres \
    psql -U backend-engineer -d "${2:-$DB_NAME}" -X -q -A -t -F '|' -v ON_ERROR_STOP=1 -c "$1"
}

# One database per day keeps the Flyway histories of the different days apart.
ensure_database() {
  local exists
  exists="$(psql_query "SELECT 1 FROM pg_database WHERE datname = '${DB_NAME}'" postgres)"
  if [[ "$exists" != "1" ]]; then
    psql_query "CREATE DATABASE ${DB_NAME}" postgres > /dev/null
  fi
}

# Called once the application is up: Flyway has created the tables by then.
reset_database() { psql_query "TRUNCATE outbox_events, orders RESTART IDENTITY;" > /dev/null; }

query_orders()  { psql_query "SELECT count(*) FROM orders"; }
query_pending() { psql_query "SELECT count(*) FROM outbox_events WHERE published_at IS NULL"; }
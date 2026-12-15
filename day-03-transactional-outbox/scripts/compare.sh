#!/usr/bin/env bash
# Day 3 demo: the dual-write problem, and the transactional outbox.
#
# For each strategy (Spring profile): start the application, create orders while RabbitMQ is up,
# stop RabbitMQ, create more orders, restart RabbitMQ, then compare what the database holds
# with what the broker received.
#
# Usage: ./scripts/compare.sh [strategy ...]
#        strategies: naive outbox (default: both)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

readonly PORT="${PORT:-8083}"
readonly BASE_URL="http://localhost:${PORT}"
readonly ORDERS_PER_PHASE=5
# shellcheck disable=SC2034
readonly QUEUE="order-events"
readonly STARTUP_TIMEOUT_SECONDS=90
readonly RELAY_TIMEOUT_SECONDS=30
readonly PAYLOAD='{"customerId":42,"amountCents":2500}'

# shellcheck source=lib/ui.sh
source "$SCRIPT_DIR/lib/ui.sh"
# shellcheck source=lib/db.sh
source "$SCRIPT_DIR/lib/db.sh"
# shellcheck source=lib/broker.sh
source "$SCRIPT_DIR/lib/broker.sh"

TMP_DIR="$(mktemp -d)"
APP_PID=""
ROW_STRATEGY=()
ROW_ORDERS=()
ROW_EVENTS=()
ROW_PENDING=()

stop_app() {
  if [[ -n "$APP_PID" ]] && kill -0 "$APP_PID" 2> /dev/null; then
    kill "$APP_PID" 2> /dev/null || true
    wait "$APP_PID" 2> /dev/null || true
  fi
  APP_PID=""
}

# Whatever happens, leave RabbitMQ running: the script stops it on purpose in the middle of a run.
cleanup() {
  stop_app
  docker compose -f "$COMPOSE_FILE" start rabbitmq > /dev/null 2>&1 || true
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

build_application() {
  local mvn_cmd="mvn"
  if [[ -x "$PROJECT_DIR/mvnw" ]]; then
    mvn_cmd="$PROJECT_DIR/mvnw"
  fi

  progress "  building the application..."
  if ! (cd "$PROJECT_DIR" && "$mvn_cmd" -q -DskipTests package > "$TMP_DIR/build.log" 2>&1); then
    clear_progress
    cat "$TMP_DIR/build.log" >&2
    die "Build failed."
  fi
  clear_progress
}

locate_jar() {
  local jars=("$PROJECT_DIR"/target/*.jar)
  [[ -f "${jars[0]}" ]] || die "No jar found in target/."
  printf '%s' "${jars[0]}"
}

start_app() {
  local strategy="$1" jar="$2"
  java -jar "$jar" --spring.profiles.active="$strategy" --server.port="$PORT" \
    > "$TMP_DIR/$strategy.log" 2>&1 &
  APP_PID=$!
}

wait_until_up() {
  local strategy="$1" waited=0 mode
  until curl -fs "$BASE_URL/actuator/health" > /dev/null 2>&1; do
    if ! kill -0 "$APP_PID" 2> /dev/null; then
      tail -n 30 "$TMP_DIR/$strategy.log" >&2
      die "The application stopped while starting ($strategy)."
    fi
    if (( waited >= STARTUP_TIMEOUT_SECONDS )); then
      die "Startup timeout ($strategy)."
    fi
    sleep 1
    waited=$(( waited + 1 ))
  done

  mode="$(curl -fs "$BASE_URL/actuator/info" | jq -r '.mode // "unknown"')"
  [[ "$mode" == "$strategy" ]] || die "Profile mismatch: expected '$strategy', the server reports '$mode'."
}

create_orders() {
  local count="$1" i status
  for i in $(seq 1 "$count"); do
    status="$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE_URL/api/v1/orders" \
      -H 'Content-Type: application/json' -d "$PAYLOAD" || true)"
    [[ "$status" == "201" ]] || die "Order creation failed (HTTP ${status:-none})."
  done
}

# Returns 1 if the outbox is not empty after RELAY_TIMEOUT_SECONDS.
wait_for_relay() {
  local waited=0
  until [[ "$(query_pending)" -eq 0 ]]; do
    if (( waited >= RELAY_TIMEOUT_SECONDS )); then
      return 1
    fi
    sleep 1
    waited=$(( waited + 1 ))
  done
}

# phase_line <number> <label color> <label> <action> <detail>
phase_line() {
  printf '    %s%s%s  ' "$DIM" "$1" "$RESET"
  cell "$2" 12 "$3"
  cell "$RESET" 20 "$4"
  printf '%s\n' "$5"
}

run_strategy() {
  local strategy="$1" jar="$2"
  local depth_up depth_final pending_down orders_total detail verdict

  printf '\n  %s%s%s\n' "$BOLD" "$strategy" "$RESET"

  progress "    starting the application..."
  start_app "$strategy" "$jar"
  wait_until_up "$strategy"
  reset_database
  purge_queue

  # Phase 1: everything works.
  progress "    1  broker up..."
  create_orders "$ORDERS_PER_PHASE"
  if [[ "$strategy" == "outbox" ]]; then
    wait_for_relay || true
  else
    sleep 2
  fi
  depth_up="$(queue_depth)"
  clear_progress
  phase_line 1 "$GREEN" "broker up" "${ORDERS_PER_PHASE} orders created" "${depth_up} events in the queue"

  # Phase 2: the broker goes down while orders keep coming.
  progress "    2  stopping the broker..."
  broker_stop
  create_orders "$ORDERS_PER_PHASE"
  pending_down="$(query_pending)"
  clear_progress
  if [[ "$strategy" == "outbox" ]]; then
    detail="${pending_down} events waiting in the outbox"
  else
    detail="publication fails, nothing remembers it"
  fi
  phase_line 2 "$BOLD$RED" "broker DOWN" "${ORDERS_PER_PHASE} orders created" "$detail"

  # Phase 3: the broker is back. Does everything arrive?
  progress "    3  restarting the broker..."
  broker_start
  if [[ "$strategy" == "outbox" ]]; then
    progress "    3  the relay catches up..."
    wait_for_relay || true
  else
    sleep 3
  fi
  depth_final="$(queue_depth)"
  orders_total="$(query_orders)"
  clear_progress

  if [[ "$depth_final" -ge "$orders_total" ]]; then
    verdict="${GREEN}✔${RESET}"
  else
    verdict="${BOLD}${RED}✘ $(( orders_total - depth_final )) events never sent${RESET}"
  fi
  if [[ "$strategy" == "outbox" ]]; then
    phase_line 3 "$GREEN" "broker back" "relay catches up" "${depth_final} events in the queue  ${verdict}"
  else
    phase_line 3 "$GREEN" "broker back" "restarted" "${depth_final} events in the queue  ${verdict}"
  fi

  ROW_STRATEGY+=("$strategy")
  ROW_ORDERS+=("$orders_total")
  ROW_EVENTS+=("$depth_final")
  if [[ "$strategy" == "outbox" ]]; then
    ROW_PENDING+=("$(query_pending)")
  else
    ROW_PENDING+=("-")
  fi

  stop_app
}

print_summary() {
  local i lost lost_label lost_color

  printf '\n  '
  cell "$DIM" 10 "Strategy"
  cell "$DIM" 8 "Orders"
  cell "$DIM" 8 "Events"
  cell "$DIM" 8 "Lost"
  printf '%sPending%s\n' "$DIM" "$RESET"

  for i in "${!ROW_STRATEGY[@]}"; do
    lost=$(( ROW_ORDERS[i] - ROW_EVENTS[i] ))
    if (( lost > 0 )); then
      lost_label="$lost"; lost_color="$BOLD$RED"
    elif (( lost < 0 )); then
      lost_label="+$(( -lost )) dup"; lost_color="$YELLOW"
    else
      lost_label="0"; lost_color="$GREEN"
    fi

    printf '  '
    cell "$BOLD" 10 "${ROW_STRATEGY[i]}"
    cell "$RESET" 8 "${ROW_ORDERS[i]}"
    cell "$RESET" 8 "${ROW_EVENTS[i]}"
    cell "$lost_color" 8 "$lost_label"
    printf '%s\n' "${ROW_PENDING[i]}"
  done

  printf '\n'
  note "  Orders   rows in the orders table."
  note "  Events   messages found in the RabbitMQ queue."
  note "  Lost     orders whose event never reached the queue."
  note "  Pending  events still waiting in the outbox table."
  printf '\n'
}

main() {
  require_tools curl jq docker java

  local strategies=("$@")
  if [[ ${#strategies[@]} -eq 0 ]]; then
    strategies=(naive outbox)
  fi

  if ! ensure_database; then
    die "PostgreSQL is not reachable. Run 'docker compose up -d' from the repository root."
  fi
  if ! (docker compose -f "$COMPOSE_FILE" start rabbitmq > /dev/null 2>&1 && wait_for_broker); then
    die "RabbitMQ is not available. Run 'docker compose up -d' from the repository root."
  fi

  banner "DAY 3 · TRANSACTIONAL OUTBOX" \
    "Orders are saved in the database, then announced on RabbitMQ. What if the broker goes down?"

  build_application
  local jar strategy
  jar="$(locate_jar)"

  for strategy in "${strategies[@]}"; do
    run_strategy "$strategy" "$jar"
  done

  print_summary
}

main "$@"
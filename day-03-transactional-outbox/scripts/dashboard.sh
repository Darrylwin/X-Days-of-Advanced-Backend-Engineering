#!/usr/bin/env bash
# Live view for the manual demo: refreshes every second until Ctrl+C.
# Works with both profiles, whichever application is running against the demo database.
set -uo pipefail   # no -e on purpose: a failing probe (broker down) must not stop the loop

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC2034
readonly QUEUE="order-events"

# shellcheck source=lib/ui.sh
source "$SCRIPT_DIR/lib/ui.sh"
# shellcheck source=lib/db.sh
source "$SCRIPT_DIR/lib/db.sh"
# shellcheck source=lib/broker.sh
source "$SCRIPT_DIR/lib/broker.sh"

broker_running() {
  [[ -n "$(docker compose -f "$COMPOSE_FILE" ps -q --status running rabbitmq 2> /dev/null)" ]]
}

require_tools docker

while true; do
  orders="$(query_orders 2> /dev/null)" || orders="?"
  pending="$(query_pending 2> /dev/null)" || pending="?"

  queue_color="$BOLD"
  if broker_running; then
    queue="$(queue_depth 2> /dev/null)"
  else
    queue="broker down"
    queue_color="$BOLD$RED"
  fi

  pending_color="$BOLD"
  if [[ "$pending" != "0" && "$pending" != "?" ]]; then
    pending_color="$BOLD$YELLOW"
  fi

  printf '\033[H\033[J'
  banner "DAY 3 · LIVE VIEW" "refreshes every second, Ctrl+C to stop"
  printf '\n'
  printf '  %-30s %s%s%s\n' "orders in the database" "$BOLD" "$orders" "$RESET"
  printf '  %-30s %s%s%s\n' "events waiting in the outbox" "$pending_color" "$pending" "$RESET"
  printf '  %-30s %s%s%s\n' "messages in the queue" "$queue_color" "$queue" "$RESET"
  sleep 1
done
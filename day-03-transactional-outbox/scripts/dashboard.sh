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

# Builds one full frame. It is printed in a single write, which avoids flicker.
render_frame() {
  local orders pending queue
  local orders_dot="$GREEN" pending_dot="$GREEN" queue_dot="$GREEN"
  local pending_color="$BOLD" queue_color="$BOLD"

  orders="$(query_orders 2> /dev/null)" || orders="?"
  pending="$(query_pending 2> /dev/null)" || pending="?"

  if broker_running; then
    queue="$(queue_depth 2> /dev/null)" || queue="?"
  else
    queue="broker down"
    queue_color="$BOLD$RED"
    queue_dot="$RED"
  fi

  if [[ "$pending" == "?" ]]; then
    pending_dot="$DIM"
  elif [[ "$pending" != "0" ]]; then
    pending_color="$BOLD$YELLOW"
    pending_dot="$YELLOW"
  fi
  [[ "$orders" == "?" ]] && orders_dot="$DIM"
  [[ "$queue" == "?" ]] && queue_dot="$DIM"

  banner "DAY 3 · LIVE VIEW" "refreshes every second, Ctrl+C to stop"
  printf '\n'
  metric "$orders_dot"  "orders in the database"       "$BOLD"          "$orders"
  metric "$pending_dot" "events waiting in the outbox" "$pending_color" "$pending"
  metric "$queue_dot"   "messages in the queue"        "$queue_color"   "$queue"
  printf '\n  %supdated at %s%s\n' "$DIM" "$(date +%T)" "$RESET"
}

require_tools docker

# Hide the cursor while the view is live, and always give it back.
printf '\033[?25l'
trap 'printf "\033[?25h"' EXIT

while true; do
  frame="$(render_frame)"
  # \033[K on each line wipes leftovers when a value gets shorter ("broker down" -> "12").
  frame="${frame//$'\n'/$'\033[K\n'}"
  printf '\033[H%s\033[K\033[J' "$frame"
  sleep 1
done
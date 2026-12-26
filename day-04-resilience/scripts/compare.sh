#!/usr/bin/env bash
# Day 4 demo: one slow dependency, and how far the damage spreads.
#
# A fake carrier API (src/test/java/.../FakeCarrier.java) runs as a separate process. For each
# strategy (Spring profile), the script starts the application, then:
#   1. checks that everything works while the carrier is healthy,
#   2. makes the carrier very slow and sends a burst of requests, while measuring an endpoint
#      (/ping) that does not depend on the carrier at all,
#   3. sends a few late requests while the carrier is still slow,
#   4. heals the carrier and checks that the application recovers.
#
# Usage: ./scripts/compare.sh [strategy ...]
#        strategies: naive timeout resilient (default: all three)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

readonly PORT="${PORT:-8084}"
readonly CARRIER_PORT="${CARRIER_PORT:-9090}"
readonly BASE_URL="http://localhost:${PORT}"
readonly CARRIER_URL="http://localhost:${CARRIER_PORT}"
readonly CARRIER_SOURCE="$PROJECT_DIR/src/test/java/com/darcode/day04/support/FakeCarrier.java"
readonly QUOTE_PATH="/api/v1/shipping-quotes/P-1"
readonly PING_PATH="/api/v1/ping"
readonly STORM_REQUESTS=30
readonly LATE_REQUESTS=5
readonly HEALTHY_DELAY_MS=50
readonly SLOW_DELAY_MS=5000
# Longer than resilience.breaker-open-duration (5s), so the circuit is allowed to probe again.
readonly RECOVERY_WAIT_SECONDS=6
readonly STARTUP_TIMEOUT_SECONDS=90

# shellcheck source=lib/ui.sh
source "$SCRIPT_DIR/lib/ui.sh"

TMP_DIR="$(mktemp -d)"
APP_PID=""
CARRIER_PID=""
ROW_STRATEGY=()
ROW_PING=()
ROW_200=()
ROW_504=()
ROW_503=()
ROW_LATE=()
ROW_CALLS=()
ROW_RECOVERY=()

stop_app() {
  if [[ -n "$APP_PID" ]] && kill -0 "$APP_PID" 2> /dev/null; then
    kill "$APP_PID" 2> /dev/null || true
    wait "$APP_PID" 2> /dev/null || true
  fi
  APP_PID=""
}

stop_carrier() {
  if [[ -n "$CARRIER_PID" ]] && kill -0 "$CARRIER_PID" 2> /dev/null; then
    kill "$CARRIER_PID" 2> /dev/null || true
    wait "$CARRIER_PID" 2> /dev/null || true
  fi
  CARRIER_PID=""
}

cleanup() {
  stop_app
  stop_carrier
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

start_carrier() {
  [[ -f "$CARRIER_SOURCE" ]] || die "Missing $CARRIER_SOURCE"
  java "$CARRIER_SOURCE" "$CARRIER_PORT" > "$TMP_DIR/carrier.log" 2>&1 &
  CARRIER_PID=$!

  local waited=0
  until curl -fs "$CARRIER_URL/admin/stats" > /dev/null 2>&1; do
    if ! kill -0 "$CARRIER_PID" 2> /dev/null; then
      cat "$TMP_DIR/carrier.log" >&2
      die "The fake carrier stopped while starting (is port $CARRIER_PORT free?)."
    fi
    if (( waited >= 30 )); then
      die "The fake carrier did not start in time."
    fi
    sleep 1
    waited=$(( waited + 1 ))
  done
}

set_carrier_delay()     { curl -fs -X PUT "$CARRIER_URL/admin/delay?ms=$1" > /dev/null; }
reset_carrier_counter() { curl -fs -X POST "$CARRIER_URL/admin/reset" > /dev/null; }
carrier_calls()         { curl -fs "$CARRIER_URL/admin/stats"; }

start_app() {
  local strategy="$1" jar="$2"
  java -jar "$jar" --spring.profiles.active="$strategy" --server.port="$PORT" \
    --carrier.base-url="$CARRIER_URL" > "$TMP_DIR/$strategy.log" 2>&1 &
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

# probe <path>: one GET request, prints "status milliseconds".
probe() {
  curl -s -o /dev/null -w '%{http_code} %{time_total}\n' "$BASE_URL$1" |
    awk '{ printf "%s %.0f\n", $1, $2 * 1000 }'
}

# fire_sequential <count> <path> <output file>
fire_sequential() {
  local count="$1" path="$2" out="$3" i
  : > "$out"
  for i in $(seq 1 "$count"); do
    probe "$path" >> "$out"
  done
}

# fire_parallel <count> <path> <output file>. Only the request processes are awaited: a bare "wait"
# would also wait for the application and the carrier, which run in the background of this shell.
fire_parallel() {
  local count="$1" path="$2" out="$3" pid i
  local pids=()
  : > "$out"
  for i in $(seq 1 "$count"); do
    probe "$path" >> "$out" &
    pids+=($!)
  done
  for pid in "${pids[@]}"; do
    wait "$pid" || true
  done
}

# The burst of quote requests, plus three pings half a second apart while it is in progress.
run_storm() {
  local quotes="$1" pings="$2" pid i
  local pids=()
  : > "$quotes"
  : > "$pings"

  for i in $(seq 1 "$STORM_REQUESTS"); do
    probe "$QUOTE_PATH" >> "$quotes" &
    pids+=($!)
  done
  for i in 1 2 3; do
    sleep 0.5
    probe "$PING_PATH" >> "$pings" &
    pids+=($!)
  done
  for pid in "${pids[@]}"; do
    wait "$pid" || true
  done
}

count_status() { awk -v s="$2" '$1 == s { n++ } END { print n + 0 }' "$1"; }
max_millis()   { awk '{ if ($2 > m) m = $2 } END { print m + 0 }' "$1"; }

# The circuit breaker logs every state change; the script lists them in order.
circuit_transitions() {
  { grep -o 'state transition: [A-Z_]*' "$TMP_DIR/$1.log" || true; } | awk '{ print $3 }' | tr '\n' ' '
}

ms_color() {
  if (( $1 < 500 )); then
    printf '%s' "$GREEN"
  elif (( $1 < 2000 )); then
    printf '%s' "$YELLOW"
  else
    printf '%s' "$BOLD$RED"
  fi
}

# phase_line <number> <label color> <label> <text> <extra>
phase_line() {
  printf '    %s%s%s  ' "$DIM" "$1" "$RESET"
  cell "$2" 14 "$3"
  cell "$RESET" 44 "$4"
  printf '%s\n' "$5"
}

run_strategy() {
  local strategy="$1" jar="$2"
  local healthy="$TMP_DIR/$strategy.healthy" storm="$TMP_DIR/$strategy.storm" pings="$TMP_DIR/$strategy.ping"
  local late="$TMP_DIR/$strategy.late" recovery="$TMP_DIR/$strategy.recovery"
  local healthy_ok storm_200 storm_504 storm_503 ping_max late_max calls recovery_ok transitions

  printf '\n  %s%s%s\n' "$BOLD" "$strategy" "$RESET"

  set_carrier_delay "$HEALTHY_DELAY_MS"
  progress "    starting the application..."
  start_app "$strategy" "$jar"
  wait_until_up "$strategy"

  # 1. Everything is fine.
  progress "    1  healthy carrier..."
  fire_sequential 5 "$QUOTE_PATH" "$healthy"
  healthy_ok="$(count_status "$healthy" 200)"
  clear_progress
  phase_line 1 "$GREEN" "healthy" "${healthy_ok}/5 quotes served" ""

  # 2. The carrier turns slow and a burst of requests arrives.
  progress "    2  the carrier turns slow, ${STORM_REQUESTS} requests arrive..."
  set_carrier_delay "$SLOW_DELAY_MS"
  reset_carrier_counter
  run_storm "$storm" "$pings"
  storm_200="$(count_status "$storm" 200)"
  storm_504="$(count_status "$storm" 504)"
  storm_503="$(count_status "$storm" 503)"
  ping_max="$(max_millis "$pings")"
  clear_progress
  phase_line 2 "$BOLD$RED" "carrier slow" \
    "${STORM_REQUESTS} quotes: ${storm_200}x200 ${storm_504}x504 ${storm_503}x503" \
    "/ping slowest: $(ms_color "$ping_max")${ping_max} ms${RESET}"

  # 3. The carrier is still slow when late requests arrive.
  progress "    3  late requests..."
  fire_parallel "$LATE_REQUESTS" "$QUOTE_PATH" "$late"
  late_max="$(max_millis "$late")"
  clear_progress
  phase_line 3 "$YELLOW" "late arrivals" "${LATE_REQUESTS} quotes" \
    "slowest: $(ms_color "$late_max")${late_max} ms${RESET}"

  # 4. How many calls did the carrier actually receive?
  calls="$(carrier_calls)"
  phase_line 4 "$DIM" "carrier calls" "${calls} received during phases 2 and 3" ""

  # 5. The carrier heals. Does the application come back?
  progress "    5  the carrier heals, waiting ${RECOVERY_WAIT_SECONDS}s..."
  set_carrier_delay "$HEALTHY_DELAY_MS"
  sleep "$RECOVERY_WAIT_SECONDS"
  fire_sequential 5 "$QUOTE_PATH" "$recovery"
  recovery_ok="$(count_status "$recovery" 200)"
  clear_progress
  phase_line 5 "$GREEN" "recovery" "${recovery_ok}/5 quotes served" ""

  transitions="$(circuit_transitions "$strategy")"
  if [[ -n "$transitions" ]]; then
    printf '       %scircuit: %s%s\n' "$DIM" "$transitions" "$RESET"
  fi

  ROW_STRATEGY+=("$strategy")
  ROW_PING+=("$ping_max")
  ROW_200+=("$storm_200")
  ROW_504+=("$storm_504")
  ROW_503+=("$storm_503")
  ROW_LATE+=("$late_max")
  ROW_CALLS+=("$calls")
  ROW_RECOVERY+=("${recovery_ok}/5")

  stop_app
}

print_summary() {
  local i recovery_color

  printf '\n  '
  cell "$DIM" 11 "Strategy"
  cell "$DIM" 10 "/ping max"
  cell "$DIM" 5 "200"
  cell "$DIM" 5 "504"
  cell "$DIM" 5 "503"
  cell "$DIM" 10 "Late max"
  cell "$DIM" 8 "Carrier"
  printf '%sRecovery%s\n' "$DIM" "$RESET"

  for i in "${!ROW_STRATEGY[@]}"; do
    recovery_color="$GREEN"
    if [[ "${ROW_RECOVERY[i]}" != "5/5" ]]; then
      recovery_color="$BOLD$RED"
    fi

    printf '  '
    cell "$BOLD" 11 "${ROW_STRATEGY[i]}"
    cell "$(ms_color "${ROW_PING[i]}")" 10 "${ROW_PING[i]} ms"
    cell "$RESET" 5 "${ROW_200[i]}"
    cell "$RESET" 5 "${ROW_504[i]}"
    cell "$RESET" 5 "${ROW_503[i]}"
    cell "$(ms_color "${ROW_LATE[i]}")" 10 "${ROW_LATE[i]} ms"
    cell "$RESET" 8 "${ROW_CALLS[i]}"
    printf '%s%s%s\n' "$recovery_color" "${ROW_RECOVERY[i]}" "$RESET"
  done

  printf '\n'
  note "  /ping max   slowest answer of an endpoint that calls nobody, while the carrier was slow."
  note "  200/504/503 quotes of the burst: served / timed out / refused immediately."
  note "  Late max    slowest of ${LATE_REQUESTS} requests sent after the burst, carrier still slow."
  note "  Carrier     calls the carrier really received. A breaker also protects the dependency."
  printf '\n'
}

main() {
  require_tools curl jq java

  local strategies=("$@")
  if [[ ${#strategies[@]} -eq 0 ]]; then
    strategies=(naive timeout resilient)
  fi

  banner "DAY 4 · A SLOW DEPENDENCY" \
    "A carrier API answers in ${SLOW_DELAY_MS} ms instead of ${HEALTHY_DELAY_MS} ms. Who suffers?"

  build_application
  local jar strategy
  jar="$(locate_jar)"
  start_carrier

  for strategy in "${strategies[@]}"; do
    run_strategy "$strategy" "$jar"
  done

  print_summary
}

main "$@"
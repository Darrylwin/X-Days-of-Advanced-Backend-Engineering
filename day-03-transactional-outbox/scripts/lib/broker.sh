#!/usr/bin/env bash
# RabbitMQ helpers. Expects COMPOSE_FILE (see db.sh), QUEUE and die() (see ui.sh).

rabbit() { docker compose -f "$COMPOSE_FILE" exec -T rabbitmq "$@"; }

wait_for_broker() {
  local waited=0
  until rabbit rabbitmq-diagnostics -q check_running > /dev/null 2>&1; do
    if (( waited >= 60 )); then
      return 1
    fi
    sleep 1
    waited=$(( waited + 1 ))
  done
}

broker_stop() { docker compose -f "$COMPOSE_FILE" stop rabbitmq > /dev/null 2>&1; }

broker_start() {
  docker compose -f "$COMPOSE_FILE" start rabbitmq > /dev/null 2>&1
  wait_for_broker || die "RabbitMQ did not come back in time."
}

# Messages waiting in the queue, read from the node itself (0 when the queue does not exist yet).
queue_depth() {
  local depth
  depth="$(rabbit rabbitmqctl -q list_queues name messages | awk -v q="$QUEUE" '$1 == q { print $2 }')"
  printf '%s' "${depth:-0}"
}

purge_queue() { rabbit rabbitmqctl -q purge_queue "$QUEUE" > /dev/null 2>&1 || true; }
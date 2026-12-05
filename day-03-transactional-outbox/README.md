# Day 3: Transactional Outbox

An order is saved in the database, then an `order.created` event is published on RabbitMQ.
Two systems, no shared transaction: if the broker is down at the wrong moment, the order exists
and the event never leaves, with no visible error.

## Two implementations, selected by Spring profile

- `naive`: save, commit, then publish. A failed publication is logged and forgotten.
- `outbox` (default): the order and its event are written in the same database transaction.
  A relay then publishes pending events, waits for the broker's confirmation, and marks them as published.

## Run it

1. `docker compose up -d` (from the repository root)
2. `./scripts/compare.sh` runs both strategies through the same scenario: broker up, broker down, broker back.
   `./scripts/compare.sh naive` runs only the bug.

To run from the IDE, create the database once:
`docker compose exec postgres psql -U backend-engineer -d postgres -c "CREATE DATABASE day03"`
then start the app with a profile (`-Dspring.profiles.active=naive`, for example).
RabbitMQ management UI: http://localhost:15672 (guest / guest).

Requirements: Docker, Java 21, Maven, `curl`, `jq`. Set `NO_COLOR=1` to disable colors, `PORT` to change the port.

## Tests

`mvn test` (Docker is required for Testcontainers).

## Limits

- Delivery is "at least once": if the relay crashes after the broker confirmed an event but before
  the database commit, the event is published again. Consumers must ignore duplicates, using the
  message id (see Day 1).
- Ordering is only guaranteed per relay and per batch, not across several relay instances.
- The relay adds a small latency (the polling interval).
- Published rows are never deleted here. A real system needs a cleanup job.
- The relay publishes while holding row locks, which is fine for small batches.
- The alternative without a polling relay is change data capture (for example Debezium), at the price of more
  infrastructure.
- The event payload is built by hand because every field is a number. Use a JSON mapper as soon as a text field appears.
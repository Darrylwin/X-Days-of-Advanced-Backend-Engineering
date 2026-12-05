CREATE TABLE orders
(
    id           BIGSERIAL PRIMARY KEY,
    customer_id  BIGINT      NOT NULL,
    amount_cents BIGINT      NOT NULL CHECK (amount_cents > 0),
    created_at   TIMESTAMPTZ NOT NULL
);

CREATE TABLE outbox_events
(
    id           BIGSERIAL PRIMARY KEY,
    -- Identifier sent to the broker as messageId: consumers use it to ignore duplicates.
    event_id     UUID         NOT NULL,
    type         VARCHAR(100) NOT NULL,
    aggregate_id BIGINT       NOT NULL,
    payload      TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    -- NULL means "still to be published".
    published_at TIMESTAMPTZ,
    CONSTRAINT uq_outbox_events_event_id UNIQUE (event_id)
);

-- The relay only ever reads the rows that still have to be published: index only those.
CREATE INDEX ix_outbox_events_pending ON outbox_events (id) WHERE published_at IS NULL;
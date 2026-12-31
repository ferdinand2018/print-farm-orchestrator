ALTER TABLE outbox_event ADD COLUMN seq bigint GENERATED ALWAYS AS IDENTITY;
ALTER TABLE outbox_event ADD COLUMN owner uuid;
ALTER TABLE outbox_event ADD COLUMN lease_until timestamptz;
CREATE INDEX ix_outbox_order_queue ON outbox_event(aggregate_id, seq) WHERE sent_at IS NULL;
CREATE INDEX ix_outbox_queue ON outbox_event(seq) WHERE sent_at IS NULL;
CREATE TABLE plan_snapshot (
    revision bigint PRIMARY KEY,
    algorithm varchar(80) NOT NULL,
    created_at timestamptz NOT NULL,
    compressed_input bytea NOT NULL
);

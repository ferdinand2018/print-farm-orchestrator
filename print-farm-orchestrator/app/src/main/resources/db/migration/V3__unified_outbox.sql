ALTER TABLE outbox_event
    ADD COLUMN destination varchar(40) NOT NULL DEFAULT 'kafka',
    ADD COLUMN event_type varchar(80) NOT NULL DEFAULT 'LEGACY',
    ADD COLUMN delivery_state varchar(16) NOT NULL DEFAULT 'PENDING'
        CHECK (delivery_state IN ('PENDING', 'SENT', 'REVIEW', 'DEAD')),
    ADD COLUMN idempotency_key varchar(255),
    ADD COLUMN trace_id varchar(128),
    ADD COLUMN http_status integer,
    ADD COLUMN attempt_count integer NOT NULL DEFAULT 0,
    ADD COLUMN replay_count integer NOT NULL DEFAULT 0,
    ADD COLUMN last_error varchar(255),
    ADD COLUMN next_attempt_at timestamptz;

UPDATE outbox_event SET delivery_state = 'SENT' WHERE sent_at IS NOT NULL;
UPDATE outbox_event SET idempotency_key = id::text WHERE sent_at IS NULL;

CREATE INDEX ix_partner_delivery ON outbox_event(next_attempt_at, seq)
    WHERE destination <> 'kafka' AND delivery_state = 'PENDING';

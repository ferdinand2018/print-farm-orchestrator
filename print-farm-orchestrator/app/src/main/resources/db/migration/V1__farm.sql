CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA public;
CREATE TABLE schedule (id integer PRIMARY KEY, revision bigint NOT NULL);
INSERT INTO schedule VALUES (1, 0);

CREATE TABLE print_order (
    id uuid PRIMARY KEY, source varchar(80) NOT NULL, external_id varchar(80) NOT NULL,
    model varchar(80) NOT NULL, material varchar(80) NOT NULL, color varchar(80) NOT NULL,
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 1000), due_at timestamptz NOT NULL,
    urgent boolean NOT NULL, created_at timestamptz NOT NULL, accepted integer NOT NULL DEFAULT 0,
    cancelled boolean NOT NULL, reason text, UNIQUE (source, external_id),
    CHECK (accepted BETWEEN 0 AND quantity)
);
CREATE TABLE printer (
    id varchar(80) PRIMARY KEY, kind varchar(80) NOT NULL, width_mm integer NOT NULL,
    depth_mm integer NOT NULL, height_mm integer NOT NULL, nozzle_microns integer NOT NULL,
    material varchar(80) NOT NULL, color varchar(80) NOT NULL, spool_id varchar(80) NOT NULL,
    online boolean NOT NULL, last_seen timestamptz
);
CREATE TABLE print_profile (
    id varchar(80) PRIMARY KEY, model varchar(80) NOT NULL, kind varchar(80) NOT NULL,
    width_mm integer NOT NULL, depth_mm integer NOT NULL, height_mm integer NOT NULL,
    nozzle_microns integer NOT NULL, material varchar(80) NOT NULL, pieces integer NOT NULL,
    grams integer NOT NULL, duration_minutes integer NOT NULL, file_name varchar(160) NOT NULL,
    CHECK (pieces > 0 AND grams > 0 AND duration_minutes > 0)
);
CREATE TABLE print_attempt (
    id uuid PRIMARY KEY, order_id uuid NOT NULL REFERENCES print_order,
    printer_id varchar(80) NOT NULL REFERENCES printer, profile_id varchar(80) NOT NULL REFERENCES print_profile,
    spool_id varchar(80) NOT NULL, file_name varchar(160) NOT NULL, pieces integer NOT NULL, grams integer NOT NULL,
    start_at timestamptz NOT NULL, end_at timestamptz NOT NULL, state varchar(30) NOT NULL,
    progress integer NOT NULL DEFAULT 0, accepted integer, used_grams integer,
    last_sequence bigint NOT NULL, event_source varchar(80), CHECK(end_at > start_at),
    CHECK(accepted BETWEEN 0 AND pieces AND used_grams BETWEEN 0 AND grams),
    EXCLUDE USING gist (printer_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&)
        WHERE (state NOT IN ('CANCELLED','FAILED','DONE'))
);
CREATE INDEX ix_order_attempt ON print_attempt(order_id);
CREATE UNIQUE INDEX ux_printer_in_use ON print_attempt(printer_id)
  WHERE state IN ('STARTING','PRINTING','UNLOADING','UNKNOWN','SETTLING');
CREATE TABLE spool (id varchar(80) PRIMARY KEY, available integer NOT NULL CHECK (available >= 0));
CREATE TABLE booking (id uuid PRIMARY KEY, spool_id varchar(80) NOT NULL REFERENCES spool, grams integer NOT NULL,
    used integer CHECK (used BETWEEN 0 AND grams));
CREATE TABLE outbox_event (
    id uuid PRIMARY KEY, aggregate_id uuid NOT NULL, payload text NOT NULL, created_at timestamptz NOT NULL, sent_at timestamptz
);
CREATE INDEX ix_outbox_pending ON outbox_event(created_at) WHERE sent_at IS NULL;

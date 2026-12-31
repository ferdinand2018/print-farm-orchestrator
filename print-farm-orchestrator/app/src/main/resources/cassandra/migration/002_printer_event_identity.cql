CREATE TABLE IF NOT EXISTS printer_event_identity (
    source_name text,
    event_id uuid,
    printer_id text,
    recorded_at timestamp,
    format_version int,
    attempt_id uuid,
    sequence_number bigint,
    event_kind text,
    progress int,
    nozzle_c double,
    bed_c double,
    PRIMARY KEY ((source_name, event_id))
);

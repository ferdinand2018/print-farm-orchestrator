CREATE TABLE IF NOT EXISTS printer_history (
    printer_id text,
    bucket_day date,
    recorded_at timestamp,
    source_name text,
    event_id uuid,
    format_version int,
    attempt_id uuid,
    sequence_number bigint,
    event_kind text,
    progress int,
    nozzle_c double,
    bed_c double,
    PRIMARY KEY ((printer_id, bucket_day), recorded_at, source_name, event_id)
) WITH CLUSTERING ORDER BY (recorded_at DESC, source_name ASC, event_id ASC);

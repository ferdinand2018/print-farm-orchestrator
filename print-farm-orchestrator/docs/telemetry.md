# Printer telemetry

The [OpenAPI contract](../app/src/main/resources/swagger/telemetry.yml) describes history queries and demo readings. Generate the Java interface and DTOs with `./gradlew :app:generateTelemetryApi`. MapStruct converts a REST reading to a `PrinterEvent`. Kafka carries the same event as JSON.

## Try it locally

The local profile retains up to 10,000 distinct events in process memory. Restarting clears the history. The simulation endpoint requires `app.demo.enabled=true` and `app.telemetry.enabled=false`.

```bash
curl -i -X POST http://localhost:8080/api/v1/telemetry/simulate \
  -H 'Content-Type: application/json' \
  -d '{
    "version": 1,
    "source": "gateway",
    "eventId": "0bdbaabf-6eab-4424-be86-ef28b3a3c067",
    "printerId": "P1",
    "sequence": 3,
    "recordedAt": "2026-01-01T15:00:00+03:00",
    "kind": "READING",
    "bedC": 55.0,
    "nozzleC": 205.5
  }'

curl -fsS -G http://localhost:8080/api/v1/telemetry/P1 \
  --data-urlencode 'from=2026-01-01T09:00:00Z' \
  --data-urlencode 'to=2026-01-01T16:00:00Z' \
  --data-urlencode 'limit=100'
```

The POST returns 204 and the GET returns one reading at 12:00 UTC on an empty instance. Repeating the request keeps a single history row. Changing the temperature while reusing the same `source` and `eventId` returns 409.

History includes `from` and excludes `to`. Specify times with at most millisecond precision and a range of up to seven days. Results are newest first. The limit applies across all days, accepts 1 to 500 and defaults to 100. In secure mode, reading history requires `farm.read`.

## Kafka and Cassandra setup

Follow the [local Compose instructions](operations.md#kafka-and-cassandra) or supply `APP_TELEMETRY_ENABLED=true`, `KAFKA_BOOTSTRAP_SERVERS`, `CASSANDRA_CONTACT_POINTS`, `CASSANDRA_LOCAL_DATACENTER`, `CASSANDRA_KEYSPACE`, `CASSANDRA_USER` and `CASSANDRA_PASSWORD`. Kafka inherits transport settings from `spring.kafka`. With `spring.cassandra.ssl.enabled=true`, the driver verifies the hostname and uses the JVM trust store.

On a standalone test node in `datacenter1`, run this once in cqlsh.

```sql
CREATE KEYSPACE IF NOT EXISTS print_farm
WITH replication = {'class': 'NetworkTopologyStrategy', 'datacenter1': '1'};
```

For a multi-node deployment, configure the replication factor separately for each data center. Before listeners start, `org.cognitor.cassandra:cassandra-migration` applies [versioned CQL scripts](../app/src/main/resources/cassandra/migration) through a dedicated session. The numeric prefix before the first underscore determines the version. Consensus mode uses a lightweight transaction to select a migration leader. Grant table creation privileges and access to `schema_migration` and `schema_migration_leader`.

| Purpose | Default | Application setting |
| --- | --- | --- |
| Job events | `printer.events` | `app.telemetry.events-topic` |
| Sensor measurements | `printer.telemetry` | `app.telemetry.topic` |
| Consumer group | `print-farm-telemetry` | `app.telemetry.group-id` |

Create the two input topics and a corresponding `.DLT` topic for each. Match each dead-letter topic's partition count to its input. Send the printer ID as the Kafka key and the JSON shown above as the value.

A `READING` can omit `attemptId`. For `STARTED`, `PROGRESS`, `STOPPED`, `COMPLETED` or `FAILED`, include the attempt UUID. A `PROGRESS` event also requires `progress` from 0 to 100. Keep the source stable and increase `sequence` within each attempt.

## Processing and recovery

1. `PrinterEventListener` splits a poll into batches according to `telemetry-batch-size` (default 100, range 1–500). It processes one printer's records sequentially within each batch. Different printers run concurrently on virtual threads. There is no common ordering across topics.
2. `PrinterEventConsumer` decodes the payload, checks the key against `printerId` and passes the event to `TelemetryService` for validation and persistence.
3. Cassandra claims `(source, eventId)` with `IF NOT EXISTS` in `printer_event_identity`. An identical redelivery can finish the upsert into `printer_history` if a crash occurred between the two writes. History is partitioned by printer and UTC day. The identity check costs a lightweight transaction and an extra row. Plan retention for both tables together.
4. `PrinterEventService` processes the domain event synchronously. It checks the printer, attempt, source and sequence before changing job state. Successful records can be delivered again after a failure. The batch listener reports the earliest failed index so that only preceding records can be committed.
5. `DeadLetterProducer` routes malformed JSON, mismatched keys and conflicting event IDs to the corresponding DLT. Retryable failures get two additional attempts one second apart. A failed DLT send propagates the failure. After resolving a temporary outage, replay affected records to their original topics with their existing keys and IDs. Investigate conflicting payloads before replay.

## Observability and checks

`/actuator/prometheus` exposes the counters `print_farm_telemetry_processed_total`, `print_farm_telemetry_rejected_total` and `print_farm_telemetry_dlt_total`, plus the timer `print_farm_telemetry_processing_seconds`. Counts include repeated handler calls. Labels use bounded values such as event kind and rejection reason.

Each record starts a local observation. Structured logs keep `traceId` and `spanId` inside `mdc` when a span is active. During processing `mdc.eventId` identifies the business event. Trace context stays local across asynchronous work. The service neither imports nor injects trace headers, and the dead-letter producer strips known incoming tracing headers before forwarding. Use the domain event ID for cross-system correlation.

Run the [component tests](component-tests.md) with Docker to exercise Kafka delivery, duplicate detection, invalid messages, DLT routing, job completion and history over two UTC dates.

```bash
./gradlew :component-tests:test --tests 'io.printfarm.queue.*' --tests 'io.printfarm.rest.GetTelemetryTest'
```

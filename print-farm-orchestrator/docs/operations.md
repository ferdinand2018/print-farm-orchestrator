# Operating a print farm

One deployment coordinates one logical farm. Each profile names a prepared G-code file and specifies the printer type, bed dimensions, nozzle, material and number of parts per run. Use separate model IDs for design revisions. Upload the G-code to the printer before dispatch. The service does not slice models or transfer files.

## A 48-part order

Start from a clean local database. The local profile binds to loopback, loads two printers and uses simulated partners.

```bash
docker compose up -d --wait postgres
./gradlew :app:bootRun
```

In another terminal, run `python3 tools/demo.py` for the [automated example](../tools/demo.py), or use Swagger UI and the steps below. The demo uses a stable order reference. Running it again on the same database continues the existing order and preserves prior inspections.

Submit this body to `POST /api/v1/orders`.

```json
{
  "source": "shop",
  "externalId": "A-48",
  "model": "bracket-v1",
  "quantity": 48,
  "material": "PLA",
  "color": "black",
  "dueAt": "2031-07-01T13:00:00Z",
  "urgent": false
}
```

All REST paths below start with `/api/v1`. Follow the first scheduled attempt on its assigned printer.

| Step | Request | Expected result or next action |
| --- | --- | --- |
| 1 | `GET /printers`, `GET /profiles` | Printers P1 and P2 can print brackets in batches of 12 (B12) or 2 (B02). |
| 2 | `POST /orders` | HTTP 202 with an order UUID. The matching [SOAP request](../tools/partners/submit.xml) returns the same UUID. |
| 3 | `POST /plans/preview` with no body | Four 100-minute slots across two printers. Each includes 90 minutes of printing and 10 minutes for unloading. |
| 4 | `POST /plans/confirm` | Send only `revision`, `anchor` and `algorithm` from the preview. Save the returned attempt IDs. |
| 5 | `POST /attempts/{id}/reserve` | The warehouse reserves 200 g and the attempt becomes `READY`. |
| 6 | `POST /attempts/{id}/start` | After checking the bed and material, send `{"bedClear":true,"materialChecked":true}`. The attempt becomes `PRINTING`. |
| 7 | `POST /telemetry/simulate` | Send a `COMPLETED` event with the attempt and printer IDs. The attempt becomes `UNLOADING`. The demo script constructs this message. |
| 8 | `POST /attempts/{id}/inspect` | For example, send `{"accepted":10,"usedGrams":190,"bedClear":true}`. The warehouse releases the unused 10 g. |
| 9 | `GET /orders/{id}`, then another preview | 10 parts were accepted. The remaining 38 require three runs of B12 and one of B02. |

## Planning and concurrency

A preview leaves equipment available. The planner subtracts accepted and already committed quantities, then considers compatible online printers. It uses dynamic programming to find an exact combination of profiles, minimizing the number of runs and then total print time. It assigns each batch to the earliest available compatible printer. When no exact combination exists, the preview contains a warning.

Confirm within five minutes while the schedule revision and selected algorithm are unchanged. On HTTP 409, request another preview. Confirmation replaces only `PLANNED` work across the farm and saves a GZIP-compressed snapshot of the inputs in PostgreSQL.

PostgreSQL enforces unique order references by `(source, externalId)`. A range exclusion constraint prevents overlapping slots on the same printer. A partial unique index prevents a second active attempt. Schedule changes lock the farm revision row. Planning calculations and remote calls run outside that lock.

## Recovering interrupted operations

| Situation | Action |
| --- | --- |
| Printer unavailable | Send `{"online":false}` to `POST /printers/{id}/availability`. Release unused reservations with `POST /attempts/{id}/release` and recalculate the plan. |
| Order cancellation | Release reservations and finish active attempts, then call `POST /orders/{id}/cancel`. |
| Interrupted warehouse operation | Retry `reserve` in `RESERVING`, `release` in `RELEASING`, or `inspect` with the original quantities in `SETTLING`. Keep the same attempt UUID. |
| Ambiguous start | Call `POST /attempts/{id}/reconcile` for `STARTING` or `UNKNOWN`. The service compares the active filename to the expected G-code. A mismatch leaves the attempt in `UNKNOWN`. Check the device and wait for confirmation before further action. |
| Job completed, stopped or failed | Unload and inspect the parts. After a failed run you can accept zero parts and record actual material usage. The next plan covers outstanding demand. |

The [outbox guide](outbox.md) covers REST and SOAP failures, retry decisions and diagnostic queries. The [partner guide](partners.md) describes the external systems.

## Kafka and Cassandra

Stop the running local application before switching modes.

```bash
docker compose --profile events up -d --wait
docker compose exec -T cassandra cqlsh -f /tmp/keyspaces.cql
APP_TELEMETRY_ENABLED=true APP_EVENTS_ENABLED=true ./gradlew :app:bootRun
```

Send [printer telemetry](telemetry.md) through Kafka. This disables the simulation endpoint. The printer must have reported within the previous 120 seconds before a start. Use one source with increasing sequence numbers for the lifetime of an attempt.

With `APP_EVENTS_ENABLED=true`, `OrderEventProducer` publishes order events to `farm.orders` by default. Each replica claims the oldest pending event for a given order using `SKIP LOCKED` and a 30-second lease. A crash after publication can cause redelivery. Consumers should deduplicate by `eventId`.

## Feature flags and rate limits

```bash
docker compose --profile extras up -d
APP_FLAGS_REMOTE=true APP_CACHE_SHARED=true ./gradlew :app:bootRun
```

The [sample flagd configuration](../deploy/flags.example.json) defines five settings.

| Key | Effect |
| --- | --- |
| `scheduling-v2` | Sort by estimated latest start time instead of due date within each urgency class. |
| `shadow-planning` | Calculate the alternative plan concurrently and record its delay without applying it. |
| `auto-reassign` | Replan pending work when a printer goes offline. |
| `pause-dispatch` | Block new starts. |
| `telemetry-batch-size` | Process 1 to 500 records per batch, with 100 as the fallback. |

At startup the service preloads the flags. Each subsequent read queries the source first. If flagd is unavailable, the last successful value remains usable until `app.flags.cache-ttl` expires (two minutes by default). After expiry, or on a cold start with no source, [FeatureToggles](../app/src/main/java/io/printfarm/model/enums/FeatureToggles.java) supplies defaults, including paused dispatch. The next successful read restores the live value. With remote flags disabled, use local application properties such as `--app.flags.shadow-planning=true`.

Ehcache stores profile data per revision. Each replica uses a Bucket4j bucket with capacity 30 and a refill rate of 30 tokens per second for preview and confirmation. In shared mode, a Valkey transaction uses `INCR` and `EXPIRE NX` for a farm-wide limit of 60 requests per one-second window. Exceeding either limit returns HTTP 429.

## Current boundaries

The [specification](SPECIFICATION.md) describes the target system. The current application supports one loaded spool per printer and checks stock during reservation. Its local warehouse uses S1 and S2. A remote warehouse maintains its own inventory. Scheduling uses a heuristic to assign batches and does not exhaustively search all permutations. Active jobs stay on their assigned devices. There is no RabbitMQ integration or separate frontend.

Before connecting real equipment, confirm the printer addresses and access rights, configure [credentials](vault.md), test each hardware model and measure performance under expected load. Use `./gradlew fullBuild` to run the [isolated component suite](component-tests.md).

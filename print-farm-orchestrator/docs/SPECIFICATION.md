# 3D print farm orchestration

Project `print-farm-orchestrator` · version 2.1

Java backend for scheduling 3D print jobs, reserving filament and recovering from printer failures.

This specification describes the operator's goals, the behavior of version 2.1 and acceptance scenarios. Items marked **Future work** are design targets. The [operations guide](operations.md) covers running the service. REST paths below use the `/api/v1` prefix.

## 01. What the farm owner needs

One printer is busy, another needs unloading and a third has a full queue until the evening. An urgent order arrives. Within a minute I want to know where it can run, whether there is enough filament and what I can promise the customer.

- **Enter an order once.** Specify the model, quantity, material, color and deadline. Orders from our inventory system go into the same queue.
- **Find a compatible printer.** Explain when the part does not fit the bed or needs a different nozzle.
- **Check material.** If a spool contains 300 g and another order has reserved 200 g, only 100 g is available.
- **Understand the trade-off.** Show the effect of urgent work on other deadlines before I confirm a change.
- **Recover from a breakdown.** Keep the accepted parts, move outstanding work and decide what to do with the interrupted print.
- **Account for defects.** If two of twelve parts fail inspection, print only those two again. Include material spent on rejects.
- **Review the history.** Look up a single order to see which printers ran it, how many attempts it took, who approved the schedule and why delivery moved.

### A useful outcome

I open an order for 48 brackets. Four runs on two printers should finish at 12:20. After one printer breaks down I want to see the revised finish time of 14:00 and which batch can move. Section 03 gives the inputs and arithmetic for this example.

The project serves an FDM farm using filament and prepared G-code. An operator can use Swagger UI, local equipment adapters and a simulated warehouse. A dedicated front end is future work.

## 02. From order to accepted parts

The farm needs a feasible schedule, a safe way to run it and a count of parts that passed inspection. An order may span several printers.

### Responsibilities

| Participant | Actions |
| --- | --- |
| Dispatcher | Enter and cancel orders, set urgency and deadlines on submission, preview and confirm schedules. |
| Operator | Check the printer and spool, confirm the start, remove parts and report accepted pieces and material used. |
| Administrator | Register equipment and profiles, configure credentials, integrations and planning policy. |
| External system | Submit orders and read status under the assigned permissions. Equipment publishes events. |

### Records

| Object | Data in version 2.1 |
| --- | --- |
| Order | Source, external ID, model identifier, quantity, material, color, deadline, urgency, submission time and accepted quantity. |
| Print profile | Prepared file name, model, printer type, nozzle size, occupied dimensions, pieces per bed, print duration and filament weight. |
| Printer | ID, type, XYZ envelope, nozzle, loaded spool, material, color, online flag and last heartbeat. |
| Batch | One complete build plate. A preview slot identifies its order, printer, profile, time and quantity. Confirmation creates an attempt. |
| Attempt | ID, printer, order, file and profile, spool, planned interval, state, progress, material and inspection results. |

A slicer prepares each file. A plate has a fixed yield. When available files cannot produce the exact outstanding quantity, the dispatcher must supply another profile. Completion depends on **accepted** pieces. Durations use minutes, mass uses grams and timestamps use UTC. Versioned names such as `bracket-v1` identify a specific model.

**Future work** includes explicit site and file revisions, site-local display times, planned maintenance windows, independent batch identifiers and actual start and finish timestamps on each attempt.

## 03. Schedule calculation

A preview answers when each order could finish and identifies work that cannot be assigned. A forecast is an estimate. Material reservation is a separate step.

1. **Freeze the inputs.** `PlanStoreService` reads a consistent snapshot. Reserved and active work remains fixed. Subtract accepted pieces and pieces already committed to fixed attempts.
2. **Order the work.** `PlannerService` puts urgent orders first. The `deadline` algorithm then compares due dates, creation times and order IDs.
3. **Filter candidates.** Match the order's model and material to profiles. Check each online printer's type, nozzle, workspace, material and color. A profile is usable if at least one printer can run it.
4. **Split the order.** Dynamic programming finds an exact number of parts with the fewest runs and then the shortest total print time. Profiles are considered in ID order to break ties deterministically. Four 12-piece plates produce exactly 48 brackets.
5. **Assign slots.** Choose the compatible printer that is available first, then the lower printer ID. Add ten minutes to each profile's duration for unloading. Return a warning when there is no compatible printer or exact combination.
6. **Confirm a preview.** Supply its revision, anchor time and algorithm. `PlanningService` rejects anchors more than five minutes old or more than five seconds ahead, and checks the selected algorithm and schedule revision. It recomputes the plan. Under the schedule lock, `PlanStoreService` checks the revision again, cancels superseded planned attempts and saves the new assignments, snapshot and events.

### Worked example with 48 brackets

Both printers are available at 09:00. The deadline is 13:00. Each plate takes 90 minutes to print and ten to unload and inspect. Filament is available and the operator acts on time.

| Interval | Original plan | If P2 fails at 10:40 |
| --- | --- | --- |
| 09:00–10:40 | P1 prints A and P2 prints B. | Both plates pass inspection. 24 brackets are complete. |
| 10:40–12:20 | P1 prints C and P2 prints D. | P1 prints C. D has not started. |
| 12:20–14:00 | All 48 brackets are ready at 12:20. | P1 prints D. All 48 brackets are ready at 14:00. |

Mark P2 offline, release any unused reservation for D, preview and confirm the replacement plan. The finish time moves by 100 minutes. The order is 60 minutes late. A and B remain complete.

### Alternative algorithm

The `slack` variant ranks orders within an urgency group by estimated latest start time. It subtracts estimated production time from the deadline. Both variants use the same assignment rules. In shadow mode the alternative reads the same snapshot and supplies delay metrics only.

**Future work** includes evaluating multiple queue positions to minimize late urgent orders, total delay and spool changes in that order. A plan comparison view could show the change per order, exact dimension mismatches, preparation time and spool swaps.

## 04. Running a print

A scheduled end time never authorizes the next start. The previous attempt must release the bed. The operator must check the material and confirm the bed is clear.

| State | Meaning and next action |
| --- | --- |
| `PLANNED` | A printer, profile and interval have been assigned. Request a reservation for the specified spool. |
| `RESERVING` | The warehouse is processing the request. A refusal returns the attempt to `PLANNED`. |
| `READY` | Material is reserved. Check dispatch policy, printer state and queue position. With telemetry enabled a heartbeat must be less than 120 seconds old. |
| `STARTING` | The start decision is committed before contacting the printer. A second replica cannot start the same attempt again. |
| `PRINTING` | The start succeeded or equipment confirmed it. Progress is monotonic. The run is fixed during replanning. |
| `UNKNOWN` | The start outcome is uncertain. Reconcile the active job's file with the expected file before proceeding. |
| `UNLOADING` | Completion, failure or stop requires operator inspection. The machine remains occupied. |
| `SETTLING` | Accepted quantity and used grams have been recorded. The warehouse must settle the reservation. |
| `DONE` | Accepted parts count toward the order. Remaining demand is eligible for the next plan. |
| `RELEASING`, `CANCELLED` | Return an unused reservation or remove a planned attempt. A cancelled attempt cannot start. |

### Exceptional cases

- **Move before launch.** Release a ready attempt, confirm that release and replan. The new attempt needs its own reservation.
- **Stop during a run.** If 80 g of a 200 g reservation was used, report 80 g at inspection. Return 120 g and plan outstanding parts under a fresh attempt ID.
- **Partial rejection.** Accepting ten of twelve creates demand for two. If the farm has no suitable two-piece combination, show the planning warning.
- **Cancel an order.** Cancellation is allowed while every open attempt is still planned. First release unused reservations or finish inspecting active work. Completed counts and recorded costs remain available.
- **Lose contact.** A stale heartbeat blocks launch when telemetry is required. It cannot establish that an active run failed. Mark a printer offline to exclude it from new assignments.

**Future work** includes atomic reservation transfers and reconciliation against a printer-supplied job ID. Matching a file alone cannot distinguish successive runs of the same file.

## 05. Why a layered monolith

One Spring Boot JAR owns the order, schedule and execution workflows. A dispatcher can commit assignments, a schedule revision and outgoing events in a single PostgreSQL transaction. The scheduler can be tested directly with ordinary Java objects. A single development team can release one artifact while exercising real integration and concurrency problems.

| Responsibility | Main classes |
| --- | --- |
| Orders | `OrderService` validates submissions, detects duplicates, calculates outstanding work and handles cancellation. |
| Fleet | `FleetService` and `ProfileCatalogService` manage capabilities, profiles and availability. |
| Planning | `PlanningService` coordinates previews, `PlannerService` calculates slots and `PlanStoreService` reads and commits snapshots. |
| Filament | `WarehouseSoapClient` and `LocalWarehouseService` implement the warehouse contract. |
| Execution | `ExecutionService` coordinates physical actions. `AttemptStateService` commits state changes and events around remote calls. |
| Telemetry | `TelemetryService` validates and stores history. `PrinterEventService` applies applicable events to the current attempt. |
| Delivery | `OutboxService` writes records. `OutboxDeliveryService` leases and completes them for the producer and partner worker. |

In-process service calls keep the workflow together. Repositories own persistence. Printer and warehouse calls run outside the database transactions that lock the schedule.

All replicas run the same release. Heavy telemetry traffic therefore affects the whole application. If load tests show sustained interference with planning despite separate execution pools, telemetry ingestion is the first candidate for extraction.

## 06. Integrations and contracts

Spring MVC and Spring-WS submit orders through the same business rules. Both return the order ID after the transaction commits. A dispatcher explicitly requests a preview and confirms it.

| Channel | Operation | Behavior |
| --- | --- | --- |
| REST | `POST /orders` | Return HTTP 202 and the order view. An identical submission returns the original ID. |
| REST | `GET /orders/{id}`, `POST /orders/{id}/cancel` | Read quantities, forecast, history and the blocking reason, or cancel eligible work. |
| REST | `POST /plans/preview`, `POST /plans/confirm` | Preview without saving. Confirm the matching version. Stale plans return HTTP 409. |
| REST | `POST /attempts/{id}/{action}` | Use `reserve`, `start`, `reconcile`, `release` or `inspect`. |
| REST | `/printers`, `/profiles`, `/printers/{id}/availability` | List and register printers or profiles and change printer availability. |
| REST | `GET /telemetry/{printerId}`, `POST /telemetry/simulate` | Read history. The simulator requires demo mode with Kafka telemetry disabled. |
| SOAP | `SubmitPrintOrder`, `GetOrderStatus` | Accept an order or return its status. Invalid requests produce SOAP faults. The service publishes `/ws/orders.wsdl`. |
| Kafka | `printer.events`, `printer.telemetry` | Read started, progress, stopped, failed, completed and temperature events keyed by printer ID. |

Order identity is the pair `(source, externalId)` across REST and SOAP. Reusing it with different order data is a conflict. Printer event identity is `(source, eventId)`. A conflicting payload must never replace earlier history.

### Outbound operations

- `RemoteEquipment` checks the printer and material catalog in parallel. `PrinterFeignClient` reads the job and selects a prepared file. `CatalogFeignClient` checks whether the material is enabled. The printer endpoint supports a gateway and a single-printer configuration.
- `WarehouseSoapClient` uses Spring-WS and `WebServiceTemplate` to reserve material, check the result of an uncertain write, settle usage and release stock. The warehouse must deduplicate writes by attempt ID and operation.
- `OrderEventProducer` publishes order and attempt events to `farm.orders` using the order ID as the key. An event includes `eventId`, `orderId`, `type`, `at`, `actor` and `details`.

The OpenAPI YAML contracts live in `app/src/main/resources/swagger`. The Gradle task `:app:generateSwaggers` generates the server and client interfaces and DTOs before compilation. REST controllers implement generated interfaces. Each annotated Feign interface extends its generated contract without redeclaring endpoints. The SOAP schemas live under `resources/wsdl`.

### Error handling

`ErrorCode` defines the numeric code, HTTP status, English description and retry policy. `ValidationException` represents invalid input. `ApplicationException` carries a classified application or partner error. `ResponseAspect` and MVC advice use the same error mapping for controller failures and requests rejected during binding.

REST errors handled by this mapping include `status`, `code`, `errorCode`, `message` and a UTC `timestamp`. Examples include HTTP 400 for invalid input, 404 for a missing order, 409 for a stale plan, 429 for rate limiting and 500 for unexpected failures. A partner rejection can be reported as 502 while remaining ineligible for retries. Logs contain diagnostics. Clients receive the public error description.

## 07. Persistence and consistency

| Store | Responsibility | Access and migrations |
| --- | --- | --- |
| PostgreSQL | Orders, profiles, printers, attempts, schedule revisions and snapshots, local spools, bookings and the shared outbox. | Spring Data JPA. Flyway applies versioned SQL under `db/migration`. Hibernate validates the resulting schema. |
| Apache Cassandra | Printer history, temperatures, progress, state events and event identities. | Spring Data Cassandra with `CassandraTemplate`. `cassandra-migration` applies numbered CQL scripts under `cassandra/migration` before enabling telemetry access. |

### Concurrent updates and outages

- **Two dispatchers confirm the same revision.** One changes the revision while holding the schedule lock. The other receives a conflict and must refresh the preview. PostgreSQL excludes overlapping live intervals on the same printer.
- **Kafka is unavailable after an order is saved.** The order and its outgoing event commit together. The outbox worker publishes later. A crash after publication can produce a duplicate, so downstream consumers must use the event ID.
- **The warehouse is unavailable.** The warehouse owns the authoritative stock level. No launch can proceed without a confirmed reservation. Database locks are released before external calls.
- **Cassandra becomes unavailable.** Order data remains in PostgreSQL. The telemetry listener uses bounded redelivery and a dead-letter topic. After recovery, replay any dead letters that still need processing. A stale printer heartbeat prevents launch when telemetry is required.

### History and reproducibility

History is partitioned by printer ID and UTC day. An identity claim detects conflicting payloads. A repeated identical event can finish an interrupted history upsert. A query spans at most seven days, uses millisecond precision, includes the start time, excludes the end time and returns up to 500 events. Readers traverse days from newest to oldest.

Late events can extend history. The current attempt only accepts matching printer and attempt IDs, a consistent event source and an increasing sequence while the attempt permits updates. A completed attempt cannot return to printing.

PostgreSQL stores a GZIP snapshot of planner inputs with the algorithm name and schedule revision. The two databases have independent migration histories. The [component tests](component-tests.md) allocate a PostgreSQL schema and a Cassandra keyspace per application process.

## 08. Running multiple replicas

Helm values specify two application replicas per test cluster and three per production cluster. Replicas serving one farm need the same authoritative databases and Kafka topics. Provisioning and replication of these backing services are infrastructure responsibilities.

| Work | Concurrency model |
| --- | --- |
| Partner reads | `CompletableFuture` runs independent checks on decorated Java 21 virtual threads. Per-partner limits and timeouts bound resource use. |
| Planning | A bounded pool compares scheduling algorithms on the same snapshot. Confirmation revalidates the revision. |
| Telemetry | Spring Kafka distributes partitions within a consumer group. `PrinterEventListener` splits batches and groups records by key. Different printers can run concurrently. `PrinterEventConsumer` implements `QueueConsumer` and handles one record at a time for each group. |
| Delivery | A short transaction claims an outbox row with a lease and owner token. A replacement worker can claim an expired lease. A stale owner cannot acknowledge the row. |

### Invariants

- A partial unique index prevents two active attempts on one printer across all instances.
- Separate Kafka topics have no shared ordering guarantee. Validate the attempt, source and sequence before applying a status update.
- Expiration of a lease cannot establish whether a physical start reached the printer. Reconcile uncertain work before any new command.

### Failure drill

Stop one replica after the database transaction commits but before the outgoing record is acknowledged. Let another replica acquire the expired lease. Verify the order, active attempt and reservation remain unique. Check any redelivery by event ID.

Local development uses one application and Compose dependencies. Helm supplies the Kubernetes deployment, service and health probes. **Future work** includes a three-node Cassandra failure exercise and an optional RabbitMQ adapter if a warehouse begins sending asynchronous confirmations. The current warehouse uses SOAP.

## 09. Partner failures and recovery

`PartnerCalls` applies Resilience4j policies per destination. The `client.printer`, `client.catalog` and `client.warehouse` sections configure endpoints, authentication, timeouts and retry budgets.

| Mechanism | Behavior |
| --- | --- |
| Retry | Retry safe operations on HTTP 429, 5xx and transient transport failures. The default maximum of three attempts includes the first call. The catalog waits 100 ms between attempts. The printer and warehouse wait 200 ms. |
| Circuit Breaker | One failed logical operation after exhausting retries opens that partner's circuit for ten seconds by default. A successful half-open probe restores traffic. Each replica has independent breaker state. |
| TimeLimiter | Bounds the combined wait for the printer and catalog reads. Each HTTP client also has connection and read timeouts. |
| Bulkhead | Caps calls in flight per partner. A slow warehouse cannot consume every printer permit. |
| Bucket4j and Valkey | A local token bucket limits planning requests. When enabled, Valkey adds a shared counter. Exceeding either limit yields HTTP 429. |

### Execution order and outbox

The bulkhead admits a request, the circuit breaker checks availability and Retry runs inside the breaker for safe operations. The breaker sees one final outcome. Ordinary 4xx errors, invalid requests and insufficient stock do not trigger a retry.

For a safe lookup that keeps returning HTTP 503, three attempts exhaust the default budget. Another call during the open interval fails locally. The [shared outbox](outbox.md) receives both failed requests with attempt counts of three and zero. These rows commit in an independent transaction even if the caller fails.

Each row carries a destination, operation, allowlisted payload, idempotency key, status when available, attempt counts, diagnostics and delivery state. Replayable partner reads enter `PENDING` with an initial delay. The worker replays only known operations. A permanent failure or exhausted replay budget moves the row to `DEAD`. A successful send becomes `SENT`. Kafka delivery preserves order within each aggregate and retries after lease expiry.

### Operations requiring reconciliation

Printer starts use one attempt by default. Immediate retries require a gateway that deduplicates by attempt ID. A warehouse write with a lost response first checks its status by that same ID. Failed writes needing inspection enter `REVIEW`. No background worker starts a printer or changes stock by replaying a stored write.

For inbound Kafka records, validation failures and permanent application errors go to the source topic's `.DLT`. Transient failures receive bounded retries. `DeadLetterProducer` handles publication. Retain the original event ID on manual recovery.

## 10. Runtime controls and access

With remote evaluation enabled, `FeatureFlagsService` reads flags through OpenFeature and flagd. Local runs can use application properties. `FeatureToggles` owns each storage key and its fallback.

| Key | Effect | Fallback |
| --- | --- | --- |
| `scheduling-v2` | Select the slack algorithm for new plans. | `false` |
| `shadow-planning` | Calculate the alternative on the same snapshot and record delay metrics without reservations or launch commands. | `false` |
| `auto-reassign` | Taking a printer offline through the fleet API triggers a preview and confirmation for movable work. Reserved and active attempts remain fixed. | `false` |
| `pause-dispatch` | Stop new launch commands. Order intake and telemetry continue. The local demo explicitly allows starts. | `true` |
| `telemetry-batch-size` | Bound each processing chunk to between 1 and 500 records. | `100` |

At startup the service evaluates every flag. A valid response refreshes the local cache. If the source fails, the last successful value is usable for two minutes by default. A cold start without a valid response or an expired cache entry uses the enum fallback. Failed evaluations never extend the cache lifetime.

### Cache boundaries

- Ehcache stores a replica-local profile catalog keyed by schedule revision. Entries expire after five minutes.
- Valkey holds the shared planning request counter. The warehouse and current attempt state remain authoritative for stock and permission to start.

### Access and credentials

With security enabled, Spring Security validates JWTs against the configured issuer. Read access to REST operations uses `farm.read`. Order and planning writes and the SOAP endpoints use `farm.plan`. Attempt actions use `farm.operate`. Fleet administration uses `farm.admin`. Actuator health and Prometheus endpoints must be protected at the network boundary.

The local demo disables authentication and binds to loopback. The warehouse client supports mutual TLS. Helm configures [Vault](vault.md) secret paths `print-farm-orchestrator/test` and `print-farm-orchestrator/prod`. The chart pins secret version 1 in a KV v2 mount. Keep real credentials outside Git.

## 11. Diagnosing incidents

Start with the affected order or attempt ID. Use metrics to narrow the time window and logs to inspect events in that window.

| Question | Tools | Evidence |
| --- | --- | --- |
| Can this replica serve requests? | Actuator | Liveness and readiness probes. A partner outage should not force every replica to restart. |
| How much work is affected? | Micrometer and Prometheus | Request and planning latency, accepted orders, rejected parts, retry counts and delivery outcomes. |
| What changed? | Grafana | Trends over time for application and telemetry signals. |
| Which action failed? | SLF4J, Logback JSON, MDC and Loki | English log messages, operation and status details, order or attempt IDs where available and nested diagnostic context. |
| Where was time spent? | OpenTelemetry, OTLP and Tempo | Local spans for asynchronous work. Optional OTLP export defaults to off. |
| Who needs to know? | Prometheus rules and Alertmanager | Grouped alerts. The local setup uses the Alertmanager UI. External destinations require configuration. |

### Diagnostic context

`FarmLogFormatter` includes `mdc.traceId` and `mdc.spanId` when a tracing context exists. `AsyncConfig` captures OpenTelemetry, Micrometer and MDC context for executor tasks, then restores the previous worker state. Parallel calls can have distinct span IDs within a single trace.

Trace identifiers stay out of business payloads, HTTP headers, SOAP messages, Kafka headers, the outbox and metric labels. Cross-service trace propagation is disabled. Use stable business IDs to follow a workflow across independent operations. Internal OTLP export is separately configurable.

### Signals and alerts

`FarmMetrics` records business events at the point where they occur. Examples include `farm.orders.created`, `farm.parts`, `farm.attempt.transitions`, `farm.planning`, `farm.delay.minutes`, `farm.shadow.delay.minutes`, `farm.partner.retries`, `farm.outbox.operations` and `print.farm.telemetry.dlt`. Use bounded label values such as algorithm, outcome and operation. A p95 latency is the duration within which 95 percent of observations finish.

To exercise the local alert rule, make the warehouse unavailable, trigger a retryable operation and observe the breaker state. Keep the circuit open through the configured alert interval. After recovery, allow a successful probe and check that the alert resolves.

**Future work** includes on-time delivery rate, unloading wait time, filament consumption, printer utilization, Kafka lag, oldest unsent event age and dead-letter backlog. Count arrivals and measure the outstanding backlog separately.

## 12. Build and test strategy

| Tool | Purpose |
| --- | --- |
| Java 21 and Spring Boot 3.x | Run APIs, business logic, event handling and scheduled workers in one application. |
| Gradle Kotlin DSL | Share dependencies through `gradle/libs.versions.toml`, generate contract types, compile, test and package the application. |
| Lombok and MapStruct | Reduce boilerplate and map external DTOs to the internal model. |
| GitHub Actions | Validate Compose and the four Helm configurations, run the build and archive reports and the executable JAR. |

The `app` module contains the application and its unit tests. Packages under `io.printfarm` are organized by layer. They include `aop`, `clients`, `config`, `constants`, `controllers`, `exception`, `mapper`, `message`, `metrics`, `model`, `model.enums`, `repository`, `service` and `utils`. The separate `component-tests` module exercises the executable. Helm and monitoring assets live in `deploy`.

### Verification levels

Run `./gradlew fullBuild` with Java 21 and a working Docker daemon. The sequence cleans both modules, assembles the executable, runs application tests and then runs component tests. Use `./gradlew :app:test` for focused checks.

- **Application tests** use JUnit Jupiter, AssertJ and focused test doubles. Verify deterministic scheduling, exact quantities, input validation, context propagation and flag fallback. JaCoCo reports unit coverage.
- **Component tests** start the packaged JAR in its own process. Testcontainers supplies PostgreSQL, Cassandra, Kafka, Valkey and Vault. WireMock simulates external HTTP and SOAP systems. The suite shares one process across ordinary tests and resets its data between scenarios. Each method marked `@IsolatedApplication` gets a separate process and data namespace. All processes use one WireMock instance and the same version of the test credentials.
- **Test organization** uses one test class per REST endpoint or SOAP operation, with Kafka scenarios under `queue`. Each scenario separates `//given`, `//when` and `//then`. Arrange fixtures, send a real request or message, check the response or outgoing event, verify partner calls and inspect persistent state where relevant. Awaitility waits for asynchronous effects.
- **Future work** includes SonarQube and Allure reports and repeatable load tests using Gatling and a Kafka event generator. Compare response times, errors and recovery on one and three replicas using the same dataset.

### Demonstration sequence

1. Submit an order, preview and confirm a plan, reserve material and run the 48-bracket example. Account for defects during inspection.
2. Exercise SOAP, REST partners, telemetry history and duplicate detection. Introduce a warehouse fault and an uncertain printer response.
3. Deploy multiple replicas. Compare planning algorithms and observe the effects of flags, rate limits, caches and failover.

## 13. Acceptance scenarios

The expected outcomes below define checks on synthetic data. They do not claim a successful run or measured performance. Retain the environment, commands and observed results with each report.

| Scenario | Action | Expected result |
| --- | --- | --- |
| 01. Duplicate order | Submit the same source and reference through REST and SOAP. | One order and one ID. A different payload for that key produces a conflict. |
| 02. Dimensions | Try a 250 mm profile on a 220 mm bed. | No slot on that printer. The preview warns about incompatibility. |
| 03. Concurrent stock requests | Two replicas request 200 g each from a spool containing 300 g. | One reservation succeeds. 100 g remains available. The other request must wait for material. |
| 04. Schedule recovery | At 10:40 mark P2 offline and replan D as in section 03. | A and B remain accepted. P1 finishes at 14:00, 60 minutes late. |
| 05. Unloading | Deliver a completion event without operator inspection. | The printer waits for unloading and a subsequent start is blocked. |
| 06. Defects | Accept ten of twelve parts and repeat the same inspection. | Ten pieces count once. Two remain outstanding. There is no duplicate stock charge. |
| 07. Warehouse outage | Lose the SOAP response after reservation. | A status check with the original attempt ID identifies the existing reservation. |
| 08. Replica failure | Stop the worker between database commit and Kafka acknowledgement. | Another replica can resume delivery. The existing attempt remains unique. |
| 09. Late event | Deliver an older progress update after inspection. | History retains the event. The attempt remains complete. |
| 10. Shadow planning | Compare 1,000 jobs on 20 printers. | Compare delay by algorithm. The shadow run creates no reservation or printer command. A one-minute runtime is a benchmark target. |

### Portfolio materials

Include the [README](../README.md), layered design, OpenAPI and SOAP contracts, request examples, test reports and dashboards. For performance claims, include the dataset, hardware, replica counts, commands and comparable measurements.

### Technical references

[OctoPrint API](https://docs.octoprint.org/en/main/api/job.html) · [Virtual printer](https://docs.octoprint.org/en/main/development/virtual_printer.html) · [Spring Data JPA](https://docs.spring.io/spring-data/jpa/reference/index.html) · [Flyway](https://documentation.red-gate.com/flyway)

[Spring Data Cassandra](https://docs.spring.io/spring-data/cassandra/reference/) · [cassandra-migration](https://github.com/Contrast-Security-OSS/cassandra-migration) · [OpenFeature](https://openfeature.dev/docs/tutorials/getting-started/java/spring-boot/) · [Resilience4j](https://resilience4j.readme.io/docs/getting-started-3)

# Component tests

Run from the project root with JDK 21 and a Docker daemon that can run Linux containers.

```bash
./gradlew :component-tests:test
./gradlew :component-tests:test --tests 'io.printfarm.rest.SubmitOrderTest'
./gradlew :component-tests:test --tests 'io.printfarm.queue.*'
```

Gradle builds `:app:bootJar` before the component test task. The task runs on every invocation. For a clean build followed by unit and component tests, use `./gradlew fullBuild`.

Open `component-tests/build/reports/tests/test/index.html` for the test report. Each JVM writes one log under `component-tests/build/component-logs/`. The Gradle report includes the test method and log filename in standard output. Clean the build directory before counting JVM starts. If startup fails, the readiness check reports the relevant file. The suite requires Docker by default and fails if the dependencies cannot start.

## How a test runs

[ComponentStack](../component-tests/src/test/java/io/printfarm/support/ComponentStack.java) starts PostgreSQL, Cassandra, Kafka, Vault and Valkey once per JUnit suite. All tests use one WireMock server for the external printer, catalog and warehouse. The tests call the packaged application over HTTP or through Kafka. No Spring bean is replaced in the application.

[ComponentSuite](../component-tests/src/test/java/io/printfarm/support/ComponentSuite.java) starts the shared JAR on the first ordinary test and waits for readiness. The Gradle task runs tests sequentially in one fork. A clean successful run of 32 methods has six application starts.

| Scenarios | Methods | Application |
| --- | ---: | --- |
| Standard REST, SOAP, Kafka and metrics checks | 27 | One shared process |
| Partner failures in `StartAttemptTest` and `ReserveAttemptTest` | 4 | One private process per method to contain circuit breaker state |
| `SimulateTelemetryTest` | 1 | One private process with demo mode on and telemetry off |

Add [@IsolatedApplication](../component-tests/src/test/java/io/printfarm/support/IsolatedApplication.java) to a method that changes startup properties, opens a circuit, exhausts a local rate limiter or needs a fresh log. A class-level annotation gives every method its own JVM. Startup overrides without the annotation fail immediately. Filtering for isolated methods alone never starts the shared JVM.

## Isolation between methods

Before the next method starts, the fixture waits for inbound Kafka offsets to be committed and for active outbox delivery to finish. It then resets the previous shared process's data, including when the next method is isolated. The previous HTTP clients and JDBC connection have already closed.

| Resource | Reset or lifetime |
| --- | --- |
| PostgreSQL | Truncate business tables, restart identities and restore the initial schedule in one transaction. Keep Flyway history. Tests call `seedFarm()` only when needed. |
| Cassandra | Truncate populated history and identity tables. Keep the keyspace and migration history for the lifetime of each process. |
| Kafka | Delete consumed input records, dead letters and published orders through their end offsets. Keep the consumer group and its committed positions. |
| Valkey | Remove the rate-limit key and verify that the disposable database is empty. |
| Vault | Write two versions once, read version 1 for all processes, then remove the suite-owned path at shutdown. See [Vault](vault.md). |
| WireMock | Reset mappings, scenarios and recorded requests before each method. |
| Metrics | Compare the change in a counter across the request. Earlier methods can contribute to the initial value. |

Isolated JVMs stop after their test and release their private schemas, keyspaces and topics. If a shared test fails, the fixture discards that process to prevent follow-up failures from stale state. The next ordinary test starts a fresh instance. The JUnit root closes the remaining process before stopping the infrastructure.

The component profile runs with partner clients, shared rate limiting and Kafka enabled. OAuth and remote flag resolution are disabled. Local tracing is enabled without an OTLP export destination. Individual scenarios can override properties, for example to exercise the demo telemetry endpoint. Kubernetes and the External Secrets Operator are outside the suite.

## PostgreSQL fixture checks

Flyway creates a schema for each application process. The application uses that schema for its tables. [TestDatabase](../component-tests/src/test/java/io/printfarm/support/TestDatabase.java) supplies the same name to the PostgreSQL driver through the `currentSchema` connection property and verifies the active schema before handing a connection to the fixture. Fixture operations cannot fall back to tables in `public`.

Testcontainers 1.21.4 supplies a URL with `?loggerLevel=OFF`. Appending a second question mark hides the schema parameter inside the first option. This used to cause SQLSTATE 42P01 when seeding `spool` or inserting a row into `print_order`. Local runs add an application name to the validated loopback URL so both environments exercise URLs with existing options.

To repeat the affected scenarios, run the following command from the project root.

```bash
./gradlew :component-tests:test --tests '*PrinterEventsTest' --tests '*CancelOrderTest' --tests '*ConfirmPlanTest'
```

Gradle prints the nested SQL error on failure. Check the first PostgreSQL error and compare the schema with the Flyway migration entries in the matching JAR log under `component-tests/build/component-logs/`. The fixture owns its schema and cleans it up automatically.

## Kafka fixture checks

After Kafka acknowledges topic creation, the broker may still be missing partition metadata. [TestTopics](../component-tests/src/test/java/io/printfarm/support/TestTopics.java) waits up to 30 seconds for end offsets from all five partitions. It retries incomplete metadata and Kafka `InvalidMetadataException` failures, including `UnknownTopicOrPartitionException`. A partition is empty when its earliest and latest offsets match. Deleting records can leave both offsets above zero. The fixture registers topics for cleanup before checking offsets, so a readiness failure also triggers deletion.

## Adding a scenario

Extend [FarmComponentTest](../component-tests/src/test/java/io/printfarm/FarmComponentTest.java). Keep one class per REST or SOAP operation under `rest` or `soap`. Put inbound Kafka scenarios in `queue`. The shared helpers live in [utils](../component-tests/src/test/java/io/printfarm/utils).

1. `//given` registers partner responses with `WiremockUtils` and inserts only the rows the scenario needs.
2. `//when` calls the operation through `FarmHttp` or publishes a record with `KafkaProbe`.
3. `//then` checks the response or downstream record, verifies partner calls, and inspects the relevant database state. Use bounded Awaitility conditions for asynchronous effects. A negative case can also assert zero writes and zero partner calls.

Examples include [order submission](../component-tests/src/test/java/io/printfarm/rest/SubmitOrderTest.java), [SOAP status lookup](../component-tests/src/test/java/io/printfarm/soap/GetOrderStatusTest.java) and [telemetry deduplication](../component-tests/src/test/java/io/printfarm/queue/PrinterTelemetryTest.java).

## Running with disposable local processes

When Docker is unavailable, start the same five dependencies locally and set `TEST_EXTERNAL_STACK=true`. The fixture still starts the packaged application and WireMock. It accepts only loopback endpoints in this mode. Use dedicated, disposable instances. Never point the suite at a working farm. Set the following environment variables in the test shell.

| Variables | Purpose |
| --- | --- |
| `TEST_DB_URL`, `TEST_DB_USER`, `TEST_DB_PASSWORD` | A PostgreSQL JDBC URL such as `jdbc:postgresql://127.0.0.1:5432/farm_test`, without query parameters. The user needs schema creation and migration privileges, including access to `btree_gist`. |
| `TEST_CASSANDRA_CONTACT_POINTS` | One host and port, e.g. `127.0.0.1:9042`, in `datacenter1`. The suite creates and drops keyspaces. |
| `TEST_KAFKA_BOOTSTRAP_SERVERS` | A local plaintext broker, e.g. `127.0.0.1:9092`, with topic creation and deletion enabled. |
| `TEST_VALKEY_HOST`, `TEST_VALKEY_PORT`, `TEST_VALKEY_PASSWORD` | An empty Valkey DB 0 with a password for the default user. |
| `TEST_VAULT_ADDR`, `TEST_VAULT_TOKEN` | A local HTTP dev Vault, e.g. `http://127.0.0.1:8200`, with KV v2 mounted at `secret`. The test path must be unused. |

Run the same Gradle commands. Stop these processes yourself when finished. Leave `TEST_EXTERNAL_STACK` unset for the default Testcontainers setup.

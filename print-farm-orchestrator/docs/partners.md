# Partner integrations

## Submit and track a SOAP order

The service accepts SOAP 1.1 messages at `/ws`. Spring-WS builds the WSDL for `SubmitPrintOrder` and
`GetOrderStatus` from [orders.xsd](../app/src/main/resources/wsdl/orders.xsd). Both REST and SOAP identify
an order by the pair `source` and `externalId`. Submitting the same purchase through both interfaces
returns the original order ID. Changing its details while reusing that pair causes a conflict.
Supply an offset or `Z` in `dueAt`. When security is enabled, use a bearer token with the `farm.plan` scope.

With the local application running, execute these commands from the repository root.

```bash
curl -fsS http://127.0.0.1:8080/ws/orders.wsdl
curl -sS -H 'Content-Type: text/xml; charset=UTF-8' \
  --data-binary @tools/partners/submit.xml http://127.0.0.1:8080/ws
```

Replace the sample UUID in `ORDER_ID` with the value of `id` in the SOAP response.

```bash
ORDER_ID=35790cd1-d518-48e7-8967-a2749102e981
sed "s/35790cd1-d518-48e7-8967-a2749102e981/$ORDER_ID/" tools/partners/status.xml | \
  curl -sS -H 'Content-Type: text/xml; charset=UTF-8' --data-binary @- http://127.0.0.1:8080/ws
```

Schema validation failures and order conflicts return a SOAP `Client` fault. Internal failures return a
`Server` fault. REST errors use the JSON fields `status`, `code`, `errorCode`, `message` and `timestamp`.
The [error catalog](../app/src/main/java/io/printfarm/model/enums/ErrorCode.java) defines each public
code and the corresponding HTTP status.

## Exercise real HTTP calls with the simulator

The local profile uses in-process equipment and warehouse implementations by default. To exercise
Feign and Spring-WS, use a disposable demo database and the loopback simulator. It requires Python 3.10+
and uses only the standard library.

1. In the first terminal, start PostgreSQL and the simulator.

   ```bash
   docker compose up -d --wait postgres
   python3 tools/partners/server.py --lose-first-response
   ```

2. In a second terminal, start one copy of the service with partner calls enabled.

   ```bash
   APP_PARTNERS_ENABLED=true \
   OCTOPRINT_URL=http://127.0.0.1:9091 \
   OCTOPRINT_API_KEY=demo-only \
   CATALOG_URL=http://127.0.0.1:9091 \
   WAREHOUSE_URL=http://127.0.0.1:9091/ws \
   ./gradlew :app:bootRun
   ```

3. In a third terminal, run the order workflow and inspect the simulator.

   ```bash
   python3 tools/demo.py
   curl -fsS http://127.0.0.1:9091/demo | python3 -m json.tool
   ```

The simulator commits the first reservation and delays its response for five seconds. The default
two-second read timeout makes the orchestrator check the same `attemptId` with a warehouse `STATUS`
request. Look for `Checking warehouse` in the application log. One 200 g reservation on a fresh
1,500 g spool leaves 1,300 g, even after the delayed response. The demo also submits a completion
event and repeats the inspection to verify that accepted parts are counted once.

| Simulator endpoint on port 9091 | Behavior |
| --- | --- |
| `GET /materials?code=PLA` | Supports PLA, PETG, ABS and TPU. Start with `--catalog-offline` to return HTTP 503. |
| `GET /printers/P1/api/job` | Returns the printer state and current file. Requires `X-Api-Key`. |
| `POST /printers/P1/api/files/local/bracket-12.gcode` | Selects and starts a prepared file. A busy printer returns HTTP 409. |
| `POST /ws` | Handles `RESERVE`, `STATUS`, `SETTLE` and `RELEASE` as defined in [warehouse.xsd](../app/src/main/resources/wsdl/warehouse.xsd). |
| `GET /demo` | Lists spool balances, reservations and active jobs. |
| `POST /demo/finish/P1` | Clears the simulator's active job. For a manual workflow, submit the [completion event](telemetry.md) separately. |

To test two 200 g reservations competing for the same spool, start with `--spool-grams 300`.
Restarting the simulator clears its in-memory state. Use fresh attempt IDs for each new run. The
`demo-only` key is specific to the local simulator.

## Configure the clients

The [printer](../app/src/main/resources/swagger/printer.yml) and
[catalog](../app/src/main/resources/swagger/catalog.yml) OpenAPI contracts define the endpoints,
parameters and DTOs for the two Feign clients. Regenerate them with
`./gradlew :app:generatePrinterApi :app:generateCatalogApi`. The outbound SOAP client uses
`WebServiceTemplate` and validates messages against the warehouse XSD.

Each system has its own section in [application.yml](../app/src/main/resources/application.yml).
The paths are `client.printer`, `client.catalog` and `client.warehouse`.

| Property | Default | Purpose |
| --- | --- | --- |
| `host` | `OCTOPRINT_URL`, `CATALOG_URL` or `WAREHOUSE_URL` | Base address. Include the full SOAP path for the warehouse. |
| `connect-timeout` | `1s` | Time to establish a connection. |
| `read-timeout` | `2s` | Time to wait for a response. |
| `retry.delay` | `200ms` for the printer and warehouse, `100ms` for the catalog | Delay between attempts. |
| `retry.max-attempt` | `3` | Total attempts including the first call. |
| `circuit-breaker.open-duration` | `10s` | Time before a recovery probe is allowed. |
| `max-concurrent-calls` | `12` | Maximum concurrent operations per system on one replica. |
| `availability-timeout` | `12s` under `client.printer` | Combined deadline for the parallel printer and material checks. |

Set `OCTOPRINT_URL` to a trusted gateway base address without the `/api` suffix. It should route
`/printers/{id}/api/...` to the matching OctoPrint instance. Printer IDs may contain 1–80 ASCII letters,
digits, hyphens and underscores. For a single instance, set `SINGLE_PRINTER_ID=P1` and use its direct
address. Only that printer is accepted and the client targets `/api/...`. Upload the G-code files named by
the profiles to the root of the instance's local storage first. Use a virtual printer and a dedicated
API key for testing.

The printer client sends `client.printer.api-key` in `X-Api-Key`. To enable HTTP Basic on the catalog
or warehouse client, configure both `login` and `password`. Test and production credentials come from
[Vault](vault.md). Warehouse mTLS uses `client.warehouse.mtls-enabled` and the `warehouse` SSL bundle.
See the [deployment guide](../deploy/README.md) for secret references and host configuration.

## Diagnose an outage

- A partner HTTP 4xx response other than 429 ends the call immediately. It does not open the circuit or
  enqueue a retry. For example, a forbidden catalog lookup returns `PARTNER_REJECTED` to the REST caller.
- HTTP 429, 5xx and transient transport failures trigger retries for operations that can safely repeat.
  Feign's own retries are disabled. The circuit breaker treats the entire retry cycle as one operation.
  Exhausting the budget opens the circuit for that system on the current replica.
- A failed operation produces one [outbox](outbox.md) record with its destination, operation, payload,
  idempotency key, response status when available, and attempt count. A request blocked by the open
  circuit records zero attempts. Network addresses and authorization headers stay in the client configuration.
- The worker can replay `PRINTER_JOB` and `MATERIAL_LOOKUP` using the current configuration. A failed
  replay updates the existing record. Recovering a lookup never launches a print.
- The warehouse must deduplicate changes by `attemptId` and operation. When an acknowledgement is lost,
  the client queries the reservation before retrying. After all attempts fail, check the warehouse state
  and repeat the same [operation](operations.md) on the same attempt. The outbox marks it `REVIEW`.
- A physical launch is sent once by default. If the result is uncertain, check the printer and call
  `POST /api/v1/attempts/{id}/reconcile`. Enable `PRINTER_IDEMPOTENT_START=true` only when the gateway
  deduplicates launches by `X-Attempt-Id`. This permits retries within one call. Any launch in the
  outbox still requires manual review.

Use `farm_partner_operations_total` for outcomes and `farm_partner_retries_total` for extra attempts.
The application logs a failed partner operation with `system`, `operation`, `statusCode`, `attempts`,
`reason` and `errorCode`.

## Correlate a failed request with parallel work

To reproduce an outage, start the simulator with `--catalog-offline` on a fresh run and repeat the workflow.
The launch fails with HTTP 503. In the **application log**, match `Partner request failed` for
`MATERIAL_LOOKUP` to `REST operation failed` using `mdc.traceId`. The first failed lookup has
`attempts=3`. A second lookup while the circuit is open has `attempts=0`.

[AsyncConfig](../app/src/main/java/io/printfarm/config/AsyncConfig.java) captures the OpenTelemetry
context, Micrometer context and MDC before each task is submitted. The worker restores its previous
context in `finally`. Log records keep `traceId` and `spanId` under `mdc`. The application does not add
trace identifiers to response bodies, partner requests or Kafka messages, including transport headers.
The [launch component tests](../component-tests/src/test/java/io/printfarm/rest/StartAttemptTest.java)
verify log correlation, HTTP calls and recovery through the outbox.

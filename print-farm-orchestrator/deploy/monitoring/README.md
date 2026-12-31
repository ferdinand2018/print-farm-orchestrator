# Local monitoring

Run the Java application on the host and start Prometheus, Alertmanager, Grafana, Loki, Alloy and Tempo with Compose. Start the database as described in the [project README](../../README.md).

## Start

Use an isolated workstation. Local authentication is disabled. Binding to all interfaces lets Prometheus reach the JVM through host.docker.internal. Restrict access to port 8080 to the host and Docker network.

```sh
mkdir -p deploy/monitoring/logs
docker compose -f deploy/monitoring/compose.yaml up -d
SERVER_ADDRESS=0.0.0.0 \
  LOGGING_FILE_NAME="$PWD/deploy/monitoring/logs/farm.log" \
  ./gradlew :app:bootRun
```

On a shared network keep the loopback binding and start grafana, loki and alloy with --no-deps. Read [Actuator metrics](http://127.0.0.1:8080/actuator/prometheus) on the host.

## Verify

1. Wait for print-farm to be UP in [Prometheus](http://127.0.0.1:9090/targets). The scrape interval is 15 seconds. Run the demo against simulators.
2. Check accepted orders, rejected parts and planning duration on the [Grafana dashboard](http://127.0.0.1:3000/d/print-farm-overview). Rate graphs need at least two samples. Comparing delays requires shadow-planning. Partner and Kafka panels require their respective integrations.
3. Search the [log dashboard](http://127.0.0.1:3000/d/print-farm-events) for an order ID or an English message. Expand a matching entry and copy mdc.traceId into the filter. In Loki, `{application="print-farm-orchestrator"} | json | mdc_traceId="<id>"` selects the same local operation. Each instrumented sub-operation can have a different mdc.spanId. Background messages without a span may have an empty mdc object. Alloy reads only deploy/monitoring/logs/*.log.
4. OTLP export is disabled by default. To examine spans separately in Tempo, set EXPORT_TRACES=true for the JVM and start the collector on http://localhost:4318/v1/traces. The client and Kafka propagators stay disabled. This diagnostic option exports local spans outside the log pipeline.
5. Stop the application for over a minute. The FarmApplicationUnavailable alert should appear in [Alertmanager](http://127.0.0.1:9093) after evaluation and grouping. It resolves when scraping resumes. External notifications are disabled.

Monitoring ports bind to loopback. Grafana allows anonymous read access. Run `docker compose -f deploy/monitoring/compose.yaml down` to stop the stack. Metrics and file positions use named volumes. Recreating Loki or Tempo containers removes their ephemeral data.

## Business metrics

[FarmMetrics](../../app/src/main/java/io/printfarm/metrics/FarmMetrics.java) records outcomes in the service and messaging layers. Keep per-request identifiers in logs to bound metric cardinality.

| Question | PromQL |
| --- | --- |
| How many orders arrived? | `sum(increase(farm_orders_total[15m]))` |
| How many parts were accepted or rejected? | `sum by (result) (increase(farm_parts_total[15m]))` |
| Which partner calls were retried? | `sum by (system, operation) (increase(farm_partner_retries_total[15m]))` |
| How often did flag evaluation fall back? | `sum by (flag, source) (rate(farm_flags_reads_total[5m]))` |
| Which commands need manual review? | `sum by (system, operation) (increase(farm_outbox_operations_total{outcome="REVIEW"}[15m]))` |
| Which controller methods returned errors? | `sum by (operation, status) (rate(farm_rest_responses_total{status=~"[45].."}[5m]))` |

The REST aspect counts calls reaching a controller method. Use http_server_requests_seconds_count for HTTP traffic including parsing and access failures. Reconcile actual balances and outstanding deliveries with the database.

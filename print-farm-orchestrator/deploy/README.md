# Kubernetes deployment

The chart creates a Deployment and a ClusterIP Service on port 8080. PostgreSQL, Cassandra, Valkey, Kafka, flagd, the OAuth issuer, partners and the optional OTLP collector run separately. Replace the example.org addresses and publish the application image to your registry before installing.

## Configuration

Spring Boot loads the base application.yml inside the JAR. Pass the shared values.yml and one cluster override to Helm in that order. Both flags are needed because Helm looks for values.yaml automatically. A ConfigMap supplies the selected profile file mounted in /app/config/. SPRING_CONFIG_ADDITIONAL_LOCATION and SPRING_PROFILES_ACTIVE let Spring apply these overrides on top of the packaged configuration.

Endpoints come from environment variables. External Secrets Operator reads a pinned Vault record. Kubernetes injects the resulting Secret fields into the application. Changing the profile or secret version triggers a rollout.

| Values file | Spring profile | Replicas | Vault KV v2 path |
| --- | --- | ---: | --- |
| values-dc1-test.yml | test | 2 | print-farm-orchestrator/test |
| values-dc2-test.yml | test | 2 | print-farm-orchestrator/test |
| values-dc1-prod.yml | prod | 3 | print-farm-orchestrator/prod |
| values-dc2-prod.yml | prod | 3 | print-farm-orchestrator/prod |

The values file does not select a Kubernetes context. DC1 and DC2 are independent examples. A shared farm requires an explicit equipment ownership model, a shared source of orders and a replication plan.

## Prerequisites

- Provision PostgreSQL and its btree_gist extension, create the Cassandra keyspace and allow migrations. Provision printer.events, printer.telemetry, printer.events.DLT, printer.telemetry.DLT and farm.orders. Each dead-letter topic needs at least as many partitions as its source.
- Install External Secrets Operator with the external-secrets.io/v1 API and a namespaced SecretStore. Both profiles pin version 1 initially. See the [Vault setup](../docs/vault.md) for fields and permissions.
- Production uses hostname verification for PostgreSQL, SASL_SSL for Kafka and TLS for Cassandra and Valkey. Configure JVM trust for their issuers. Swagger UI is disabled in production. The SOAP client uses the warehouse SSL bundle for mTLS. Mount client.p12 and trust.p12 through warehouseMtls.existingSecret and supply their passwords through Vault. The private key and its PKCS#12 container should use the same password.
- Use partners.singlePrinterId for a single printer instead of a router. Enable partners.idempotentStart only when the gateway enforces deduplication by X-Attempt-Id.

## Runtime flags

Both profiles use OpenFeature and the flagd address in values. Load [flags.example.json](flags.example.json) into a disposable test provider. The example permits dispatch. Set the default variant of pause-dispatch to pause before connecting hardware. Check connectivity and operator procedures first.

Change defaultVariant at the provider to switch algorithms or pause new starts. Enable shadow-planning to compare alternatives and switch scheduling-v2 from deadline to slack to change active planning. If the provider fails, each replica uses the last successful value until its TTL expires. On a cold start without a value and after expiry it uses the FeatureToggles default.

## Build and install

Use JDK 21 and Docker to build the image. Helm 3 is sufficient for chart checks. Run from the repository root.

```sh
./gradlew :app:bootJar
docker build -t print-farm-orchestrator:2.1.0 .
sh deploy/validate.sh
```

The script lints and renders all four releases with and without monitoring. It validates required secrets, record version consistency and profile paths. Set the context and image variables explicitly before installing.

```sh
chart=deploy/print-farm-orchestrator
target=dc1-test
helm template print-farm "$chart" -f "$chart/values.yml" -f "$chart/values-$target.yml"

helm upgrade --install print-farm "$chart" \
  --kube-context "${KUBE_CONTEXT:?}" --namespace print-farm \
  -f "$chart/values.yml" -f "$chart/values-$target.yml" \
  --set-string image.repository="${IMAGE_REPOSITORY:?}" \
  --set-string image.tag="${IMAGE_TAG:?}" \
  --atomic --timeout 10m
kubectl --context "$KUBE_CONTEXT" -n print-farm rollout status deployment/print-farm
kubectl --context "$KUBE_CONTEXT" -n print-farm port-forward service/print-farm 8080:8080
```

Check /actuator/health/readiness and /actuator/prometheus. Helm rollback restores Kubernetes resources only. **When upgrading from 2.0**, stop old writers before V4 drops the legacy outbox trace column. Drain old replicas and back up the database before switching versions. An older binary requires a compatible schema, including that column. Rehearse database recovery separately.

## Observability and CI

- Pod scrape annotations are enabled by default. For Prometheus Operator use monitoring.serviceMonitor and monitoring.rules with labels matching the operator selector. Route alerts for unavailable targets, HTTP failures, rejected events and open circuits through Alertmanager.
- Import print-farm-orchestrator/files/dashboard.json with a Prometheus data source. Enable monitoring.dashboard when a Grafana sidecar watches the grafana_dashboard=1 label. In shared Grafana install the dashboard once and select the cluster using its filter.
- Collect structured stdout logs with the cluster agent. Trace and span identifiers are nested under mdc. OTLP export is off by default. Optional local span export requires otel.exportEnabled and a base HTTP collector address in otel.endpoint without /v1/traces. The test profile samples all requests and production targets ten percent. Export does not switch on propagation to HTTP partners or Kafka.
- See the [local monitoring guide](monitoring/README.md) and the [CI workflow](../.github/workflows/ci.yml). The workflow builds and tests the repository. Deployment is a separate operator action.

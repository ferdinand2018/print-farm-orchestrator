# Farm credentials in Vault

In Kubernetes, External Secrets Operator (ESO) reads Vault and creates a Secret in the application namespace. The Deployment injects each field with `secretKeyRef`. Helm holds system addresses, field names, the store, the path and the requested version. The application receives no Vault token.

The chart uses **Vault KV v2, secret version 1**. KV v2 provides version history. The chart value `vault.version: "1"` pins reads to the first saved version even after other versions have been written.

| Setting | Test | Production |
| --- | --- | --- |
| KV mount | `secret` | `secret` |
| `vault.path` | `print-farm-orchestrator/test` | `print-farm-orchestrator/prod` |
| `vault.store` | `print-farm-test` | `print-farm-prod` |
| Read endpoint | `/v1/secret/data/print-farm-orchestrator/test?version=1` | `/v1/secret/data/print-farm-orchestrator/prod?version=1` |

DC1 and DC2 use the same relative paths. Each cluster can have a separate Vault instance and policy. ESO derives the `secret/data/` prefix from the SecretStore.

## Fields

Write the values for each environment together as a single document of strings. If warehouse mTLS is enabled, the two PKCS#12 files belong in the separate Kubernetes Secret named by `warehouseMtls.existingSecret`. Their passwords stay in Vault.

| Vault fields | Pod environment | Required for |
| --- | --- | --- |
| `db_login`, `db_password` | `POSTGRES_USER`, `POSTGRES_PASSWORD` | Both profiles |
| `cassandra_login`, `cassandra_password` | `CASSANDRA_USER`, `CASSANDRA_PASSWORD` | Both profiles |
| `valkey_login`, `valkey_password` | `VALKEY_USER`, `VALKEY_PASSWORD` | Both profiles |
| `octoprint_api_key` | `OCTOPRINT_API_KEY` | Both profiles |
| `catalog_login`, `catalog_password` | `CATALOG_LOGIN`, `CATALOG_PASSWORD` | Both profiles |
| `warehouse_login`, `warehouse_password` | `WAREHOUSE_LOGIN`, `WAREHOUSE_PASSWORD` | Both profiles |
| `kafka_login`, `kafka_password` | `KAFKA_LOGIN`, `KAFKA_PASSWORD` | Production SCRAM-SHA-512 |
| `warehouse_keystore_password` | `SPRING_SSL_BUNDLE_JKS_WAREHOUSE_KEYSTORE_PASSWORD` | Warehouse mTLS |
| `warehouse_truststore_password` | `SPRING_SSL_BUNDLE_JKS_WAREHOUSE_TRUSTSTORE_PASSWORD` | Warehouse mTLS |

Include both fields in each Basic Auth pair. If a test partner accepts unauthenticated requests, set both values to empty strings. In production, Kafka receives `username` and `password` separately through `spring.kafka.jaas.options`. This avoids interpolating quotes or backslashes into a JAAS string. The configuration assumes one Kafka identity and no separate JVM-level JAAS file.

## Preparing an environment

1. Enable KV v2 at `secret`, set up Vault Kubernetes auth and install ESO with the `external-secrets.io/v1` API.
2. Give the environment's Vault role read access to its data path. Use a separate production policy. The policy limits the path and the read request selects the version.
3. Bind the role to the intended ServiceAccount and namespace. Check the token audience, Kubernetes auth mount and trusted Vault CA.
4. Adapt the [test ServiceAccount and SecretStore](../deploy/vault/secret-store.example.yml) and apply both in the release namespace. For production, use the production names and role.
5. Save the initial document via the UI or CLI. The example uses a protected file outside the repository. The `-cas=0` condition prevents overwriting an existing record.
6. Check the SecretStore, install the [Helm chart](../deploy/README.md) and wait for the ExternalSecret to become ready. Missing fields or versions prevent ESO from assembling the required Secret. A new Pod waits for that Secret.

Example read policy for the test environment

```hcl
path "secret/data/print-farm-orchestrator/test" {
  capabilities = ["read"]
}
```

Create the record and check the test store

```bash
vault kv put -mount=secret -cas=0 print-farm-orchestrator/test @"${VAULT_INPUT_FILE:?}"
kubectl -n print-farm get secretstore print-farm-test
```

After installing release `print-farm` with the test profile and version 1

```bash
kubectl -n print-farm wait --for=condition=Ready externalsecret/print-farm-test-v1 --timeout=120s
```

## Rotation and testing

Write a complete new version, then change `vault.version` in the target cluster's values file. Both the Secret and ExternalSecret names include the selected version. New Pods wait for the corresponding Secret. Keep the old version available through the rollback window. Helm cannot recover a deleted or expired version.

The [field mapping template](../deploy/print-farm-orchestrator/templates/_vault.tpl) is shared by the ExternalSecret and Deployment. Run `sh deploy/validate.sh` to render the four cluster configurations.

The [component fixture](component-tests.md) writes two versions to a disposable Vault and reads version 1 over HTTP, as ESO would. Version 2 deliberately has a different printer key. The fixture injects credentials into the child JVM through its environment. This exercises the versioned read and client credentials without running Kubernetes or ESO.

See the [Vault KV v2 API](https://developer.hashicorp.com/vault/api-docs/secret/kv/kv-v2) and [ESO Vault provider](https://external-secrets.io/latest/provider/hashicorp-vault/).

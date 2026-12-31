{{- define "farm.env" -}}
{{- $p := .Values.postgres -}}
- name: SPRING_PROFILES_ACTIVE
  value: {{ .Values.profile | quote }}
- name: SPRING_CONFIG_ADDITIONAL_LOCATION
  value: file:/app/config/
- name: FARM_CLUSTER
  value: {{ .Values.cluster | quote }}
- name: POSTGRES_URL
  value: {{ printf "jdbc:postgresql://%s:%d/%s%s" $p.host (int $p.port) $p.database $p.parameters | quote }}
- name: KAFKA_BOOTSTRAP_SERVERS
  value: {{ .Values.kafka.bootstrapServers | quote }}
- name: CASSANDRA_CONTACT_POINTS
  value: {{ .Values.cassandra.contactPoints | quote }}
- name: CASSANDRA_LOCAL_DATACENTER
  value: {{ .Values.cassandra.localDatacenter | quote }}
- name: CASSANDRA_KEYSPACE
  value: {{ .Values.cassandra.keyspace | quote }}
- name: VALKEY_HOST
  value: {{ .Values.valkey.host | quote }}
- name: VALKEY_PORT
  value: {{ .Values.valkey.port | quote }}
- name: FLAGD_HOST
  value: {{ .Values.flagd.host | quote }}
- name: FLAGD_PORT
  value: {{ .Values.flagd.port | quote }}
- name: OCTOPRINT_URL
  value: {{ .Values.partners.octoprintUrl | quote }}
- name: SINGLE_PRINTER_ID
  value: {{ .Values.partners.singlePrinterId | quote }}
- name: PRINTER_IDEMPOTENT_START
  value: {{ .Values.partners.idempotentStart | quote }}
- name: CATALOG_URL
  value: {{ .Values.partners.catalogUrl | quote }}
- name: WAREHOUSE_URL
  value: {{ .Values.partners.warehouseUrl | quote }}
- name: APP_PARTNERS_MTLS_ENABLED
  value: {{ .Values.warehouseMtls.enabled | quote }}
{{- if .Values.warehouseMtls.enabled }}
{{- if not (hasPrefix "https://" .Values.partners.warehouseUrl) }}
{{- fail "warehouse mTLS requires an https:// endpoint" }}
{{- end }}
- name: SPRING_SSL_BUNDLE_JKS_WAREHOUSE_KEYSTORE_LOCATION
  value: file:/app/tls/client.p12
- name: SPRING_SSL_BUNDLE_JKS_WAREHOUSE_KEYSTORE_TYPE
  value: PKCS12
- name: SPRING_SSL_BUNDLE_JKS_WAREHOUSE_TRUSTSTORE_LOCATION
  value: file:/app/tls/trust.p12
- name: SPRING_SSL_BUNDLE_JKS_WAREHOUSE_TRUSTSTORE_TYPE
  value: PKCS12
{{- end }}
- name: OAUTH_ISSUER_URI
  value: {{ .Values.oauth.issuerUri | quote }}
- name: EXPORT_TRACES
  value: {{ .Values.otel.exportEnabled | quote }}
- name: OTEL_EXPORTER_OTLP_ENDPOINT
  value: {{ .Values.otel.endpoint | quote }}
- name: OTEL_RESOURCE_ATTRIBUTES
  value: {{ printf "deployment.environment.name=%s,k8s.cluster.name=%s" .Values.profile .Values.cluster | quote }}
{{- range $key, $_ := include "farm.secretKeys" . | fromYaml }}
- name: {{ $key }}
  valueFrom:
    secretKeyRef:
      name: {{ include "farm.secretName" $ | quote }}
      key: {{ $key }}
{{- end }}
{{- end -}}

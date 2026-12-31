{{- define "farm.secretName" -}}
{{ printf "%s-%s-v%s" (include "farm.name" .) .Values.profile .Values.vault.version }}
{{- end -}}

{{/* Map each environment variable to a field in the pinned KV version. */}}
{{- define "farm.secretKeys" -}}
POSTGRES_USER: db_login
POSTGRES_PASSWORD: db_password
CASSANDRA_USER: cassandra_login
CASSANDRA_PASSWORD: cassandra_password
VALKEY_USER: valkey_login
VALKEY_PASSWORD: valkey_password
OCTOPRINT_API_KEY: octoprint_api_key
CATALOG_LOGIN: catalog_login
CATALOG_PASSWORD: catalog_password
WAREHOUSE_LOGIN: warehouse_login
WAREHOUSE_PASSWORD: warehouse_password
{{- if eq .Values.profile "prod" }}
KAFKA_LOGIN: kafka_login
KAFKA_PASSWORD: kafka_password
{{- end }}
{{- if .Values.warehouseMtls.enabled }}
SPRING_SSL_BUNDLE_JKS_WAREHOUSE_KEYSTORE_PASSWORD: warehouse_keystore_password
SPRING_SSL_BUNDLE_JKS_WAREHOUSE_TRUSTSTORE_PASSWORD: warehouse_truststore_password
{{- end }}
{{- end -}}

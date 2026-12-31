{{- define "farm.name" -}}
{{- .Release.Name -}}
{{- end -}}

{{- define "farm.selector" -}}
app.kubernetes.io/name: {{ .Chart.Name | quote }}
app.kubernetes.io/instance: {{ .Release.Name | quote }}
{{- end -}}

{{- define "farm.labels" -}}
{{ include "farm.selector" . }}
app.kubernetes.io/managed-by: {{ .Release.Service | quote }}
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
helm.sh/chart: {{ printf "%s-%s" .Chart.Name .Chart.Version | quote }}
farm.cluster: {{ .Values.cluster | quote }}
farm.environment: {{ .Values.profile | quote }}
{{- end -}}

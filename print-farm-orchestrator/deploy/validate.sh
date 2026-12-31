#!/bin/sh
set -eu

chart="$(dirname "$0")/print-farm-orchestrator"
for target in dc1-test dc2-test dc1-prod dc2-prod; do
  echo "Helm $target"
  set -- -f "$chart/values.yml" -f "$chart/values-$target.yml"
  helm lint "$chart" --strict "$@"
  helm template print-farm "$chart" "$@" >/dev/null
  helm template print-farm "$chart" "$@" \
    --set monitoring.serviceMonitor=true,monitoring.rules=true,monitoring.dashboard=true >/dev/null
  # Every Vault field must use the same profile and version.
  rendered=$(helm template print-farm "$chart" "$@" --show-only templates/external-secret.yaml)
  count=$(printf '%s\n' "$rendered" | grep -c 'remoteRef:')
  version=$(printf '%s\n' "$rendered" | sed -n 's/^  name: print-farm-.*-v\([0-9][0-9]*\)$/\1/p')
  [ -n "$version" ] || exit 1
  pinned=$(printf '%s\n' "$rendered" | grep -c "version: \"$version\"$")
  correct=$(printf '%s\n' "$rendered" | grep -c "key: \"print-farm-orchestrator/${target#*-}\"$")
  [ "$count" -ge 11 ] && [ "$count" -eq "$pinned" ] && [ "$count" -eq "$correct" ] || exit 1
done

if helm template bad "$chart" -f "$chart/values.yml" --set vault.path=print-farm-orchestrator/prod >/dev/null 2>&1; then
  echo 'test profile accepted a prod Vault path' >&2
  exit 1
fi

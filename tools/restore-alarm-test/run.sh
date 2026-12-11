#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 || ! -f $1 ]]; then
  echo "Aufruf: bash tools/restore-alarm-test/run.sh <PrometheusRule-Datei>" >&2
  exit 2
fi

test_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
tmp_dir=$(mktemp -d)
trap 'rm -f "$tmp_dir/rules.yml" "$tmp_dir/test.yml"; rmdir "$tmp_dir"' EXIT

# PrometheusRule -> Prometheus-Regeldatei; dieselbe Umwandlung wie im Monitoring-Test.
if ! grep -qx 'spec:' "$1"; then
  echo "PrometheusRule-Datei ohne spec: am Zeilenanfang." >&2
  exit 2
fi
sed -n '/^spec:/,$p' "$1" | sed '1d; s/^  //' > "$tmp_dir/rules.yml"
cp "$test_dir/test.yml" "$tmp_dir/test.yml"

docker run --rm --network=none --pull=never \
  -v "$tmp_dir:/tests:ro" --entrypoint promtool \
  quay.io/prometheus/prometheus:v3.13.2 test rules /tests/test.yml

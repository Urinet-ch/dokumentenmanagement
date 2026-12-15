#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
source "$root/deploy/infomaniak/keycloak/test/keycloak-test-image.sh"
temp=$(mktemp -d)
trap 'rm -f -- "$temp/Dockerfile" "$temp/fehler"; rmdir -- "$temp"' EXIT

unset KEYCLOAK_TEST_IMAGE
digest=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
erwartet="quay.io/keycloak/keycloak:1.2.3-test@sha256:$digest"
printf 'FROM %s AS keycloak\nFROM example:test AS build\n' "$erwartet" > "$temp/Dockerfile"
[[ $(keycloak_test_image "$temp/Dockerfile") == "$erwartet" ]]

pruefe_abbruch() {
  if keycloak_test_image "$temp/Dockerfile" 2>"$temp/fehler"; then
    echo "Ungültige Image-Vorgabe wurde angenommen." >&2
    exit 1
  fi
  grep -q 'Keycloak-Test-Image:' "$temp/fehler"
}
printf 'FROM example:test AS build\n' > "$temp/Dockerfile"
pruefe_abbruch
printf 'FROM %s AS keycloak\nFROM %s AS keycloak\n' "$erwartet" "$erwartet" > "$temp/Dockerfile"
pruefe_abbruch
printf 'FROM quay.io/keycloak/keycloak:1.2.3 AS keycloak\n' > "$temp/Dockerfile"
pruefe_abbruch
rm -- "$temp/Dockerfile"
pruefe_abbruch
KEYCLOAK_TEST_IMAGE=example:override
[[ $(keycloak_test_image "$temp/Dockerfile") == "$KEYCLOAK_TEST_IMAGE" ]]
unset KEYCLOAK_TEST_IMAGE
keycloak_test_image "$root/deploy/infomaniak/keycloak/Dockerfile" >/dev/null

if grep -nE 'KEYCLOAK_TEST_IMAGE|(quay\.io/)?keycloak/keycloak:[[:alnum:]_.-]+' \
  "$root"/deploy/infomaniak/keycloak/test/*-keycloak-test.sh; then
  echo "Ein Echttest enthält ein fest eingetragenes Keycloak-Image." >&2
  exit 1
fi
for skript in "$root"/deploy/infomaniak/keycloak/test/*-keycloak-test.sh; do
  grep -q 'keycloak_test_image ' "$skript" || {
    echo "Ein Echttest verwendet die gemeinsame Image-Ableitung nicht: $skript" >&2
    exit 1
  }
done
echo "Keycloak-Test-Image: Ableitung und Übersteuerung geprüft."

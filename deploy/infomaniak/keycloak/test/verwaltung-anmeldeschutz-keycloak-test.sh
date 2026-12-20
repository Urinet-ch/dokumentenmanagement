#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
source "$root/deploy/infomaniak/keycloak/test/keycloak-test-image.sh"
image=$(keycloak_test_image "$root/deploy/infomaniak/keycloak/Dockerfile")
basis=${URINET_TEST_TMP:-${TMPDIR:-/tmp}}
mkdir -p "$basis"
temp=$(mktemp -d "${basis%/}/urinet-anmeldeschutz.XXXXXX")
server="urinet-anmeldeschutz-server-$$"
client="urinet-anmeldeschutz-client-$$"
jq_container="urinet-anmeldeschutz-jq-$$"
jq_image=${JQ_HILFS_IMAGE:-ghcr.io/jqlang/jq:1.7.1@sha256:096b83865ad59b5b02841f103f83f45c51318394331bf1995e187ea3be937432}
port=$(python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')
aufraeumen() {
  docker rm -f "$client" "$server" "$jq_container" >/dev/null 2>&1 || true
  rm -rf -- "$temp"
}
trap aufraeumen EXIT

docker create --name "$jq_container" "$jq_image" >/dev/null
docker cp "$jq_container:/jq" "$temp/jq"
docker rm "$jq_container" >/dev/null
chmod 755 "$temp/jq"
cp "$root/deploy/infomaniak/keycloak/"{vorlage-ausfuehren.sh,verwaltung-anmeldeschutz-vorlage.sh} "$temp/"
printf '%s\n' 'synthetisch-admin' > "$temp/admin"
chmod 755 "$temp"
chmod 644 "$temp/admin" "$temp/vorlage-ausfuehren.sh" "$temp/verwaltung-anmeldeschutz-vorlage.sh"
docker run -d --name "$server" -p "127.0.0.1:$port:8080" \
  -e KC_BOOTSTRAP_ADMIN_USERNAME=testadmin -e KC_BOOTSTRAP_ADMIN_PASSWORD=synthetisch-admin \
  "$image" start-dev >/dev/null
docker run -d --name "$client" --network "container:$server" --user 1000:1000 \
  --read-only --tmpfs /tmp --cap-drop ALL \
  -e KC_OPTS="-Duser.home=/tmp -XX:+UseSerialGC -Xmx96m -XX:TieredStopAtLevel=1 -Xss512k" \
  -e KC_SERVER=http://127.0.0.1:8080 -e KC_ADMIN_BENUTZER=testadmin -e KC_ADMIN_PASSWORT_DATEI=/arbeit/admin \
  -v "$temp:/arbeit:ro" -v "$temp/jq:/usr/local/bin/jq:ro" \
  --entrypoint /bin/bash "$image" -c 'while sleep 60; do :; done' >/dev/null
cat > "$temp/kcadm" <<'EOF'
#!/usr/bin/env bash
exec docker exec -i -e KC_CLI_PASSWORD "$TEST_KCADM_CONTAINER" /opt/keycloak/bin/kcadm.sh "$@"
EOF
chmod 700 "$temp/kcadm"
export TEST_KCADM_CONTAINER=$client KCADM="$temp/kcadm"
export KC_SERVER='http://127.0.0.1:8080'
vorlage() {
  docker exec "$client" bash /arbeit/vorlage-ausfuehren.sh /arbeit/verwaltung-anmeldeschutz-vorlage.sh "$@"
}
bereit=false
for _ in {1..60}; do
  if KC_CLI_PASSWORD=$(< "$temp/admin") "$KCADM" config credentials --server "$KC_SERVER" \
      --realm master --user testadmin >"$temp/start.log" 2>&1; then
    bereit=true
    break
  fi
  sleep 2
done
[[ $bereit == true ]] || { echo "Wegwerf-Keycloak nicht bereit." >&2; exit 1; }

"$KCADM" update realms/master -s bruteForceProtected=false >/dev/null
"$KCADM" create users -r master -s username=synthetisch -s enabled=true >/dev/null 2>&1
id=$("$KCADM" get users -r master -q username=synthetisch | jq -er '.[0].id')
"$KCADM" set-password -r master --userid "$id" --new-password synthetisch-passwort >/dev/null
token() {
  curl -sS -o "$temp/token.json" -w '%{http_code}' \
    -d client_id=admin-cli -d grant_type=password -d username=synthetisch \
    --data-urlencode "password=$1" "http://127.0.0.1:$port/realms/master/protocol/openid-connect/token"
}
[[ $(token synthetisch-passwort) == 200 ]] || { echo "Anmeldung vor dem Abgleich fehlgeschlagen." >&2; exit 1; }
"$KCADM" get realms/master > "$temp/vorher.json"
jq -e '.bruteForceProtected == false' "$temp/vorher.json" >/dev/null
status=0
vorlage --pruefen >"$temp/pruefen.log" 2>&1 || status=$?
[[ $status == 10 ]] || { echo "Prüflauf: Exit 10 erwartet." >&2; exit 1; }
vorlage >"$temp/ausgabe.log" 2>&1
if grep -Eq 'testadmin|synthetisch|127\.0\.0\.1' "$temp/ausgabe.log"; then
  echo "Unerwartete Ausgabe beim Aufruf." >&2
  exit 1
fi
"$KCADM" get realms/master > "$temp/nachher.json"
jq -e '.bruteForceProtected == true and .failureFactor == 5 and .maxFailureWaitSeconds == 900 and
  .waitIncrementSeconds == 60 and .permanentLockout == false' "$temp/nachher.json" >/dev/null
jq -S 'del(.bruteForceProtected,.failureFactor,.maxFailureWaitSeconds,.waitIncrementSeconds,.permanentLockout)' \
  "$temp/vorher.json" > "$temp/vorher-rest.json"
jq -S 'del(.bruteForceProtected,.failureFactor,.maxFailureWaitSeconds,.waitIncrementSeconds,.permanentLockout)' \
  "$temp/nachher.json" > "$temp/nachher-rest.json"
cmp "$temp/vorher-rest.json" "$temp/nachher-rest.json"
vorlage --pruefen >/dev/null
vorlage >/dev/null
[[ $(token synthetisch-passwort) == 200 ]] || { echo "Anmeldung nach dem Abgleich fehlgeschlagen." >&2; exit 1; }

for versuch in {1..5}; do
  [[ $(token synthetisch-falsch) == 400 ]] || { echo "Fehlanmeldung: HTTP 400 erwartet." >&2; exit 1; }
  if ((versuch < 5)); then sleep 2; fi
done
gesperrt=false
for _ in {1..20}; do
  "$KCADM" get "attack-detection/brute-force/users/$id" -r master > "$temp/sperre.json"
  if jq -e --argjson jetzt "$(date +%s)" \
      '.disabled == true and .numFailures == 5 and .failedLoginNotBefore > $jetzt' "$temp/sperre.json" >/dev/null; then
    gesperrt=true
    break
  fi
  sleep 1
done
[[ $gesperrt == true ]] || { echo "Vorübergehende Sperre nicht bestätigt." >&2; exit 1; }
[[ $(token synthetisch-passwort) != 200 ]] || { echo "Anmeldung trotz Sperre erfolgreich." >&2; exit 1; }
vorlage --zurueck >/dev/null
"$KCADM" get realms/master > "$temp/zurueck.json"
jq -e '.bruteForceProtected == false and .failureFactor == 5 and .maxFailureWaitSeconds == 900 and
  .waitIncrementSeconds == 60 and .permanentLockout == false' "$temp/zurueck.json" >/dev/null
jq -S 'del(.bruteForceProtected)' "$temp/nachher.json" > "$temp/nachher-rest.json"
jq -S 'del(.bruteForceProtected)' "$temp/zurueck.json" > "$temp/zurueck-rest.json"
cmp "$temp/nachher-rest.json" "$temp/zurueck-rest.json"
echo "Wegwerf-Keycloak: Abgleich, Anmeldung, vorübergehende Sperre und Rückweg erfolgreich geprüft."

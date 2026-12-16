#!/usr/bin/env bash
# Prüft die Vorlage SR-B2-01 gegen einen Wegwerf-Keycloak mit dem Realm-Export vor #1063.
set -euo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
source "$root/deploy/infomaniak/keycloak/test/keycloak-test-image.sh"
image=$(keycloak_test_image "$root/deploy/infomaniak/keycloak/Dockerfile")
basis=${URINET_TEST_TMP:-${TMPDIR:-/tmp}}
mkdir -p -- "$basis"
temp=$(mktemp -d "${basis%/}/urinet-srb201.XXXXXX")
server="urinet-srb201-server-$$"
client="urinet-srb201-client-$$"
aufraeumen() {
  local status=$?
  if (( status != 0 )) && [[ -s "$temp/kcadm-fehler" ]]; then
    echo "Synthetischer kcadm-Test: $(<"$temp/kcadm-aufruf")" >&2
    cat "$temp/kcadm-fehler" >&2
  fi
  docker rm -f "$client" "$server" >/dev/null 2>&1 || true
  rm -rf -- "$temp"
}
trap aufraeumen EXIT

docker run -d --name "$server" -p 127.0.0.1::8080 -e KC_BOOTSTRAP_ADMIN_USERNAME=testadmin \
  -e KC_BOOTSTRAP_ADMIN_PASSWORD=testadmin-nur-test "$image" start-dev >/dev/null
docker run -d --name "$client" --network "container:$server" --user 0:0 \
  -v "$temp:$temp" --entrypoint /bin/bash "$image" -c 'while sleep 60; do :; done' >/dev/null
cat > "$temp/kcadm" <<'EOF'
#!/usr/bin/env bash
printf '%s %s\n' "${1:-}" "${2:-}" > "$TEST_KCADM_AUFRUF"
docker exec -i "$TEST_KCADM_CONTAINER" /opt/keycloak/bin/kcadm.sh "$@" 2>"$TEST_KCADM_FEHLER"
EOF
chmod 700 "$temp/kcadm"
export TEST_KCADM_CONTAINER=$client
export TEST_KCADM_AUFRUF="$temp/kcadm-aufruf" TEST_KCADM_FEHLER="$temp/kcadm-fehler"
bereit=false
for ((versuch = 1; versuch <= 90; versuch++)); do
  if "$temp/kcadm" config credentials --server http://127.0.0.1:8080 --realm master \
      --user testadmin --password testadmin-nur-test >"$temp/anmeldung.log" 2>&1; then
    bereit=true
    break
  fi
  sleep 2
done
[[ $bereit == true ]] || { echo "Der synthetische Keycloak-Testserver wurde nicht bereit." >&2; exit 1; }

git -C "$root" show '4d05c4550^:deploy/keycloak/realm-export.json' |
  jq 'walk(if type == "string" then
      gsub("\\$\\{ARCHIV_BASIS_URL\\}"; "https://pwa.example.invalid") |
      gsub("\\$\\{ARCHIV_PASSKEY_RP_ID\\}"; "localhost") |
      gsub("\\$\\{GOOGLE_CLIENT_ID\\}"; "probe") |
      gsub("\\$\\{GOOGLE_CLIENT_SECRET\\}"; "probe")
    else . end)' > "$temp/realm.json"
"$temp/kcadm" create realms -f "$temp/realm.json" >/dev/null
k() { "$temp/kcadm" "$@" -r urinet-archiv; }
k create users -s username=probe -s enabled=true -s email=probe@example.invalid -s emailVerified=true \
  -s firstName=Pro -s lastName=Be -s 'attributes.mandant=["urinet"]' >/dev/null
k set-password --username probe --new-password 'Probe-nur-test-1' >/dev/null
cid=$(k get clients -q clientId=archiv-pwa --fields id | jq -er '.[0].id')
k update "clients/$cid" -s directAccessGrantsEnabled=true >/dev/null
"$temp/kcadm" update realms/urinet-archiv -s 'directGrantFlow=direct grant' >/dev/null
uid=$(k get users -q username=probe --fields id | jq -er '.[0].id')
k update "users/$uid" -s 'requiredActions=[]' >/dev/null
port=$(docker port "$server" 8080/tcp)
port=${port##*:}
token_url="http://127.0.0.1:$port/realms/urinet-archiv/protocol/openid-connect/token"
typ() {
  python3 -c 'import sys,json,base64; p=sys.stdin.read().strip().split("."); print(json.loads(base64.urlsafe_b64decode(p[1]+"="*(-len(p[1])%4))).get("typ",""))'
}
antwort=$(curl -fsS "$token_url" -d grant_type=password -d client_id=archiv-pwa -d username=probe \
  -d 'password=Probe-nur-test-1' -d 'scope=openid offline_access')
token=$(jq -er '.refresh_token' <<<"$antwort")
[[ $(typ <<<"$token") == Offline ]] || { echo "Vorbedingung für SR-B2-01 fehlt." >&2; exit 1; }

export KCADM="$temp/kcadm"
vorlage="$root/deploy/infomaniak/keycloak/sr-b2-01-nachruesten-vorlage.sh"
status=0
bash "$vorlage" --pruefen >"$temp/pruefen.log" || status=$?
[[ $status == 10 ]] || { echo "Prüflauf vorher: Exit $status statt 10." >&2; exit 1; }
bash "$vorlage" >/dev/null
bash "$vorlage" --pruefen >/dev/null
bash "$vorlage" | grep -q 'nichts zu tun'
antwort=$(curl -sS "$token_url" -d grant_type=refresh_token -d client_id=archiv-pwa -d "refresh_token=$token")
[[ $(jq -r '.error // ""' <<<"$antwort") == invalid_grant ]] || { echo "Widerruf nicht wirksam." >&2; exit 1; }
antwort=$(curl -sS "$token_url" -d grant_type=password -d client_id=archiv-pwa -d username=probe \
  -d 'password=Probe-nur-test-1' -d 'scope=openid offline_access')
if [[ $(jq -r '.error // ""' <<<"$antwort") == invalid_scope ]]; then
  echo "Scope-Anforderung abgelehnt."
else
  token=$(jq -er '.refresh_token' <<<"$antwort")
  [[ $(typ <<<"$token") != Offline ]] || { echo "Tokenprüfung fehlgeschlagen." >&2; exit 1; }
fi
echo "Wegwerf-Keycloak: Prüflauf, Nachrüstung, Wiederholung und Tokenprüfungen erfolgreich."

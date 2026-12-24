#!/usr/bin/env bash
# Echt-Test der Vorlage passkey-step-up-vorlage.sh gegen ein Wegwerf-Keycloak (Spec 01, Req 2.5, A14):
# Importiert den Realm-Export VOR dem Passkey-Step-up (Stand nach Aufgabe 24.1), zieht den Step-up per Vorlage nach und
# vergleicht den Browser-Flow, die Konfigurationen und den Client archiv-pwa mit dem aktuellen Export (als zweiter
# Realm importiert). Prüft Wiederholung und Fortsetzung nach einem Abbruch. Ausschliesslich synthetische Werte; eigene
# Container und ein eigenes Netz, die am Ende entfernt werden. Läuft nicht in der CI.
# Voraussetzungen: Docker, jq, git-Historie mit dem Commit vor dem Step-up; das jq-Hilfs-Image wird einmal geladen.
set -euo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
source "$root/deploy/infomaniak/keycloak/test/keycloak-test-image.sh"
server_image=$(keycloak_test_image "$root/deploy/infomaniak/keycloak/Dockerfile")
basis=${URINET_TEST_TMP:-${TMPDIR:-/tmp}}
mkdir -p -- "$basis"
temp=$(mktemp -d "${basis%/}/urinet-step-up.XXXXXX")
kennung=$$
netz="urinet-step-up-netz-$kennung"
server="urinet-step-up-server-$kennung"
client="urinet-step-up-client-$kennung"
client_image=${KEYCLOAK_CLIENT_IMAGE:-$server_image}
jq_image=${JQ_HILFS_IMAGE:-ghcr.io/jqlang/jq:1.7.1@sha256:096b83865ad59b5b02841f103f83f45c51318394331bf1995e187ea3be937432}
# Letzter Stand von main vor dem Passkey-Step-up (#1686).
vor_step_up=${PASSKEY_STAND_VOR_STEP_UP:-2667e65ffa7b109d96dfec113855cbcf72da09b9}
admin_passwort=$(python3 -c 'import secrets; print(secrets.token_urlsafe(18))')
aufraeumen() {
  local status=$?
  docker rm -f "$client" "$server" "urinet-step-up-jq-$kennung" >/dev/null 2>&1 || true
  docker network rm "$netz" >/dev/null 2>&1 || true
  rm -rf -- "$temp"
  exit "$status"
}
trap aufraeumen EXIT

mkdir -p "$temp/import" "$temp/arbeit"
git -C "$root" show "$vor_step_up:deploy/keycloak/realm-export.json" > "$temp/import/realm-export.json"
jq -e 'all(.authenticationFlows[]; .alias != "browser-passkey-step-up")' "$temp/import/realm-export.json" >/dev/null ||
  { echo "Der Stand vor dem Step-up enthält ihn schon." >&2; exit 1; }
# Der historische Stand erhält die aktuellen PWA-Adressen; dieser Test prüft den Step-up-Änderungssatz.
jq --slurpfile aktuell "$root/deploy/keycloak/realm-export.json" '
  ($aktuell[0].clients[] | select(.clientId == "archiv-pwa")) as $pwa
  | .clients |= map(if .clientId == "archiv-pwa" then
      .redirectUris = $pwa.redirectUris
      | .attributes["post.logout.redirect.uris"] = $pwa.attributes["post.logout.redirect.uris"]
    else . end)
' "$temp/import/realm-export.json" > "$temp/import/realm-export-synchronisiert.json"
mv "$temp/import/realm-export-synchronisiert.json" "$temp/import/realm-export.json"
# Soll: aktueller Export als zweiter Realm «soll» mit synthetischen Platzhalterwerten; verglichen werden Flows und archiv-pwa.
sed -e 's|${ARCHIV_BASIS_URL}|https://localhost|g' -e 's|${ARCHIV_PASSKEY_RP_ID}|localhost|g' \
  -e 's|${GOOGLE_CLIENT_ID}||g' -e 's|${GOOGLE_CLIENT_SECRET}||g' "$root/deploy/keycloak/realm-export.json" |
  jq '.realm = "soll" | del(.id)' > "$temp/arbeit/soll.json"
chmod -R a+rX "$temp/import"
cp "$root"/deploy/infomaniak/keycloak/{passkey-step-up-vorlage.sh,vorlage-ausfuehren.sh} "$temp/arbeit/"
chmod -R a+rX "$temp/arbeit"

docker create --name "urinet-step-up-jq-$kennung" "$jq_image" >/dev/null
docker cp "urinet-step-up-jq-$kennung:/jq" "$temp/jq"
docker rm -f "urinet-step-up-jq-$kennung" >/dev/null
chmod 755 "$temp/jq"

docker network create "$netz" >/dev/null
printf '%s\n' "$admin_passwort" > "$temp/admin-passwort"
chmod 644 "$temp/admin-passwort"
docker run -d --name "$server" --network "$netz" --network-alias kc --network-alias kc-intern \
  -e KC_BOOTSTRAP_ADMIN_USERNAME=archiv-admin -e "KC_BOOTSTRAP_ADMIN_PASSWORD=$admin_passwort" \
  -e KC_HTTP_ENABLED=true -e ARCHIV_BASIS_URL=https://localhost -e ARCHIV_PASSKEY_RP_ID=localhost \
  -e GOOGLE_CLIENT_ID= -e GOOGLE_CLIENT_SECRET= \
  -v "$temp/import:/opt/keycloak/data/import:ro" \
  "$server_image" start-dev --import-realm >/dev/null

docker run -d --name "$client" --network "$netz" --user 1000:1000 --read-only --tmpfs /tmp:size=32m \
  --cap-drop ALL --security-opt no-new-privileges --memory 768m \
  -e KC_OPTS="-Duser.home=/tmp -XX:+UseSerialGC -Xmx96m -XX:TieredStopAtLevel=1" -e KC_SERVER=http://kc:8080 \
  -v "$temp/jq:/usr/local/bin/jq:ro" -v "$temp/arbeit:/arbeit:ro" -v "$temp/admin-passwort:/run/secrets/keycloak_admin:ro" \
  --entrypoint bash "$client_image" -c 'while sleep 60; do :; done' >/dev/null

docker exec "$client" test -s /run/secrets/keycloak_admin ||
  { echo "Das Admin-Passwort ist im Wegwerf-Container leer oder nicht lesbar." >&2; exit 1; }
anmelden() {
  docker exec "$client" bash -c \
    'KC_CLI_PASSWORD=$(< /run/secrets/keycloak_admin) exec /opt/keycloak/bin/kcadm.sh config credentials --server http://kc:8080 --realm master --user archiv-admin' \
    >/dev/null 2>"$temp/anmeldung.log"
}
bereit=false
for _ in {1..60}; do
  if anmelden && docker exec "$client" /opt/keycloak/bin/kcadm.sh get realms/urinet-archiv --fields realm >/dev/null 2>&1; then
    bereit=true; break
  fi
  sleep 2
done
[[ $bereit == true ]] || { echo "Der Wegwerf-Keycloak wurde nicht bereit." >&2; tail -n 3 "$temp/anmeldung.log" >&2 || true; exit 1; }
kcadm() { docker exec "$client" /opt/keycloak/bin/kcadm.sh "$@"; }
kcadm create realms -f /arbeit/soll.json >/dev/null
vorlage() { docker exec "$client" bash /arbeit/vorlage-ausfuehren.sh /arbeit/passkey-step-up-vorlage.sh "$@"; }
erwarte() { # <Exit> <Text> <Befehl …>
  local soll=$1 text=$2 status=0
  shift 2
  "$@" > "$temp/lauf.log" 2>&1 || status=$?
  [[ $status == "$soll" ]] || { cat "$temp/lauf.log" >&2; echo "$text: erwartet Exit $soll, erhalten $status." >&2; exit 1; }
  echo "ok: $text"
}

# Form eines Browser-Flows samt Konfigurationen, unabhängig von IDs.
form() { # <Realm>
  kcadm get "authentication/flows/browser-totp-pflicht/executions" -r "$1" > "$temp/form-$1.json"
  local zeilen=() konfig id
  while IFS= read -r id; do
    if [[ -n $id ]]; then
      konfig=$(kcadm get "authentication/config/$id" -r "$1" | jq -c '{alias, config}')
    else
      konfig=null
    fi
    zeilen+=("$konfig")
  done < <(jq -r '.[] | .authenticationConfig // ""' "$temp/form-$1.json")
  jq -c --argjson k "$(printf '%s\n' "${zeilen[@]}" | jq -s .)" \
    '[to_entries[] | .value as $e | {level: $e.level, index: $e.index, priority: $e.priority, requirement: $e.requirement,
      provider: ($e.providerId // null), flow: (if $e.authenticationFlow then $e.displayName else null end),
      description: ($e.description // null), konfig: $k[.key]}]' "$temp/form-$1.json"
}
client_soll() { # <Realm>
  kcadm get clients -r "$1" -q clientId=archiv-pwa | jq -c '.[0] | {acr: .attributes["acr.loa.map"],
    pkce: .attributes["pkce.code.challenge.method"], scopes: (.defaultClientScopes | sort),
    optional: (.optionalClientScopes | sort), redirects: (.redirectUris | sort), standard: .standardFlowEnabled}'
}

# 1. Alter Realm: --pruefen meldet Abweichungen und ändert nichts
vorher=$(form urinet-archiv)
erwarte 10 "--pruefen vor der Einrichtung" vorlage --pruefen
grep -q '^Abweichung: Browser-Flow' "$temp/lauf.log"
[[ $(form urinet-archiv) == "$vorher" ]] || { echo "--pruefen hat den Flow verändert." >&2; exit 1; }
erwarte 2 "Aufruffehler" vorlage --unbekannt

# 2. Ein eigener Mapper auf den Claim acr (hier im Standard-Scope profile von archiv-pwa) führt zum Abbruch ohne Änderung
profil=$(kcadm get client-scopes -r urinet-archiv | jq -r '.[] | select(.name == "profile") | .id')
kcadm create "client-scopes/$profil/protocol-mappers/models" -r urinet-archiv -s name=fremder-acr \
  -s protocol=openid-connect -s protocolMapper=oidc-hardcoded-claim-mapper \
  -s 'config."claim.name"=acr' -s 'config."claim.value"=2' -s 'config."access.token.claim"=true' >/dev/null
erwarte 1 "fremder acr-Mapper (--pruefen)" vorlage --pruefen
grep -q 'Scope profile/fremder-acr' "$temp/lauf.log"
erwarte 1 "fremder acr-Mapper (Einrichtung)" vorlage
[[ $(form urinet-archiv) == "$vorher" ]] || { echo "Trotz fremdem Mapper wurde der Flow verändert." >&2; exit 1; }
mapper=$(kcadm get "client-scopes/$profil/protocol-mappers/models" -r urinet-archiv | jq -r '.[] | select(.name == "fremder-acr") | .id')
kcadm delete "client-scopes/$profil/protocol-mappers/models/$mapper" -r urinet-archiv

# 3. Abbruch nach dem Aufbau simulieren: ein unvollständiger, ungebundener Hilfsflow wird verworfen
kcadm create authentication/flows -r urinet-archiv -s alias=browser-totp-pflicht-neu -s providerId=basic-flow \
  -s topLevel=true -s builtIn=false >/dev/null
kcadm create authentication/flows/browser-totp-pflicht-neu/executions/flow -r urinet-archiv \
  -s alias=browser-passkey-step-up -s type=basic-flow >/dev/null
erwarte 0 "Einrichtung (mit verworfenem Hilfsflow)" vorlage
grep -q 'eingerichtet und nachgeprüft' "$temp/lauf.log"
grep -q 'unvollständigen, ungebundenen Hilfsflow' "$temp/lauf.log"

# 4. Zustand wie im aktuellen Export
[[ $(kcadm get realms/urinet-archiv --fields browserFlow | jq -r .browserFlow) == browser-totp-pflicht ]]
ist=$(form urinet-archiv)
soll=$(form soll)
if [[ $ist != "$soll" ]]; then
  diff <(jq . <<<"$ist") <(jq . <<<"$soll") >&2 || true
  echo "Der nachgerüstete Browser-Flow weicht vom Export ab." >&2
  exit 1
fi
[[ $(client_soll urinet-archiv) == "$(client_soll soll)" ]] || { echo "archiv-pwa weicht vom Export ab." >&2; exit 1; }
kcadm get authentication/flows -r urinet-archiv | jq -e 'all(.[]; (.alias | endswith("-neu")) | not)' >/dev/null
echo "ok: Browser-Flow, Konfigurationen und archiv-pwa wie im Export"

# 5. Wiederholung ändert nichts
erwarte 0 "--pruefen nach der Einrichtung" vorlage --pruefen
erwarte 0 "Wiederholung" vorlage
! grep -q '^Angepasst: ' "$temp/lauf.log"

# 6. Fortsetzung nach einem Abbruch zwischen Bindung und Umbenennung
kcadm update realms/urinet-archiv -s browserFlow=direct-grant-totp-pflicht >/dev/null
erwarte 1 "unerwarteter browserFlow" vorlage --pruefen
kcadm update realms/urinet-archiv -s browserFlow=browser-totp-pflicht >/dev/null
id=$(kcadm get authentication/flows -r urinet-archiv | jq -r '.[] | select(.alias == "browser-totp-pflicht") | .id')
kcadm get "authentication/flows/$id" -r urinet-archiv |
  jq '{alias: "browser-totp-pflicht-neu", description, providerId, topLevel, builtIn}' > "$temp/arbeit/umbenennen.json"
chmod a+r "$temp/arbeit/umbenennen.json"
kcadm update "authentication/flows/$id" -r urinet-archiv -f /arbeit/umbenennen.json >/dev/null
erwarte 10 "--pruefen mit gebundenem Hilfsflow" vorlage --pruefen
erwarte 0 "Fortsetzung" vorlage
[[ $(form urinet-archiv) == "$soll" ]] || { echo "Nach der Fortsetzung weicht der Flow ab." >&2; exit 1; }
echo "Alle Prüfungen bestanden."

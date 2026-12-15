#!/usr/bin/env bash
set -euo pipefail

repo=$(cd "$(dirname "$0")/../../../.." && pwd)
vorlage="$repo/deploy/infomaniak/keycloak/realm-abgleich-vorlage.sh"
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT

jq '.smtpServer = {host:"smtp.example.invalid",from:"person@example.invalid",auth:"true",password:"test-geheim"} |
  .requiredActions |= map(if .alias == "webauthn-register-passwordless" then .defaultAction = true else . end)' \
  "$repo/deploy/keycloak/realm-export.json" > "$temp/soll.json"

cat > "$temp/kcadm" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >> "$AUFRUFE"
[[ $1 == get ]] || { echo "Schreibender Aufruf" >&2; exit 1; }
[[ ${ZUSTAND:-gleich} != unerreichbar ]] || { echo "test-geheim smtp.example.invalid" >&2; exit 1; }
case $2 in
  realms/*)
    jq 'del(.clients,.roles,.components,.requiredActions,.authenticationFlows) |
      if env.ZUSTAND == "realm" then .registrationAllowed = true
      elif env.ZUSTAND == "smtp" then .smtpServer.auth = "false"
      elif env.ZUSTAND == "smtp-leer" then .smtpServer.host = "" | .smtpServer.from = ""
      elif env.ZUSTAND == "otp" then .otpPolicyPeriod = 60
      elif env.ZUSTAND == "passkey" then .webAuthnPolicyPasswordlessUserVerificationRequirement = "preferred"
      elif env.ZUSTAND == "flow-bindung" then .browserFlow = "browser"
      else . end' "$SOLL" ;;
  events/config)
    if [[ ${ZUSTAND:-gleich} == falsches-format ]]; then echo '[]'; exit 0; fi
    jq '{eventsEnabled,enabledEventTypes} |
      if env.ZUSTAND == "ereignisse" then .enabledEventTypes = ["ANDERS"] else . end' "$SOLL" ;;
  clients)
    jq '[.clients[] | select(.clientId == "archiv-pwa" or .clientId == "archiv-verwaltung") |
      .id = .clientId |
      .redirectUris = ((.redirectUris // []) | map(gsub("\\$\\{ARCHIV_BASIS_URL\\}"; env.ARCHIV_BASIS_URL))) |
      .webOrigins = ((.webOrigins // []) | map(gsub("\\$\\{ARCHIV_BASIS_URL\\}"; env.ARCHIV_BASIS_URL))) |
      if env.ZUSTAND == "url" and .clientId == "archiv-pwa" then .redirectUris = ["https://anders.example.invalid/*"]
      elif env.ZUSTAND == "client" and .clientId == "archiv-verwaltung" then .fullScopeAllowed = true
      elif env.ZUSTAND == "fehlend" and .clientId == "archiv-verwaltung" then empty
      else . end]' "$SOLL" ;;
  clients/*/scope-mappings/realm)
    client=${2#clients/}
    client=${client%%/*}
    jq --arg client "$client" '
      [.scopeMappings[] | select(.client == $client) | .roles[]] as $names |
      [.roles.realm[] | select(.name as $name | $names | index($name)) |
        {name}] |
      if env.ZUSTAND == "rollen-zuordnung" and $client == "archiv-pwa" then map(select(.name != "inhaber")) else . end
    ' "$SOLL" ;;
  clients/*/protocol-mappers/models)
    jq '
      [.clients[] | select(.clientId == "archiv-pwa") | .protocolMappers[]] |
      if env.ZUSTAND == "mandant-mapper" then
        map(if .name == "mandant" then .config["access.token.claim"] = "false" else . end)
      else . end' "$SOLL" ;;
  authentication/required-actions)
    jq '.requiredActions | if env.ZUSTAND == "aktion" then map(if .alias == "VERIFY_EMAIL" then .enabled = false else . end) else . end' "$SOLL" ;;
  users/profile)
    if [[ ${ZUSTAND:-gleich} == ungueltig ]]; then echo 'keine JSON-Antwort'; exit 0; fi
    jq '.components["org.keycloak.userprofile.UserProfileProvider"][0].config["kc.user.profile.config"][0] | fromjson |
      if env.ZUSTAND == "profil" then .attributes |= map(if .name == "mandant" then .validations = {} else . end)
      elif env.ZUSTAND == "mandant-mehrwertig" then .attributes |= map(if .name == "mandant" then .multivalued = true else . end)
      else . end' "$SOLL" ;;
  roles)
    jq '.roles.realm | if env.ZUSTAND == "rolle" then map(select(.name != "mitarbeiter")) else . end' "$SOLL" ;;
  authentication/flows)
    jq '.authenticationFlows | if env.ZUSTAND == "flow" then .[:-1] else . end' "$SOLL" ;;
  *) exit 1 ;;
esac
STUB
chmod +x "$temp/kcadm"

lauf() {
  local zustand=$1
  shift
  local basis_url="https://synthetisch.example.invalid"
  if [[ ${1:-} == --basis-url ]]; then
    (($# >= 2)) || { echo "Testaufruf ohne Basisadresse." >&2; exit 1; }
    basis_url=$2
    shift 2
  fi
  : > "$temp/aufrufe"
  status=0
  ZUSTAND=$zustand SOLL="$temp/soll.json" AUFRUFE="$temp/aufrufe" KCADM="$temp/kcadm" \
    ARCHIV_BASIS_URL="$basis_url" TMPDIR="$temp" \
    bash "$vorlage" --soll "$temp/soll.json" "$@" > "$temp/ausgabe" 2>&1 || status=$?
}
erwarte() {
  [[ $status == "$1" ]] || { cat "$temp/ausgabe" "$temp/aufrufe" >&2; echo "Test $2: Exit $status statt $1." >&2; exit 1; }
}
lauf gleich
erwarte 0 gleich
grep -q 'Client archiv-pwa redirectUris | gleich | Soll: 1 | Ist: 1' "$temp/ausgabe"
grep -q 'Profil mandant Pflicht für admin | gleich | Soll: true | Ist: true' "$temp/ausgabe"
grep -q 'SMTP auth gesetzt | gleich | Soll: true | Ist: true' "$temp/ausgabe"
grep -q 'Required Action webauthn-register-passwordless defaultAction | gleich | Soll: true | Ist: true' "$temp/ausgabe"
[[ $(head -n 1 "$temp/ausgabe") == 'Client archiv-pwa vorhanden | gleich | Soll: true | Ist: true' ]]
[[ $(tail -n 1 "$temp/ausgabe") == 'Authentifizierungsflows (eigene Aliasse) | gleich | Soll: '* ]]
if grep -q 'abweichend' "$temp/ausgabe"; then exit 1; fi

for zustand in realm smtp smtp-leer ereignisse url client fehlend aktion profil rolle flow otp passkey \
  flow-bindung mandant-mehrwertig mandant-mapper rollen-zuordnung; do
  lauf "$zustand"
  erwarte 1 "$zustand"
  grep -q ' | abweichend | ' "$temp/ausgabe"
  if [[ $zustand == url ]]; then
    grep -q 'redirectUris | abweichend | Soll: 1 | Ist: 1' "$temp/ausgabe"
  fi
  for verboten in test-geheim example.invalid person@ smtp.example; do
    ! grep -qi "$verboten" "$temp/ausgabe" || { echo "Vertraulicher Wert in der Ausgabe." >&2; exit 1; }
  done
  if [[ $zustand == smtp-leer ]]; then
    grep -q 'SMTP host gesetzt | abweichend | Soll: true | Ist: false' "$temp/ausgabe"
    grep -q 'SMTP from gesetzt | abweichend | Soll: true | Ist: false' "$temp/ausgabe"
  fi
  if [[ $zustand == otp ]]; then
    grep -q 'Realm otpPolicyPeriod | abweichend' "$temp/ausgabe"
  fi
  if [[ $zustand == passkey ]]; then
    grep -q 'Realm webAuthnPolicyPasswordlessUserVerificationRequirement | abweichend' "$temp/ausgabe"
  fi
  if [[ $zustand == flow-bindung ]]; then
    grep -q 'Realm browserFlow | abweichend' "$temp/ausgabe"
  fi
  if [[ $zustand == mandant-mehrwertig ]]; then
    grep -q 'Profil mandant Einzelwert | abweichend | Soll: true | Ist: false' "$temp/ausgabe"
  fi
  if [[ $zustand == mandant-mapper ]]; then
    grep -q 'Client archiv-pwa Mandant-Tokenabbildung | abweichend' "$temp/ausgabe"
  fi
  if [[ $zustand == rollen-zuordnung ]]; then
    grep -q 'Client archiv-pwa Archiv-Rollen | abweichend' "$temp/ausgabe"
  fi
  if grep -v '^get ' "$temp/aufrufe"; then exit 1; fi
done
lauf gleich --basis-url ""
erwarte 3 "fehlende ARCHIV_BASIS_URL"
grep -q 'ARCHIV_BASIS_URL fehlt' "$temp/ausgabe"
[[ ! -s $temp/aufrufe ]]
printf '{ungültige Soll-Datei' > "$temp/ungueltig.json"
: > "$temp/aufrufe"
status=0
ZUSTAND=gleich SOLL="$temp/soll.json" AUFRUFE="$temp/aufrufe" KCADM="$temp/kcadm" \
  ARCHIV_BASIS_URL="https://synthetisch.example.invalid" TMPDIR="$temp" \
  bash "$vorlage" --soll "$temp/ungueltig.json" > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 3 ]] || { echo "Ungültige Soll-Datei: Exit $status statt 3." >&2; exit 1; }
grep -q 'Realm-Datei ungültig' "$temp/ausgabe"
[[ ! -s $temp/aufrufe ]]
lauf ungueltig
erwarte 3 ungueltig
grep -q 'nicht auswertbar' "$temp/ausgabe"
lauf falsches-format
erwarte 3 falsches-format
grep -q 'nicht auswertbar' "$temp/ausgabe"
lauf unerreichbar
erwarte 3 unerreichbar
grep -q 'Keycloak-Abfrage fehlgeschlagen' "$temp/ausgabe"
for verboten in test-geheim example.invalid person@ smtp.example; do
  ! grep -qi "$verboten" "$temp/ausgabe" || { echo "Vertraulicher Wert in der Ausgabe." >&2; exit 1; }
done
lauf gleich --unbekannt
erwarte 2 aufruf
[[ ! -s $temp/aufrufe ]]
lauf gleich --soll
erwarte 2 fehlender-pfad
[[ ! -s $temp/aufrufe ]]
lauf gleich --soll ""
erwarte 2 leerer-pfad
[[ ! -s $temp/aufrufe ]]
lauf gleich --soll "$temp/nicht-vorhanden.json"
erwarte 3 fehlende-datei
grep -q 'Realm-Datei nicht lesbar' "$temp/ausgabe"
[[ ! -s $temp/aufrufe ]]
lauf gleich
if grep -v '^get ' "$temp/aufrufe"; then exit 1; fi
for verboten in test-geheim example.invalid person@ smtp.example; do
  ! grep -qi "$verboten" "$temp/ausgabe" || { echo "Vertraulicher Wert in der Ausgabe." >&2; exit 1; }
done
[[ -z $(find "$temp" -maxdepth 1 -name 'realm-abgleich.*') ]]
echo "Realm-Abgleich mit kcadm-Stub geprüft."

#!/usr/bin/env bash
set -euo pipefail

repo=$(cd "$(dirname "$0")/../../../.." && pwd)
vorlage="$repo/deploy/infomaniak/keycloak/realm-abgleich-vorlage.sh"
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT

jq '.smtpServer = {host:"smtp.example.invalid",from:"person@example.invalid",auth:"true",password:"test-geheim"}' \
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
      else . end' "$SOLL" ;;
  events/config)
    jq '{eventsEnabled,enabledEventTypes} |
      if env.ZUSTAND == "ereignisse" then .enabledEventTypes = ["ANDERS"] else . end' "$SOLL" ;;
  clients)
    jq '[.clients[] | select(.clientId == "archiv-pwa" or .clientId == "archiv-verwaltung") |
      .redirectUris = ((.redirectUris // []) | map(gsub("\\$\\{ARCHIV_BASIS_URL\\}"; env.ARCHIV_BASIS_URL))) |
      .webOrigins = ((.webOrigins // []) | map(gsub("\\$\\{ARCHIV_BASIS_URL\\}"; env.ARCHIV_BASIS_URL))) |
      if env.ZUSTAND == "url" and .clientId == "archiv-pwa" then .redirectUris = ["https://anders.example.invalid/*"]
      elif env.ZUSTAND == "client" and .clientId == "archiv-verwaltung" then .fullScopeAllowed = true
      elif env.ZUSTAND == "fehlend" and .clientId == "archiv-verwaltung" then empty
      else . end]' "$SOLL" ;;
  authentication/required-actions)
    jq '.requiredActions | if env.ZUSTAND == "aktion" then map(if .alias == "VERIFY_EMAIL" then .enabled = false else . end) else . end' "$SOLL" ;;
  users/profile)
    if [[ ${ZUSTAND:-gleich} == ungueltig ]]; then echo 'keine JSON-Antwort'; exit 0; fi
    jq '.components["org.keycloak.userprofile.UserProfileProvider"][0].config["kc.user.profile.config"][0] | fromjson |
      if env.ZUSTAND == "profil" then .attributes |= map(if .name == "mandant" then .validations = {} else . end) else . end' "$SOLL" ;;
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
  : > "$temp/aufrufe"
  status=0
  ZUSTAND=$zustand SOLL="$temp/soll.json" AUFRUFE="$temp/aufrufe" KCADM="$temp/kcadm" \
    ARCHIV_BASIS_URL="https://synthetisch.example.invalid" TMPDIR="$temp" \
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
if grep -q 'abweichend' "$temp/ausgabe"; then exit 1; fi

for zustand in realm smtp ereignisse url client fehlend aktion profil rolle flow; do
  lauf "$zustand"
  erwarte 1 "$zustand"
  grep -q ' | abweichend | ' "$temp/ausgabe"
  if [[ $zustand == url ]]; then
    grep -q 'redirectUris | abweichend | Soll: 1 | Ist: 1' "$temp/ausgabe"
  fi
  for verboten in test-geheim example.invalid person@ smtp.example; do
    ! grep -qi "$verboten" "$temp/ausgabe" || { echo "Vertraulicher Wert in der Ausgabe." >&2; exit 1; }
  done
  if grep -v '^get ' "$temp/aufrufe"; then exit 1; fi
done
lauf ungueltig
erwarte 1 ungueltig
grep -q 'nicht auswertbar' "$temp/ausgabe"
lauf unerreichbar
erwarte 1 unerreichbar
grep -q 'Keycloak-Abfrage fehlgeschlagen' "$temp/ausgabe"
for verboten in test-geheim example.invalid person@ smtp.example; do
  ! grep -qi "$verboten" "$temp/ausgabe" || { echo "Vertraulicher Wert in der Ausgabe." >&2; exit 1; }
done
lauf gleich --unbekannt
erwarte 2 aufruf
[[ ! -s $temp/aufrufe ]]
lauf gleich
if grep -v '^get ' "$temp/aufrufe"; then exit 1; fi
for verboten in test-geheim example.invalid person@ smtp.example; do
  ! grep -qi "$verboten" "$temp/ausgabe" || { echo "Vertraulicher Wert in der Ausgabe." >&2; exit 1; }
done
[[ -z $(find "$temp" -maxdepth 1 -name 'realm-abgleich.*') ]]
echo "Realm-Abgleich mit kcadm-Stub geprüft."

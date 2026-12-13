#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../../../.." && pwd)
temp=$(mktemp -d "${TMPDIR:-/tmp}/full-scope-test.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT
vorlage="$root/deploy/infomaniak/keycloak/full-scope-abschalten-vorlage.sh"
cat > "$temp/kcadm" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >> "$AUFRUFE"
if [[ -n ${FEHLER_BEI:-} && "$1 $2" == "$FEHLER_BEI" ]]; then exit 1; fi
case "$1 $2" in
  'get clients')
    case "$*" in
      *clientId=archiv-pwa*) echo '[{"clientId":"archiv-pwa","id":"pwa"}]' ;;
      *clientId=archiv-verwaltung*) echo '[{"clientId":"archiv-verwaltung","id":"verwaltung"}]' ;;
      *clientId=realm-management*) echo '[{"clientId":"realm-management","id":"management"}]' ;;
      *) exit 1 ;;
    esac ;;
  'get clients/pwa') echo '{"id":"pwa","clientId":"archiv-pwa","fullScopeAllowed":true}' ;;
  'get clients/verwaltung') echo '{"id":"verwaltung","clientId":"archiv-verwaltung","fullScopeAllowed":true}' ;;
  'get clients/pwa/scope-mappings'|'get clients/verwaltung/scope-mappings') echo '{"realmMappings":[]}' ;;
  'get clients/pwa/scope-mappings/realm'|'get clients/verwaltung/scope-mappings/realm'|'get clients/verwaltung/scope-mappings/clients/management') echo '[]' ;;
  'get roles/'*) name=${2#roles/}; jq -n --arg name "$name" '{id:$name,name:$name}' ;;
  'get clients/management/roles/'*) name=${2##*/}; jq -n --arg name "$name" '{id:$name,name:$name}' ;;
  'create '*) [[ -s $SNAPSHOT ]] || exit 1 ;;
  'update '*) [[ -s $SNAPSHOT ]] || exit 1 ;;
  *) echo "Unerwarteter Aufruf: $*" >&2; exit 1 ;;
esac
EOF
chmod 700 "$temp/kcadm"
export KCADM="$temp/kcadm" AUFRUFE="$temp/aufrufe" SNAPSHOT="$temp/snapshot.json"
: > "$AUFRUFE"
bash "$vorlage" --snapshot "$SNAPSHOT" >/dev/null
[[ ! -s $AUFRUFE && ! -e $SNAPSHOT ]]

printf 'NEIN\n' | bash "$vorlage" --snapshot "$SNAPSHOT" --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
jq -e '.clients["archiv-pwa"].scopeMappings and .clients["archiv-verwaltung"].scopeMappings' "$SNAPSHOT" >/dev/null
rechte=$(stat -f '%Lp' "$SNAPSHOT" 2>/dev/null) || rechte=$(stat -c '%a' "$SNAPSHOT")
[[ $rechte == 600 ]]
[[ $(grep -c '^create ' "$AUFRUFE") == 17 ]]
for rolle in inhaber mitarbeiter treuhaender geschaeftsstelle default-roles-urinet-archiv uma_authorization offline_access; do
  [[ $(grep -Fc "get roles/$rolle " "$AUFRUFE") == 2 ]]
done
for rolle in query-users view-users manage-users; do
  [[ $(grep -Fc "get clients/management/roles/$rolle " "$AUFRUFE") == 1 ]]
done
if grep -q '^update ' "$AUFRUFE"; then echo "Unerwartete Abschaltung." >&2; exit 1; fi
cp "$SNAPSHOT" "$temp/erster-snapshot"
bash "$vorlage" --snapshot "$SNAPSHOT" --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
cmp "$SNAPSHOT" "$temp/erster-snapshot"

export SNAPSHOT="$temp/fehler.json"
: > "$AUFRUFE"
printf 'ABSCHALTEN\n' | FEHLER_BEI='create clients/pwa/scope-mappings/realm' \
  bash "$vorlage" --snapshot "$SNAPSHOT" --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
[[ -s $SNAPSHOT ]]
if grep -q '^update ' "$AUFRUFE"; then echo "Abschaltung trotz Fehler." >&2; exit 1; fi

export SNAPSHOT="$temp/zweiter.json"
: > "$AUFRUFE"
printf 'ABSCHALTEN\n' | bash "$vorlage" --snapshot "$SNAPSHOT" --ausfuehren >/dev/null
[[ $(grep -c '^update .*fullScopeAllowed=false' "$AUFRUFE") == 2 ]]
letzte_zuordnung=$(grep -n '^create ' "$AUFRUFE" | tail -1 | cut -d: -f1)
erste_abschaltung=$(grep -n '^update ' "$AUFRUFE" | head -1 | cut -d: -f1)
(( letzte_zuordnung < erste_abschaltung ))
: > "$AUFRUFE"
printf 'NEIN\n' | bash "$vorlage" --snapshot "$SNAPSHOT" --zurueck --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
if grep -q '^update ' "$AUFRUFE"; then echo "Rückweg ohne Bestätigung." >&2; exit 1; fi
: > "$AUFRUFE"
printf 'ZURUECK\n' | bash "$vorlage" --snapshot "$SNAPSHOT" --zurueck --ausfuehren >/dev/null
[[ $(grep -c '^update .*fullScopeAllowed=true' "$AUFRUFE") == 2 ]]
jq '.clients["archiv-pwa"].client.id = "fremd"' "$SNAPSHOT" > "$temp/fremd.json"
: > "$AUFRUFE"
printf 'ZURUECK\n' | bash "$vorlage" --snapshot "$temp/fremd.json" --zurueck --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
if grep -q '^update ' "$AUFRUFE"; then echo "Rückweg mit fremdem Snapshot." >&2; exit 1; fi
echo "Trockenlauf, Snapshot, Reihenfolge, Bestätigung und Rückweg geprüft."

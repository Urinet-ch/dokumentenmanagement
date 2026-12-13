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
  'get clients/pwa'|'get clients/verwaltung')
    id=${2#clients/}
    wert=true
    if [[ -f $ZUSTAND/$id ]]; then wert=$(cat "$ZUSTAND/$id"); fi
    if [[ $id == pwa ]]; then name=archiv-pwa; else name=archiv-verwaltung; fi
    jq -n --arg id "$id" --arg name "$name" --argjson wert "$wert" \
      '{id:$id,clientId:$name,fullScopeAllowed:$wert,secret:"test-geheimnis",attributes:{nestedSecret:"test-geheimnis"}}' ;;
  'get clients/pwa/scope-mappings'|'get clients/verwaltung/scope-mappings') echo '{"realmMappings":[]}' ;;
  'get clients/pwa/default-client-scopes'|'get clients/verwaltung/default-client-scopes')
    id=${2#clients/}; id=${id%%/*}
    jq -n --arg fehlend "${FEHLENDER_SCOPE:-}" --arg id "$id" \
      '[{name:"roles"},{name:"kc-admin-api"}] | map(select(($id + ":" + .name) != $fehlend))' ;;
  'get clients/pwa/scope-mappings/realm'|'get clients/verwaltung/scope-mappings/realm'|'get clients/verwaltung/scope-mappings/clients/management') echo '[]' ;;
  'get roles/'*) name=${2#roles/}; jq -n --arg name "$name" '{id:$name,name:$name}' ;;
  'get clients/management/roles/'*) name=${2##*/}; jq -n --arg name "$name" '{id:$name,name:$name}' ;;
  'create '*) [[ -s $SNAPSHOT ]] || exit 1 ;;
  'update '*)
    [[ -s $SNAPSHOT ]] || exit 1
    id=${2#clients/}
    for argument in "$@"; do
      case "$argument" in
        fullScopeAllowed=*)
          wert=${argument#fullScopeAllowed=}
          if [[ ${READBACK_ABWEICHUNG:-} == "$id" ]]; then
            if [[ $wert == true ]]; then wert=false; else wert=true; fi
          fi
          printf '%s\n' "$wert" > "$ZUSTAND/$id" ;;
      esac
    done ;;
  *) echo "Unerwarteter Aufruf: $*" >&2; exit 1 ;;
esac
EOF
chmod 700 "$temp/kcadm"
export KCADM="$temp/kcadm" AUFRUFE="$temp/aufrufe" SNAPSHOT="$temp/snapshot.json" ZUSTAND="$temp"
: > "$AUFRUFE"
bash "$vorlage" --snapshot "$SNAPSHOT" >/dev/null
[[ ! -s $AUFRUFE && ! -e $SNAPSHOT ]]
bash "$vorlage" --snapshot "$SNAPSHOT" --zurueck >/dev/null
[[ ! -s $AUFRUFE && ! -e $SNAPSHOT ]]

printf 'NEIN\n' | bash "$vorlage" --snapshot "$SNAPSHOT" --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
jq -e '.clients["archiv-pwa"].scopeMappings and .clients["archiv-verwaltung"].scopeMappings' "$SNAPSHOT" >/dev/null
jq -e 'all(.clients[].client; keys == ["clientId", "fullScopeAllowed", "id"])' "$SNAPSHOT" >/dev/null
if grep -q 'test-geheimnis' "$SNAPSHOT"; then echo "Snapshot enthält ein Secret." >&2; exit 1; fi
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
printf 'ABSCHALTEN\n' | FEHLER_BEI='create clients/verwaltung/scope-mappings/realm' \
  bash "$vorlage" --snapshot "$SNAPSHOT" --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
[[ -s $SNAPSHOT ]]
snapshot_pfad="$(cd "$(dirname "$SNAPSHOT")" && pwd -P)/$(basename "$SNAPSHOT")"
grep -Fq "Snapshot: $snapshot_pfad" "$temp/ausgabe"
grep -Fq "Rückweg-Befehl: $vorlage --snapshot $snapshot_pfad --zurueck --ausfuehren" "$temp/ausgabe"
[[ $(grep -c '^create ' "$AUFRUFE") -gt 0 ]]
if grep -q '^update ' "$AUFRUFE"; then echo "Abschaltung trotz Fehler." >&2; exit 1; fi

for fehlend in pwa:roles verwaltung:roles verwaltung:kc-admin-api; do
  export SNAPSHOT="$temp/fehlend-${fehlend/:/-}.json"
  : > "$AUFRUFE"
  printf 'ABSCHALTEN\n' | FEHLENDER_SCOPE="$fehlend" \
    bash "$vorlage" --snapshot "$SNAPSHOT" --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
  grep -Fq "Default-Scope ${fehlend#*:} fehlt" "$temp/ausgabe"
  [[ ! -e $SNAPSHOT && ! -L $SNAPSHOT ]]
  if grep -q '^create ' "$AUFRUFE"; then echo "Zuordnung trotz fehlendem Default-Scope." >&2; exit 1; fi
  if grep -q '^update ' "$AUFRUFE"; then echo "Abschaltung trotz fehlendem Default-Scope." >&2; exit 1; fi
done

for client in pwa verwaltung; do
  export SNAPSHOT="$temp/abweichung-$client.json"
  printf 'true\n' > "$ZUSTAND/pwa"
  printf 'true\n' > "$ZUSTAND/verwaltung"
  : > "$AUFRUFE"
  printf 'ABSCHALTEN\n' | READBACK_ABWEICHUNG="$client" \
    bash "$vorlage" --snapshot "$SNAPSHOT" --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
  if [[ $client == pwa ]]; then anzahl=1; vorher=keiner; else anzahl=2; vorher=archiv-pwa; fi
  [[ $(grep -c '^update ' "$AUFRUFE") == "$anzahl" ]]
  grep -Fq "Client archiv-$client (ID $client) nach der Änderung nicht bestätigt" "$temp/ausgabe"
  grep -Fq "Zuvor erfolgreich geändert: $vorher;" "$temp/ausgabe"
done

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
for client in pwa verwaltung; do
  printf 'false\n' > "$ZUSTAND/pwa"
  printf 'false\n' > "$ZUSTAND/verwaltung"
  : > "$AUFRUFE"
  printf 'ZURUECK\n' | READBACK_ABWEICHUNG="$client" \
    bash "$vorlage" --snapshot "$SNAPSHOT" --zurueck --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
  if [[ $client == pwa ]]; then anzahl=1; vorher=keiner; else anzahl=2; vorher=archiv-pwa; fi
  [[ $(grep -c '^update ' "$AUFRUFE") == "$anzahl" ]]
  grep -Fq "Client archiv-$client (ID $client) nach der Änderung nicht bestätigt" "$temp/ausgabe"
  grep -Fq "Zuvor erfolgreich geändert: $vorher;" "$temp/ausgabe"
done
: > "$AUFRUFE"
printf 'ZURUECK\n' | bash "$vorlage" --snapshot "$SNAPSHOT" --zurueck --ausfuehren >/dev/null
[[ $(grep -c '^update .*fullScopeAllowed=true' "$AUFRUFE") == 2 ]]
jq '.clients["archiv-pwa"].client.id = "fremd"' "$SNAPSHOT" > "$temp/fremd.json"
: > "$AUFRUFE"
printf 'ZURUECK\n' | bash "$vorlage" --snapshot "$temp/fremd.json" --zurueck --ausfuehren > "$temp/ausgabe" 2>&1 && exit 1
if grep -q '^update ' "$AUFRUFE"; then echo "Rückweg mit fremdem Snapshot." >&2; exit 1; fi
echo "Trockenlauf, Snapshot, Reihenfolge, Bestätigung und Rückweg geprüft."

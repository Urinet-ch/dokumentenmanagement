#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../../../.." && pwd)
temp=$(mktemp -d "${TMPDIR:-/tmp}/anmeldeschutz-test.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT
vorlage="$root/deploy/infomaniak/keycloak/verwaltung-anmeldeschutz-vorlage.sh"
cat > "$temp/kcadm" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >> "$AUFRUFE"
case "$1 $2" in
  'config credentials')
    echo 'vertrauliche Testdaten' >&2
    [[ ${ANMELDEFEHLER:-false} != true ]] ;;
  'get realms/master')
    [[ ${LESEFEHLER:-false} != true ]] || { echo 'vertrauliche Testdaten' >&2; exit 1; }
    cat "$ZUSTAND" ;;
  'update realms/master')
    [[ ${SCHREIBFEHLER:-false} != true ]] || exit 1
    [[ ${KEINE_AENDERUNG:-false} != true ]] || exit 0
    shift 2
    while (($#)); do
      [[ $1 == -s ]] || exit 1
      name=${2%%=*}; wert=${2#*=}
      jq --arg name "$name" --argjson wert "$wert" '.[$name] = $wert' "$ZUSTAND" > "$ZUSTAND.neu"
      mv "$ZUSTAND.neu" "$ZUSTAND"
      shift 2
    done ;;
  *) exit 1 ;;
esac
EOF
chmod 700 "$temp/kcadm"
export KCADM="$temp/kcadm" AUFRUFE="$temp/aufrufe" ZUSTAND="$temp/zustand"
echo '{"realm":"master","bruteForceProtected":false,"failureFactor":3,"maxFailureWaitSeconds":100,"waitIncrementSeconds":30,"permanentLockout":true,"anderes":"unverändert"}' > "$ZUSTAND"
: > "$AUFRUFE"
status=0
KC_REALM=fremd bash "$vorlage" --pruefen > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 10 && $(wc -l < "$AUFRUFE") -eq 1 ]] || { echo "Prüflauf: Exit oder Aufrufzahl unerwartet." >&2; exit 1; }
KC_REALM=fremd bash "$vorlage" >/dev/null
jq -e '.bruteForceProtected and .failureFactor == 5 and .maxFailureWaitSeconds == 900 and
  .waitIncrementSeconds == 60 and .permanentLockout == false and .anderes == "unverändert"' "$ZUSTAND" >/dev/null
: > "$AUFRUFE"
bash "$vorlage" --pruefen >/dev/null
bash "$vorlage" >/dev/null
if grep -q '^update ' "$AUFRUFE"; then exit 1; fi
status=0
LESEFEHLER=true bash "$vorlage" --pruefen > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 1 ]] || { echo "Lesefehler: Exit 1 erwartet." >&2; exit 1; }
if grep -q 'vertrauliche Testdaten' "$temp/ausgabe"; then exit 1; fi
bash "$vorlage" --zurueck >/dev/null
jq -e '.bruteForceProtected == false and .failureFactor == 5 and .maxFailureWaitSeconds == 900 and
  .waitIncrementSeconds == 60 and .permanentLockout == false and .anderes == "unverändert"' "$ZUSTAND" >/dev/null
: > "$AUFRUFE"
bash "$vorlage" --zurueck >/dev/null
if grep -q '^update ' "$AUFRUFE"; then exit 1; fi
status=0
KEINE_AENDERUNG=true bash "$vorlage" > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 1 ]] || { echo "Nachprüfung: Exit 1 erwartet." >&2; exit 1; }
grep -q 'Nachprüfung fehlgeschlagen' "$temp/ausgabe"
status=0
SCHREIBFEHLER=true bash "$vorlage" > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 1 ]] || { echo "Schreibfehler: Exit 1 erwartet." >&2; exit 1; }
grep -q 'Änderung fehlgeschlagen' "$temp/ausgabe"
echo '{"realm":"master"}' > "$ZUSTAND"
status=0
bash "$vorlage" --pruefen > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 1 ]] || { echo "Ungültige Antwort: Exit 1 erwartet." >&2; exit 1; }
printf '%s\n' 'synthetisch' > "$temp/admin"
export KC_ADMIN_PASSWORT_DATEI="$temp/admin"
wrapper="$root/deploy/infomaniak/keycloak/vorlage-ausfuehren.sh"
status=0
bash "$wrapper" "$vorlage" --pruefen > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 1 ]] || { echo "Wrapper mit ungültiger Antwort: Exit 1 erwartet." >&2; exit 1; }
if grep -q 'vertrauliche Testdaten' "$temp/ausgabe"; then exit 1; fi
status=0
ANMELDEFEHLER=true bash "$wrapper" "$vorlage" > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 1 ]] || { echo "Anmeldefehler: Exit 1 erwartet." >&2; exit 1; }
grep -q 'Anmeldung.*fehlgeschlagen' "$temp/ausgabe"
if grep -q 'vertrauliche Testdaten' "$temp/ausgabe"; then exit 1; fi
echo "Anmeldeschutz: Attrappentests erfolgreich."

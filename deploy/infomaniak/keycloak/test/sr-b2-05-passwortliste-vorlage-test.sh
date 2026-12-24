#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
vorlage="$root/deploy/infomaniak/keycloak/sr-b2-05-passwortliste-vorlage.sh"
temp=$(mktemp -d "${TMPDIR:-/tmp}/passwortliste-test.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT

cat > "$temp/kcadm" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$1" >> "$AUFRUFE"
case $1 in
  get) cat "$REALM_DATEI" ;;
  update)
    [[ $2 == realms/urinet-archiv && $3 == -f ]]
    jq -e 'keys == ["passwordPolicy"]' "$4" >/dev/null
    jq --slurpfile update "$4" '. * $update[0]' "$REALM_DATEI" > "$REALM_DATEI.neu"
    mv "$REALM_DATEI.neu" "$REALM_DATEI"
    ;;
  *) exit 1 ;;
esac
STUB
chmod 700 "$temp/kcadm"
export KCADM="$temp/kcadm" REALM_DATEI="$temp/realm.json" AUFRUFE="$temp/aufrufe"

lauf() {
  local erwartet=$1; shift
  local status=0
  bash "$vorlage" "$@" > "$temp/ausgabe" 2>&1 || status=$?
  if [[ $status != "$erwartet" ]]; then
    cat "$temp/ausgabe" >&2
    echo "Erwartet: Exit $erwartet, erhalten: $status." >&2
    exit 1
  fi
}

jq -n '{passwordPolicy:"length(20) and notUsername and notEmail and passwordHistory(8)", marker: true}' > "$REALM_DATEI"
: > "$AUFRUFE"
lauf 10 --pruefen
! grep -q '^update$' "$AUFRUFE"
lauf 0
jq -e '.marker == true and .passwordPolicy == "length(20) and notUsername and notEmail and passwordHistory(8) and passwordBlacklist(haeufige-passwoerter.txt)"' "$REALM_DATEI" >/dev/null
[[ $(grep -c '^update$' "$AUFRUFE") == 1 ]]
lauf 0 --pruefen
lauf 0
[[ $(grep -c '^update$' "$AUFRUFE") == 1 ]]

jq -n '{passwordPolicy:"length(20) and passwordBlacklist(andere.txt)"}' > "$REALM_DATEI"
: > "$AUFRUFE"
lauf 1 --pruefen
lauf 1
! grep -q '^update$' "$AUFRUFE"
jq -n '{passwordPolicy: false}' > "$REALM_DATEI"
lauf 1
! grep -q '^update$' "$AUFRUFE"
jq -n '{}' > "$REALM_DATEI"
lauf 10 --pruefen
lauf 0
jq -e '.passwordPolicy == "passwordBlacklist(haeufige-passwoerter.txt)"' "$REALM_DATEI" >/dev/null
lauf 0 --pruefen
lauf 2 --unbekannt
echo "Passwortlisten-Vorlage mit synthetischem kcadm-Stub geprüft."

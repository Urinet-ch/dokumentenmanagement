#!/usr/bin/env bash
# Stub-Test der Realm-Ereignisvorlage mit synthetischen Einstellungen.
set -euo pipefail

repo=$(cd "$(dirname "$0")/../../../.." && pwd)
vorlage="$repo/deploy/infomaniak/keycloak/sr-b2-06-ereignisse-vorlage.sh"
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
mkdir -p "$temp/bin"

cat > "$temp/bin/kcadm-stub" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >> "$KC_KCADM_AUFRUFPROTOKOLL"
case "$1/$2" in
  get/realms/urinet-archiv)
    cat "$KC_REALM_DATEI"
    ;;
  update/realms/urinet-archiv)
    payload=
    while (($#)); do
      if [[ "$1" == -f ]]; then
        payload=$2
        break
      fi
      shift
    done
    jq -e '
      (keys | sort) == ["adminEventsDetailsEnabled", "adminEventsEnabled", "enabledEventTypes",
                        "eventsEnabled", "eventsExpiration"]
      and .eventsEnabled == true
      and .eventsExpiration == 7776000
      and .adminEventsEnabled == true
      and .adminEventsDetailsEnabled == false
    ' "$payload" >/dev/null
    jq --slurpfile update "$payload" '. * $update[0]' "$KC_REALM_DATEI" > "$KC_REALM_DATEI.neu"
    mv "$KC_REALM_DATEI.neu" "$KC_REALM_DATEI"
    ;;
  *)
    echo "Unerwarteter Stub-Aufruf." >&2
    exit 1
    ;;
esac
STUB
chmod +x "$temp/bin/kcadm-stub"

erforderliche_typen='[
  "LOGIN", "LOGIN_ERROR", "LOGOUT", "CODE_TO_TOKEN", "REFRESH_TOKEN_ERROR",
  "UPDATE_CREDENTIAL", "REMOVE_CREDENTIAL", "UPDATE_TOTP", "REMOVE_TOTP"
]'

realm_vorbereiten() {
  jq -n --argjson typen "$erforderliche_typen" --arg zustand "$1" '
    {
      realm: "urinet-archiv",
      eventsEnabled: ($zustand != "aus"),
      eventsExpiration: (if $zustand == "aktuell" then 7776000 else 34560000 end),
      enabledEventTypes: (if $zustand == "leer" then []
                          elif $zustand == "aktuell" then $typen
                          else ["LOGIN_ERROR", "CUSTOM_EVENT", "LOGIN_ERROR"] end),
      adminEventsEnabled: true,
      adminEventsDetailsEnabled: ($zustand == "details"),
      eventsListeners: ["synthetischer-listener"]
    }
  ' > "$temp/realm.json"
  : > "$temp/aufrufe.log"
}

lauf() { # <Zustand> <Argumente ...>
  realm_vorbereiten "$1"
  shift
  status=0
  KC_KCADM_AUFRUFPROTOKOLL="$temp/aufrufe.log" \
  KC_REALM_DATEI="$temp/realm.json" \
  KCADM="$temp/bin/kcadm-stub" \
    bash "$vorlage" "$@" > "$temp/ausgabe" 2>&1 || status=$?
}

erwarte() {
  [[ $status == "$1" ]] || {
    cat "$temp/ausgabe" >&2
    echo "Erwartet: Exit $1, erhalten: $status." >&2
    exit 1
  }
}

lauf abweichend --pruefen
erwarte 10
! grep -q '^update ' "$temp/aufrufe.log"
grep -q 'Abweichung:' "$temp/ausgabe"

lauf abweichend
erwarte 0
[[ $(grep -c '^update ' "$temp/aufrufe.log") == 1 ]]
jq -e --argjson typen "$erforderliche_typen" '
  . as $ist
  | $ist.realm == "urinet-archiv"
    and $ist.eventsEnabled == true
    and $ist.eventsExpiration == 7776000
    and $ist.adminEventsEnabled == true
    and $ist.adminEventsDetailsEnabled == false
    and $ist.eventsListeners == ["synthetischer-listener"]
    and ($ist.enabledEventTypes | length) == (($typen + ["CUSTOM_EVENT", "LOGIN_ERROR"]) | unique | length)
    and all($typen[]; . as $typ | ($ist.enabledEventTypes | index($typ)) != null)
    and ($ist.enabledEventTypes | index("CUSTOM_EVENT")) != null
' "$temp/realm.json" >/dev/null
[[ $(grep -c '^update ' "$temp/aufrufe.log") == 1 ]]

lauf aktuell --pruefen
erwarte 0
! grep -q '^update ' "$temp/aufrufe.log"

lauf aktuell
erwarte 0
! grep -q '^update ' "$temp/aufrufe.log"

lauf details --pruefen
erwarte 10
! grep -q '^update ' "$temp/aufrufe.log"

lauf aus --pruefen
erwarte 10
! grep -q '^update ' "$temp/aufrufe.log"

lauf aus
erwarte 0
jq -e '.eventsEnabled == true and .adminEventsDetailsEnabled == false' "$temp/realm.json" >/dev/null
[[ $(grep -c '^update ' "$temp/aufrufe.log") == 1 ]]

lauf leer
erwarte 1
grep -q '^Abbruch: Die Liste enabledEventTypes ist leer' "$temp/ausgabe"
! grep -q '^update ' "$temp/aufrufe.log"

lauf aktuell --unbekannt
erwarte 2
! grep -q '^get ' "$temp/aufrufe.log"

KC_REALM='../master' KC_KCADM_AUFRUFPROTOKOLL="$temp/aufrufe.log" \
KC_REALM_DATEI="$temp/realm.json" KCADM="$temp/bin/kcadm-stub" \
  bash "$vorlage" > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 1 ]]

echo "SR-B2-06-Ereignisvorlage mit synthetischem kcadm-Stub geprüft."

#!/usr/bin/env bash
# Gleicht nur die Realm-Einstellungen für Benutzer- und Admin-Ereignisse ab.
#
#   sr-b2-06-ereignisse-vorlage.sh [--pruefen]
#   --pruefen: Exit 0 = aktuell, Exit 10 = Anpassungen nötig, Exit 1 = Fehler
# Umgebung: KC_REALM (Standard urinet-archiv), KCADM; kcadm muss angemeldet sein. Benötigt jq.
set -euo pipefail

realm=${KC_REALM:-urinet-archiv}
kcadm=${KCADM:-/opt/keycloak/bin/kcadm.sh}
modus=anwenden

hilfe() {
  echo "Aufruf: sr-b2-06-ereignisse-vorlage.sh [--pruefen]" >&2
}

for argument in "$@"; do
  case $argument in
    --pruefen) modus=pruefen ;;
    -h | --hilfe) hilfe; exit 0 ;;
    *) hilfe; exit 2 ;;
  esac
done

abbruch() {
  echo "Abbruch: $*" >&2
  exit 1
}

command -v jq >/dev/null || abbruch "jq fehlt; siehe deploy/infomaniak/keycloak/README.md."
[[ $realm =~ ^[A-Za-z0-9_-]+$ ]] || abbruch "KC_REALM enthält unzulässige Zeichen."

umask 077
arbeit=$(mktemp -d "${TMPDIR:-/tmp}/urinet-sr-b2-06.XXXXXX")
trap 'rm -rf -- "$arbeit"' EXIT

kc() {
  if ! "$kcadm" "$@" 2>"$arbeit/fehler"; then
    echo "Keycloak-Aufruf $1 $2 fehlgeschlagen: $(tail -n 1 "$arbeit/fehler")" >&2
    return 1
  fi
}

erforderliche_typen='[
  "LOGIN",
  "LOGIN_ERROR",
  "LOGOUT",
  "CODE_TO_TOKEN",
  "REFRESH_TOKEN_ERROR",
  "UPDATE_CREDENTIAL",
  "REMOVE_CREDENTIAL",
  "UPDATE_TOTP",
  "REMOVE_TOTP"
]'
aufbewahrung=34560000

realm_lesen() {
  kc get "realms/$realm" \
    --fields eventsEnabled,eventsExpiration,enabledEventTypes,adminEventsEnabled,adminEventsDetailsEnabled \
    > "$arbeit/realm.json"
}

soll_erzeugen() {
  jq -e '.enabledEventTypes | type == "array"' "$arbeit/realm.json" >/dev/null ||
    abbruch "Keycloak liefert keine gültige Liste enabledEventTypes."
  jq -e '.enabledEventTypes | length > 0' "$arbeit/realm.json" >/dev/null ||
    abbruch "Die Liste enabledEventTypes ist leer; Bedeutung manuell prüfen, bevor sie geändert wird."
  jq -e '(if .eventsExpiration == null then 0 else .eventsExpiration end)
         | type == "number" and . >= 0 and . == floor' "$arbeit/realm.json" >/dev/null ||
    abbruch "Keycloak liefert keine gültige Aufbewahrungsdauer."

  jq -n --slurpfile realm "$arbeit/realm.json" --argjson typen "$erforderliche_typen" \
    --argjson expiration "$aufbewahrung" '
      ($realm[0].enabledEventTypes // []) as $vorhanden
      # Keycloak behandelt 0 und ein fehlendes Feld als unbegrenzte Aufbewahrung.
      | ($realm[0].eventsExpiration // 0) as $ist
      | {
          eventsEnabled: true,
          eventsExpiration: (if $ist == 0 or $ist >= $expiration then $ist else $expiration end),
          enabledEventTypes: (
            reduce ($vorhanden + $typen)[] as $typ
              ([]; if index($typ) == null then . + [$typ] else . end)
          ),
          adminEventsEnabled: true,
          adminEventsDetailsEnabled: false
        }
    ' > "$arbeit/soll.json"
}

stimmt() {
  jq -e --slurpfile soll "$arbeit/soll.json" '
    . as $ist
    | ["eventsEnabled", "eventsExpiration", "enabledEventTypes",
       "adminEventsEnabled", "adminEventsDetailsEnabled"]
    | all(.[]; . as $feld
        | (if $feld == "eventsExpiration" then ($ist[$feld] // 0) else $ist[$feld] end) == $soll[0][$feld])
  ' "$arbeit/realm.json" >/dev/null
}

realm_lesen
soll_erzeugen
if stimmt; then
  echo "Realm-Ereigniseinstellungen sind aktuell."
  exit 0
fi

if [[ $modus == pruefen ]]; then
  echo "Abweichung: Realm-Ereigniseinstellungen müssen angepasst werden."
  exit 10
fi

kc update "realms/$realm" -f "$arbeit/soll.json" >/dev/null
realm_lesen
soll_erzeugen
stimmt || abbruch "Realm-Ereigniseinstellungen konnten nicht bestätigt werden."
echo "Realm-Ereigniseinstellungen angepasst."

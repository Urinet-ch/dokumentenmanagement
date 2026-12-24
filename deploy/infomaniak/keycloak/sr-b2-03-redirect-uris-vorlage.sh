#!/usr/bin/env bash
# Gleicht die beiden Rücksprungadressen des Clients archiv-pwa mit der PWA-Konfiguration ab.
# Aufruf über vorlage-ausfuehren.sh (kcadm ist dann angemeldet).
#   --pruefen  nur lesen: Exit 0 = aktuell, Exit 10 = Anpassungen nötig, Exit 1 = Fehler
#   (ohne)     angleichen und nachprüfen
# Benötigt ARCHIV_BASIS_URL aus der bestehenden Konfiguration sowie jq.
set -euo pipefail

kcadm=${KCADM:-/opt/keycloak/bin/kcadm.sh}
realm=${KC_REALM:-urinet-archiv}
client=archiv-pwa
modus=anwenden

hilfe() { echo "Aufruf: sr-b2-03-redirect-uris-vorlage.sh [--pruefen]" >&2; }
for argument in "$@"; do
  case $argument in
    --pruefen) modus=pruefen ;;
    -h | --hilfe) hilfe; exit 0 ;;
    *) hilfe; exit 2 ;;
  esac
done

abbruch() { echo "Abbruch: $*" >&2; exit 1; }
command -v jq >/dev/null || abbruch "jq fehlt."
[[ $realm =~ ^[A-Za-z0-9_-]+$ ]] || abbruch "KC_REALM ist ungültig."

basis=${ARCHIV_BASIS_URL:-}
[[ -n $basis ]] || abbruch "ARCHIV_BASIS_URL fehlt."
basis=${basis%/}
[[ $basis =~ ^https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?$ ]] ||
  abbruch "ARCHIV_BASIS_URL ist ungültig."
rueckruf="$basis/anmeldung"
abmeldung="$basis/"

umask 077
arbeit=$(mktemp -d "${TMPDIR:-/tmp}/urinet-sr-b2-03.XXXXXX")
trap 'rm -rf -- "$arbeit"' EXIT

kc() {
  if ! "$kcadm" "$@" </dev/null > "$arbeit/antwort" 2> "$arbeit/fehler"; then
    abbruch "Keycloak-Abfrage oder -Änderung fehlgeschlagen."
  fi
}

client_lesen() {
  kc get clients -r "$realm" -q "clientId=$client"
  jq -e --arg client "$client" '
    type == "array" and length == 1 and .[0].clientId == $client
    and (.[0].id | type == "string" and test("^[A-Za-z0-9-]+$"))
    and (.[0].redirectUris | type == "array")
    and ((.[0].attributes | type) == "object" or .[0].attributes == null)
  ' "$arbeit/antwort" >/dev/null 2>&1 || abbruch "Client-Antwort ist nicht auswertbar."
  jq '.[0]' "$arbeit/antwort" > "$arbeit/client.json" ||
    abbruch "Client-Antwort ist nicht auswertbar."
  id=$(jq -er '.id' "$arbeit/client.json") || abbruch "Client-ID fehlt."
}

stimmt() {
  jq -e --arg rueckruf "$rueckruf" --arg abmeldung "$abmeldung" '
    .redirectUris == [$rueckruf]
    and .attributes["post.logout.redirect.uris"] == $abmeldung
  ' "$arbeit/client.json" >/dev/null 2>&1
}

client_lesen
if stimmt; then
  echo "PWA-Rücksprungadressen sind aktuell."
  exit 0
fi

if [[ $modus == pruefen ]]; then
  echo "PWA-Rücksprungadressen müssen angepasst werden."
  exit 10
fi

jq --arg rueckruf "$rueckruf" --arg abmeldung "$abmeldung" '
  .redirectUris = [$rueckruf]
  | .attributes = (.attributes // {})
  | .attributes["post.logout.redirect.uris"] = $abmeldung
' "$arbeit/client.json" > "$arbeit/aktualisiert.json" ||
  abbruch "Client-Daten konnten nicht vorbereitet werden."
kc update "clients/$id" -r "$realm" -f "$arbeit/aktualisiert.json"

client_lesen
stimmt || abbruch "PWA-Rücksprungadressen konnten nicht bestätigt werden."
echo "PWA-Rücksprungadressen angepasst und nachgeprüft."

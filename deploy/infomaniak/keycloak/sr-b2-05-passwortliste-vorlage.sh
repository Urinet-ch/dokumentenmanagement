#!/usr/bin/env bash
# Ergänzt die Passwort-Richtlinie um die mitgelieferte Liste.
set -euo pipefail

realm=${KC_REALM:-urinet-archiv}
kcadm=${KCADM:-/opt/keycloak/bin/kcadm.sh}
modus=anwenden
for argument in "$@"; do
  case $argument in
    --pruefen) modus=pruefen ;;
    -h|--hilfe) echo "Aufruf: sr-b2-05-passwortliste-vorlage.sh [--pruefen]"; exit 0 ;;
    *) echo "Unbekanntes Argument." >&2; exit 2 ;;
  esac
done

abbruch() { echo "Abbruch: $*" >&2; exit 1; }
command -v jq >/dev/null || abbruch "jq fehlt."
[[ $realm =~ ^[A-Za-z0-9_-]+$ ]] || abbruch "KC_REALM enthält unzulässige Zeichen."
umask 077
arbeit=$(mktemp -d "${TMPDIR:-/tmp}/urinet-sr-b2-05.XXXXXX")
trap 'rm -rf -- "$arbeit"' EXIT

lesen() {
  "$kcadm" get "realms/$realm" --fields passwordPolicy > "$arbeit/realm.json" ||
    abbruch "Realm-Richtlinie konnte nicht gelesen werden."
  jq -e '(.passwordPolicy == null) or (.passwordPolicy | type == "string")' "$arbeit/realm.json" >/dev/null ||
    abbruch "Realm-Richtlinie ist ungültig."
}

soll_erzeugen() {
  jq -e '
    (.passwordPolicy // "" | if . == "" then [] else split(" and ") end) as $regeln
    | [$regeln[] | select(startswith("passwordBlacklist"))] as $listen
    | if ($listen | length) == 0 then
        {passwordPolicy: (($regeln + ["passwordBlacklist(haeufige-passwoerter.txt)"]) | join(" and "))}
      elif $listen == ["passwordBlacklist(haeufige-passwoerter.txt)"] then
        {passwordPolicy: (.passwordPolicy)}
      else error("Andere oder mehrdeutige Passwortliste")
      end
  ' "$arbeit/realm.json" > "$arbeit/soll.json" ||
    abbruch "Die vorhandene Passwortliste muss manuell geprüft werden."
}

lesen
soll_erzeugen
if jq -e --slurpfile soll "$arbeit/soll.json" '.passwordPolicy == $soll[0].passwordPolicy' "$arbeit/realm.json" >/dev/null; then
  echo "Passwortliste ist aktuell."
  exit 0
fi
if [[ $modus == pruefen ]]; then
  echo "Abweichung: Passwortliste ergänzen."
  exit 10
fi
"$kcadm" update "realms/$realm" -f "$arbeit/soll.json" >/dev/null ||
  abbruch "Realm-Richtlinie konnte nicht aktualisiert werden."
lesen
jq -e --slurpfile soll "$arbeit/soll.json" '.passwordPolicy == $soll[0].passwordPolicy' "$arbeit/realm.json" >/dev/null ||
  abbruch "Realm-Richtlinie konnte nicht bestätigt werden."
echo "Passwortliste ergänzt."

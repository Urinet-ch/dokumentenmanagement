#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
temp=$(mktemp -d "${TMPDIR:-/tmp}/urinet-srb201-attrappe.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT

cat > "$temp/kcadm" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
[[ -z ${AUFRUFE:-} ]] || printf '%s\n' "$*" >> "$AUFRUFE"
if [[ ${2:-} == "${FEHLER:-}" && -n ${FEHLER:-} ]]; then
  anzahl=0
  [[ ! -f $ZAEHLER ]] || anzahl=$(<"$ZAEHLER")
  anzahl=$((anzahl + 1))
  echo "$anzahl" > "$ZAEHLER"
  if (( anzahl == ${FEHLER_AB:-1} )); then
    echo "Synthetischer Abfragefehler" >&2
    exit 42
  fi
fi
if [[ ${2:-} == "${LEER:-}" && -n ${LEER:-} ]]; then
  exit 0
fi
if [[ ${2:-} == "${FALSCHER_TYP:-}" && -n ${FALSCHER_TYP:-} ]]; then
  if [[ ${2:-} == realms/* ]]; then echo '[]'; else echo '{}'; fi
  exit 0
fi
case ${2:-} in
  clients) echo '[{"id":"client"}]' ;;
  realms/urinet-archiv)
    echo '{"revokeRefreshToken":true,"refreshTokenMaxReuse":0,"offlineSessionIdleTimeout":1800,"offlineSessionMaxLifespanEnabled":true,"offlineSessionMaxLifespan":2592000}' ;;
  roles/default-roles-urinet-archiv/composites/realm) echo '[]' ;;
  clients/client/default-client-scopes)
    if [[ ${OFFEN:-} == default ]]; then echo '[]'; else
      echo '[{"name":"acr"},{"name":"basic"},{"name":"email"},{"name":"profile"},{"name":"roles"},{"name":"web-origins"}]'
    fi ;;
  clients/client/optional-client-scopes)
    if [[ ${OFFEN:-} == optional ]]; then echo '[{"id":"opt","name":"extra"}]'; else echo '[]'; fi ;;
  clients/client/offline-sessions) echo '[]' ;;
  users) echo '[{"id":"user"}]' ;;
  users/user/consents) echo '[]' ;;
  *) echo "Unerwarteter Aufruf der Attrappe" >&2; exit 1 ;;
esac
EOF
chmod 700 "$temp/kcadm"
export KCADM="$temp/kcadm"
export ZAEHLER="$temp/zaehler"
vorlage="$root/deploy/infomaniak/keycloak/sr-b2-01-nachruesten-vorlage.sh"

for fehler in \
  realms/urinet-archiv \
  roles/default-roles-urinet-archiv/composites/realm \
  clients/client/default-client-scopes \
  clients/client/optional-client-scopes \
  users \
  users/user/consents \
  clients/client/offline-sessions; do
  for modus in pruefen ausfuehren; do
    rm -f "$ZAEHLER"
    status=0
    if [[ $modus == pruefen ]]; then
      FEHLER=$fehler bash "$vorlage" --pruefen >"$temp/ausgabe" 2>&1 || status=$?
    else
      FEHLER=$fehler bash "$vorlage" >"$temp/ausgabe" 2>&1 || status=$?
    fi
    if (( status != 1 )) || ! grep -q 'Abfrage «' "$temp/ausgabe" \
        || grep -q 'nichts zu tun' "$temp/ausgabe"; then
      echo "Abfrage $fehler ($modus): Exit $status statt Abbruch mit Meldung." >&2
      cat "$temp/ausgabe" >&2
      exit 1
    fi
  done
done

for fall in default:2 default:3 optional:2; do
  offen=${fall%:*}
  ab=${fall#*:}
  rm -f "$ZAEHLER"
  status=0
  OFFEN=$offen FEHLER="clients/client/$offen-client-scopes" FEHLER_AB=$ab \
    bash "$vorlage" >"$temp/ausgabe" 2>&1 || status=$?
  bezeichnung="Standard-Client-Scopes"
  [[ $offen != optional ]] || bezeichnung="Optionale Client-Scopes"
  if (( status != 1 )) || ! grep -Fq "Abfrage «${bezeichnung}» fehlgeschlagen" "$temp/ausgabe" \
      || grep -q 'fertig, Nachprüfung ohne Befund' "$temp/ausgabe"; then
    echo "Abfrage $offen bei Aufruf $ab: Exit $status statt Fehlerabbruch." >&2
    cat "$temp/ausgabe" >&2
    exit 1
  fi
done

for fall in \
  clients:leer \
  realms/urinet-archiv:leer \
  clients:falscher_typ \
  realms/urinet-archiv:falscher_typ; do
  abfrage=${fall%:*}
  antwort_typ=${fall#*:}
  status=0
  if [[ $antwort_typ == leer ]]; then
    LEER=$abfrage bash "$vorlage" --pruefen >"$temp/ausgabe" 2>&1 || status=$?
  else
    FALSCHER_TYP=$abfrage bash "$vorlage" --pruefen >"$temp/ausgabe" 2>&1 || status=$?
  fi
  if (( status != 1 )) || ! grep -q 'erwarteten JSON-Typ' "$temp/ausgabe" \
      || grep -q 'nichts zu tun' "$temp/ausgabe"; then
    echo "Abfrage $abfrage ($antwort_typ): Exit $status statt Abbruch wegen ungültiger Antwort." >&2
    cat "$temp/ausgabe" >&2
    exit 1
  fi
done

rm -f "$ZAEHLER"
status=0
OFFEN=default FEHLER=client-scopes bash "$vorlage" >"$temp/ausgabe" 2>&1 || status=$?
if (( status != 1 )) || ! grep -q 'Abfrage «Client-Scopes» fehlgeschlagen' "$temp/ausgabe" \
    || grep -q 'fertig, Nachprüfung ohne Befund' "$temp/ausgabe"; then
  echo "Abfrage client-scopes: Exit $status statt Fehlerabbruch." >&2
  cat "$temp/ausgabe" >&2
  exit 1
fi

status=0
: > "$temp/aufrufe"
OFFEN=default AUFRUFE="$temp/aufrufe" bash "$vorlage" --unbekannt >"$temp/ausgabe" 2>&1 || status=$?
if (( status != 2 )) || ! grep -q 'Unbekanntes Argument' "$temp/ausgabe"; then
  echo "Unbekanntes Argument: Exit $status statt Aufruffehler." >&2
  cat "$temp/ausgabe" >&2
  exit 1
fi
[[ ! -s $temp/aufrufe ]] || { echo "Keycloak wurde trotz unbekanntem Argument aufgerufen." >&2; exit 1; }

FEHLER=kein-fehler bash "$vorlage" --pruefen | grep -q 'nichts zu tun'
echo "Antwort- und Argumentfehler brechen die Nachrüstung ab."

#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
temp=$(mktemp -d "${TMPDIR:-/tmp}/urinet-srb201-attrappe.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT

cat > "$temp/kcadm" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
if [[ ${2:-} == "$FEHLER" ]]; then
  anzahl=0
  [[ ! -f $ZAEHLER ]] || anzahl=$(<"$ZAEHLER")
  anzahl=$((anzahl + 1))
  echo "$anzahl" > "$ZAEHLER"
  if (( anzahl == ${FEHLER_AB:-1} )); then
    echo "Synthetischer Abfragefehler" >&2
    exit 42
  fi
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
    if (( status != 42 )) || ! grep -q 'Synthetischer Abfragefehler' "$temp/ausgabe" \
        || grep -q 'nichts zu tun' "$temp/ausgabe"; then
      echo "Abfrage $fehler ($modus): Exit $status statt Fehlerabbruch." >&2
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
  if (( status != 42 )) || ! grep -q 'Synthetischer Abfragefehler' "$temp/ausgabe" \
      || grep -q 'fertig, Nachprüfung ohne Befund' "$temp/ausgabe"; then
    echo "Abfrage $offen bei Aufruf $ab: Exit $status statt Fehlerabbruch." >&2
    cat "$temp/ausgabe" >&2
    exit 1
  fi
done

FEHLER=kein-fehler bash "$vorlage" --pruefen | grep -q 'nichts zu tun'
echo "Abfragefehler brechen die Nachrüstung ab."

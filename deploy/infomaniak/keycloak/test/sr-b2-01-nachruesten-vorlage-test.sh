#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
temp=$(mktemp -d "${TMPDIR:-/tmp}/urinet-srb201-attrappe.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT

cat > "$temp/kcadm" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
if [[ ${2:-} == "$FEHLER" ]]; then
  echo "Synthetischer Abfragefehler" >&2
  exit 42
fi
case ${2:-} in
  clients) echo '[{"id":"client"}]' ;;
  realms/urinet-archiv)
    echo '{"revokeRefreshToken":true,"refreshTokenMaxReuse":0,"offlineSessionIdleTimeout":1800,"offlineSessionMaxLifespanEnabled":true,"offlineSessionMaxLifespan":2592000}' ;;
  roles/default-roles-urinet-archiv/composites/realm) echo '[]' ;;
  clients/client/default-client-scopes)
    echo '[{"name":"acr"},{"name":"basic"},{"name":"email"},{"name":"profile"},{"name":"roles"},{"name":"web-origins"}]' ;;
  clients/client/optional-client-scopes|clients/client/offline-sessions) echo '[]' ;;
  users) echo '[{"id":"user"}]' ;;
  users/user/consents) echo '[]' ;;
  *) echo "Unerwarteter Aufruf der Attrappe" >&2; exit 1 ;;
esac
EOF
chmod 700 "$temp/kcadm"
export KCADM="$temp/kcadm"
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
    status=0
    if [[ $modus == pruefen ]]; then
      FEHLER=$fehler bash "$vorlage" --pruefen >"$temp/ausgabe" 2>&1 || status=$?
    else
      FEHLER=$fehler bash "$vorlage" >"$temp/ausgabe" 2>&1 || status=$?
    fi
    if (( status == 0 || status == 10 )) || grep -q 'nichts zu tun' "$temp/ausgabe"; then
      echo "Abfrage $fehler ($modus): Exit $status statt Fehlerabbruch." >&2
      cat "$temp/ausgabe" >&2
      exit 1
    fi
  done
done

FEHLER=kein-fehler bash "$vorlage" --pruefen | grep -q 'nichts zu tun'
echo "Abfragefehler brechen die Nachrüstung ab."

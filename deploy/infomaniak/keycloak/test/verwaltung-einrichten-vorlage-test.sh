#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../../../.." && pwd)
temp=$(mktemp -d "${TMPDIR:-/tmp}/verwaltung-test.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT
cat > "$temp/kcadm" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >> "$AUFRUFE"
case "$1 $2" in
  'get clients')
    case "$*" in
      *clientId=realm-management*) echo '[{"clientId":"realm-management","id":"management"}]' ;;
      *clientId=archiv-verwaltung*)
        if [[ -f $VORHANDEN ]]; then echo '[{"clientId":"archiv-verwaltung","id":"verwaltung"}]'; else echo '[]'; fi ;;
      *) exit 1 ;;
    esac ;;
  'create clients') jq -e '.fullScopeAllowed == false' "${@: -1}" >/dev/null; touch "$VORHANDEN" ;;
  'update clients/verwaltung') jq -e 'has("fullScopeAllowed") | not' "${@: -1}" >/dev/null ;;
  'get client-scopes') echo '[{"name":"kc-admin-api","id":"admin-scope"},{"name":"roles","id":"roles-scope"}]' ;;
  'get realms/urinet-archiv') echo '{"passwordPolicy":"length(20) and passwordBlacklist(haeufige-passwoerter.txt)"}' ;;
  'get clients/verwaltung/service-account-user') echo '{"id":"dienstkonto"}' ;;
  'get users/dienstkonto/role-mappings') echo '{"realmMappings":[],"clientMappings":{}}' ;;
  'get clients/verwaltung/scope-mappings/realm'|'get clients/verwaltung/scope-mappings/clients/management') echo '[]' ;;
  'get roles/'*) name=${2#roles/}; jq -n --arg name "$name" '{id:$name,name:$name}' ;;
  'get clients/management/roles/'*) name=${2##*/}; jq -n --arg name "$name" '{id:$name,name:$name}' ;;
  'create clients/verwaltung/scope-mappings/'*) jq -e 'length == 1 and .[0].id == .[0].name' "${@: -1}" >/dev/null ;;
  'update realms/urinet-archiv')
    if jq -e 'has("passwordPolicy")' "${@: -1}" >/dev/null; then
      jq -e '.passwordPolicy == "length(20) and passwordBlacklist(haeufige-passwoerter.txt)"' "${@: -1}" >/dev/null
    fi ;;
  'update clients/verwaltung/default-client-scopes/admin-scope'|'update clients/verwaltung/default-client-scopes/roles-scope'|'add-roles '*) : ;;
  *) echo "Unerwarteter Aufruf: $*" >&2; exit 1 ;;
esac
EOF
chmod 700 "$temp/kcadm"
printf 'synthetisch\n' > "$temp/secret"
export KCADM="$temp/kcadm" AUFRUFE="$temp/aufrufe" VORHANDEN="$temp/vorhanden"
export KEYCLOAK_VERWALTUNG_SECRET_DATEI="$temp/secret" KEYCLOAK_SMTP_PASSWORT_DATEI="$temp/secret"
export SMTP_HOST=beispiel.invalid SMTP_PORT=587 SMTP_BENUTZER=test SMTP_ABSENDER=test
vorlage="$root/deploy/infomaniak/keycloak/verwaltung-einrichten-vorlage.sh"
bash "$vorlage" >/dev/null
[[ $(grep -c '^create clients/verwaltung/scope-mappings/realm ' "$AUFRUFE") == 7 ]]
[[ $(grep -c '^create clients/verwaltung/scope-mappings/clients/management ' "$AUFRUFE") == 3 ]]
: > "$AUFRUFE"
bash "$vorlage" >/dev/null
if grep -q '^create clients ' "$AUFRUFE"; then echo "Client erneut angelegt." >&2; exit 1; fi
echo "Neuanlage und bestehender Verwaltungsclient geprüft."

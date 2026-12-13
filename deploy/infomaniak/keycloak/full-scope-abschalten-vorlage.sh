#!/usr/bin/env bash
# kcadm muss bereits angemeldet sein; ohne --ausfuehren erfolgen keine Aufrufe.
set -Eeuo pipefail

kcadm=${KCADM:-/opt/keycloak/bin/kcadm.sh}
realm=${KC_REALM:-urinet-archiv}
ausfuehren=false
zurueck=false
snapshot=
while (($#)); do
  case $1 in
    --ausfuehren) ausfuehren=true; shift ;;
    --zurueck) zurueck=true; shift ;;
    --snapshot) (($# >= 2)) || { echo "Pfad für --snapshot fehlt." >&2; exit 2; }; snapshot=$2; shift 2 ;;
    *) echo "Aufruf: $0 --snapshot <Datei> [--ausfuehren] [--zurueck]" >&2; exit 2 ;;
  esac
done
[[ -n $snapshot ]] || { echo "Ein Snapshot-Pfad ausserhalb des Repos ist erforderlich." >&2; exit 2; }

if ! $ausfuehren; then
  if $zurueck; then
    echo "Trockenlauf: Full Scope beider Clients gemäss Snapshot wiederherstellen: $snapshot"
  else
    echo "Trockenlauf: Clients und Scope-Zuordnungen in $snapshot sichern, Rollen zuordnen und nach Bestätigung Full Scope abschalten."
  fi
  exit 0
fi

command -v jq >/dev/null || { echo "jq fehlt." >&2; exit 1; }
ordner=$(cd "$(dirname "$snapshot")" && pwd -P)
snapshot="$ordner/$(basename "$snapshot")"
for verzeichnis in "$(dirname "$0")" "."; do
  repo=$(git -C "$verzeichnis" rev-parse --show-toplevel 2>/dev/null || :)
  if [[ -n $repo && ( $snapshot == "$repo" || $snapshot == "$repo/"* ) ]]; then
    echo "Der Snapshot muss ausserhalb des Repos liegen." >&2
    exit 1
  fi
done
umask 077
arbeit=$(mktemp -d "${TMPDIR:-/tmp}/keycloak-full-scope.XXXXXX")
trap 'rm -rf -- "$arbeit"' EXIT
kc() { "$kcadm" "$@" -r "$realm" </dev/null; }

client_id() {
  kc get clients -q "clientId=$1" | jq -er --arg name "$1" '
    [.[] | select(.clientId == $name) | .id | select(type == "string" and length > 0)]
    | if length == 1 then .[0] else error("Client fehlt oder ist mehrdeutig") end'
}
full_scope_setzen() {
  local id=$1 wert=$2 name=$3
  kc update "clients/$id" -s "fullScopeAllowed=$wert"
  if ! kc get "clients/$id" | jq -e --arg id "$id" --argjson wert "$wert" \
    '.id == $id and .fullScopeAllowed == $wert' >/dev/null; then
    echo "Full Scope für Client $name (ID $id) nach der Änderung nicht bestätigt. Zuvor erfolgreich geändert: ${geaendert:-keiner}; auch der aktuelle Client kann geändert sein. Zustand prüfen und gegebenenfalls zurücksetzen." >&2
    return 1
  fi
  geaendert=$name
}
pwa=$(client_id archiv-pwa)
verwaltung=$(client_id archiv-verwaltung)
geaendert=

if $zurueck; then
  [[ -f $snapshot && ! -L $snapshot ]] || { echo "Snapshot fehlt oder ist ein symbolischer Link." >&2; exit 1; }
  jq -e --arg realm "$realm" --arg pwa "$pwa" --arg verwaltung "$verwaltung" '
    .realm == $realm and .clients["archiv-pwa"].client.id == $pwa and
    .clients["archiv-verwaltung"].client.id == $verwaltung and
    ([.clients[] | .client.fullScopeAllowed | type] | length == 2 and all(. == "boolean"))
  ' "$snapshot" >/dev/null || { echo "Snapshot passt nicht zu Realm und Clients." >&2; exit 1; }
  echo "Full Scope gemäss Snapshot wiederherstellen? Eingabe: ZURUECK"
  read -r bestaetigung
  [[ $bestaetigung == ZURUECK ]] || { echo "Abgebrochen." >&2; exit 1; }
  for name in archiv-pwa archiv-verwaltung; do
    id=$(jq -er --arg name "$name" '.clients[$name].client.id' "$snapshot")
    wert=$(jq -er --arg name "$name" '.clients[$name].client.fullScopeAllowed | tostring' "$snapshot")
    full_scope_setzen "$id" "$wert" "$name"
  done
  echo "Full Scope gemäss Snapshot wiederhergestellt; Rollenzuordnungen bleiben bestehen."
  exit 0
fi

[[ ! -e $snapshot && ! -L $snapshot ]] || { echo "Snapshot existiert bereits; neuen Pfad wählen." >&2; exit 1; }
for id in "$pwa" "$verwaltung"; do
  kc get "clients/$id/default-client-scopes" > "$arbeit/default-scopes.json"
  if ! jq -e 'type == "array" and any(.[]; .name == "roles")' "$arbeit/default-scopes.json" >/dev/null; then
    echo "Erforderlicher Default-Scope roles fehlt; Full Scope wurde nicht geändert." >&2
    exit 1
  fi
  if [[ $id == "$verwaltung" ]] && ! jq -e 'type == "array" and any(.[]; .name == "kc-admin-api")' "$arbeit/default-scopes.json" >/dev/null; then
    echo "Erforderlicher Default-Scope kc-admin-api fehlt; Full Scope wurde nicht geändert." >&2
    exit 1
  fi
done

for name in archiv-pwa archiv-verwaltung; do
  if [[ $name == archiv-pwa ]]; then id=$pwa; else id=$verwaltung; fi
  kc get "clients/$id" | jq -e --arg id "$id" --arg name "$name" '
    select(.id == $id and .clientId == $name and (.fullScopeAllowed | type == "boolean"))
    | {id, clientId, fullScopeAllowed}
  ' > "$arbeit/$name-client.json"
  kc get "clients/$id/scope-mappings" > "$arbeit/$name-mappings.json"
  jq -e 'type == "object"' "$arbeit/$name-mappings.json" >/dev/null
done
jq -n --arg realm "$realm" \
  --slurpfile pwa "$arbeit/archiv-pwa-client.json" --slurpfile pm "$arbeit/archiv-pwa-mappings.json" \
  --slurpfile verwaltung "$arbeit/archiv-verwaltung-client.json" --slurpfile vm "$arbeit/archiv-verwaltung-mappings.json" \
  '{realm:$realm, clients:{"archiv-pwa":{client:$pwa[0],scopeMappings:$pm[0]},
    "archiv-verwaltung":{client:$verwaltung[0],scopeMappings:$vm[0]}}}' > "$arbeit/snapshot.json"
# noclobber verhindert das Überschreiben eines vorhandenen Snapshots auch bei gleichzeitigem Aufruf.
( set -o noclobber; cat "$arbeit/snapshot.json" > "$snapshot" )
echo "Snapshot gesichert: $snapshot"
abbruch_nach_snapshot() {
  local status=$?
  local rueckweg
  trap - ERR
  printf -v rueckweg '%q ' "$0" --snapshot "$snapshot" --zurueck --ausfuehren
  echo "Abbruch nach dem Snapshot; Rollenzuordnungen können teilweise gesetzt sein. Snapshot: $snapshot" >&2
  echo "Rückweg-Befehl: $rueckweg" >&2
  exit "$status"
}
trap abbruch_nach_snapshot ERR

management=$(client_id realm-management)
for id in "$pwa" "$verwaltung"; do
  kc get "clients/$id/scope-mappings/realm" > "$arbeit/zuordnung.json"
  jq -e 'type == "array"' "$arbeit/zuordnung.json" >/dev/null
  for rolle in inhaber mitarbeiter treuhaender geschaeftsstelle "default-roles-$realm" uma_authorization offline_access; do
    if ! jq -e --arg rolle "$rolle" 'any(.[]; .name == $rolle)' "$arbeit/zuordnung.json" >/dev/null; then
      kc get "roles/$rolle" | jq -e --arg rolle "$rolle" '[select(.id and .name == $rolle) | {id, name}] | select(length == 1)' > "$arbeit/rolle.json"
      kc create "clients/$id/scope-mappings/realm" -f "$arbeit/rolle.json"
    fi
  done
done
kc get "clients/$verwaltung/scope-mappings/clients/$management" > "$arbeit/zuordnung.json"
jq -e 'type == "array"' "$arbeit/zuordnung.json" >/dev/null
for rolle in query-users view-users manage-users; do
  if ! jq -e --arg rolle "$rolle" 'any(.[]; .name == $rolle)' "$arbeit/zuordnung.json" >/dev/null; then
    kc get "clients/$management/roles/$rolle" | jq -e --arg rolle "$rolle" '[select(.id and .name == $rolle) | {id, name}] | select(length == 1)' > "$arbeit/rolle.json"
    kc create "clients/$verwaltung/scope-mappings/clients/$management" -f "$arbeit/rolle.json"
  fi
done

echo "Rollenzuordnungen gesetzt. Full Scope für beide Clients abschalten? Eingabe: ABSCHALTEN"
read -r bestaetigung
[[ $bestaetigung == ABSCHALTEN ]] || { echo "Abgebrochen; Full Scope wurde nicht abgeschaltet." >&2; exit 1; }
for name in archiv-pwa archiv-verwaltung; do
  if [[ $name == archiv-pwa ]]; then id=$pwa; else id=$verwaltung; fi
  full_scope_setzen "$id" false "$name"
done
echo "Full Scope abgeschaltet; neue Tokens und Dienstkonto prüfen."

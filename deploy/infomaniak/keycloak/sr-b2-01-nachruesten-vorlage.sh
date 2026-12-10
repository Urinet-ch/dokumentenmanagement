#!/usr/bin/env bash
# SR-B2-01: bestehenden Realm auf Stufe A an den Export angleichen (README «SR-B2-01: Realm auf Stufe A nachrüsten»).
# Aufruf über vorlage-ausfuehren.sh (kcadm ist dann angemeldet).
#   --pruefen  nur lesen: Exit 0 = nichts zu tun, Exit 10 = Änderungen nötig
#   (ohne)     angleichen, danach selbst nachprüfen: Exit 0 = fertig, Exit 1 = Rest offen
# Ändert nur: Token-/Offline-Einstellungen des Realms, offline_access in der Standardrolle, Scopes des Clients archiv-pwa,
# Einwilligungen (und damit Offline-Tokens) für archiv-pwa. Andere Clients und normale Sitzungen bleiben unberührt.
set -euo pipefail
kcadm=${KCADM:-/opt/keycloak/bin/kcadm.sh}
realm=${REALM:-urinet-archiv}
client=archiv-pwa
soll_default="acr basic email profile roles web-origins"
pruefen=false
[[ ${1:-} == --pruefen ]] && pruefen=true

kc() { "$kcadm" "$@" -r "$realm" </dev/null; }
liste() { tr ' ' '\n' <<<"$1" | sed '/^$/d' | sort | tr '\n' ' ' | sed 's/ $//'; }

client_id=$(kc get clients -q "clientId=$client" --fields id | jq -r '.[0].id // empty')
[[ -n $client_id ]] || { echo "Client $client nicht gefunden." >&2; exit 1; }

offen_ermitteln() {
  offen=()
  realm_ok=$("$kcadm" get "realms/$realm" </dev/null | jq -r '.revokeRefreshToken == true and .refreshTokenMaxReuse == 0
    and .offlineSessionIdleTimeout == 1800 and .offlineSessionMaxLifespanEnabled == true
    and .offlineSessionMaxLifespan == 2592000')
  [[ $realm_ok == true ]] || offen+=("realm-einstellungen")
  rolle_vorhanden=$(kc get "roles/default-roles-$realm/composites/realm" | jq -r 'any(.[]; .name == "offline_access")')
  [[ $rolle_vorhanden == false ]] || offen+=("standardrolle-offline_access")
  ist_default=$(kc get "clients/$client_id/default-client-scopes" | jq -r '.[].name' | tr '\n' ' ')
  ist_default=$(liste "$ist_default")
  [[ $ist_default == "$(liste "$soll_default")" ]] || offen+=("default-scopes($ist_default)")
  ist_optional=$(kc get "clients/$client_id/optional-client-scopes" | jq -r '.[].name' | tr '\n' ' ')
  [[ -z ${ist_optional// /} ]] || offen+=("optionale-scopes($(liste "$ist_optional"))")
  einwilligungen=()
  benutzer=$(kc get users --fields id --limit 100000 | jq -r '.[].id')
  while read -r uid; do
    [[ -n $uid ]] || continue
    einwilligung_vorhanden=$(kc get "users/$uid/consents" | jq -r --arg c "$client" 'any(.[]; .clientId == $c)')
    if [[ $einwilligung_vorhanden == true ]]; then
      einwilligungen+=("$uid")
    fi
  done <<<"$benutzer"
  (( ${#einwilligungen[@]} == 0 )) || offen+=("einwilligungen(${#einwilligungen[@]})")
  sitzungen=$(kc get "clients/$client_id/offline-sessions" | jq 'length')
  (( sitzungen == 0 )) || offen+=("offline-sitzungen($sitzungen)")
}

offen_ermitteln
if (( ${#offen[@]} == 0 )); then
  echo "SR-B2-01: nichts zu tun, Realm entspricht dem Export."
  exit 0
fi
echo "SR-B2-01 offen: ${offen[*]}"
$pruefen && exit 10

for punkt in "${offen[@]}"; do
  case $punkt in
    realm-einstellungen)
      "$kcadm" update "realms/$realm" </dev/null -s revokeRefreshToken=true -s refreshTokenMaxReuse=0 \
        -s offlineSessionIdleTimeout=1800 -s offlineSessionMaxLifespanEnabled=true -s offlineSessionMaxLifespan=2592000
      echo "erledigt: Realm-Einstellungen" ;;
    standardrolle-offline_access)
      kc remove-roles --rname "default-roles-$realm" --rolename offline_access
      echo "erledigt: offline_access aus der Standardrolle entfernt" ;;
    default-scopes*)
      scopes=$(kc get "clients/$client_id/default-client-scopes" | jq -r '.[] | "\(.id) \(.name)"')
      while read -r sid name; do
        [[ -n $sid ]] || continue
        [[ " $soll_default " == *" $name "* ]] || { kc delete "clients/$client_id/default-client-scopes/$sid"; echo "entfernt (default): $name"; }
      done <<<"$scopes"
      for name in $soll_default; do
        scope_vorhanden=$(kc get "clients/$client_id/default-client-scopes" | jq -r --arg n "$name" 'any(.[]; .name == $n)')
        if [[ $scope_vorhanden == false ]]; then
          sid=$(kc get client-scopes | jq -r --arg n "$name" '.[] | select(.name == $n) | .id')
          [[ -n $sid ]] || { echo "Client-Scope $name fehlt im Realm." >&2; exit 1; }
          kc update "clients/$client_id/default-client-scopes/$sid"
          echo "ergänzt (default): $name"
        fi
      done ;;
    optionale-scopes*)
      scopes=$(kc get "clients/$client_id/optional-client-scopes" | jq -r '.[] | "\(.id) \(.name)"')
      while read -r sid name; do
        [[ -n $sid ]] || continue
        kc delete "clients/$client_id/optional-client-scopes/$sid"
        echo "entfernt (optional): $name"
      done <<<"$scopes" ;;
    einwilligungen*)
      for uid in "${einwilligungen[@]}"; do kc delete "users/$uid/consents/$client"; done
      echo "erledigt: ${#einwilligungen[@]} Einwilligung(en) für $client widerrufen" ;;
    offline-sitzungen*) ;; # verschwinden mit dem Widerruf der Einwilligungen; Nachprüfung unten
  esac
done

offen_ermitteln
if (( ${#offen[@]} == 0 )); then
  echo "SR-B2-01: fertig, Nachprüfung ohne Befund."
  exit 0
fi
echo "SR-B2-01: nach dem Angleichen noch offen: ${offen[*]}" >&2
exit 1

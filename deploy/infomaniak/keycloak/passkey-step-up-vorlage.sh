#!/usr/bin/env bash
# Zieht den Passkey-Step-up für die Ausstellung von API-Tokens (Spec 01, Req 2.5, A14; Entscheid Fabian 22.12.2026;
# Quelle: deploy/keycloak/realm-export.json) auf einem bestehenden Realm nach; der Realm-Import wirkt nur beim ersten
# Start. Voraussetzung ist der Stand nach passkey-einrichten-vorlage.sh (Aufgabe 24.1). Wiederholbar.
#
#   passkey-step-up-vorlage.sh [--pruefen]
#
#   --pruefen  nur lesen; Exit 0 = nichts zu tun, Exit 10 = Änderungen nötig, Exit 1 = Fehler oder unerwarteter Zustand
#
# Ablauf: Der neue Browser-Flow entsteht vollständig unter einem Hilfsnamen, erst dann wird er mit einer einzigen
# Änderung des Realms gebunden; danach entfällt der alte Flow und die Hilfsnamen werden auf die Namen des Exports
# umbenannt. Zu keinem Zeitpunkt gilt eine Anmeldung ohne zweiten Faktor. Bricht ein Lauf ab, setzt der nächste am
# erkannten Zustand fort (ein noch nicht gebundener Hilfsflow wird verworfen und neu aufgebaut).
#
# Umgebung: KC_REALM (urinet-archiv), KCADM (/opt/keycloak/bin/kcadm.sh). kcadm muss für den Realm master angemeldet
# sein; benötigt wird jq. Exit 2 = Aufruf falsch.
set -euo pipefail

realm=${KC_REALM:-urinet-archiv}
kcadm=${KCADM:-/opt/keycloak/bin/kcadm.sh}
modus=anwenden

hilfe() { echo "Aufruf: passkey-step-up-vorlage.sh [--pruefen]" >&2; }
for argument in "$@"; do
  case $argument in
    --pruefen) modus=pruefen ;;
    -h | --hilfe) hilfe; exit 0 ;;
    *) hilfe; exit 2 ;;
  esac
done

abbruch() { echo "Abbruch: $*" >&2; exit 1; }
command -v jq >/dev/null || abbruch "jq fehlt; siehe deploy/infomaniak/keycloak/README.md (Abschnitt «Passkey-Realm nachrüsten»)."
[[ $realm =~ ^[A-Za-z0-9_-]+$ ]] || abbruch "KC_REALM enthält unzulässige Zeichen."

umask 077
arbeit=$(mktemp -d "${TMPDIR:-/tmp}/urinet-step-up.XXXXXX")
trap 'rm -rf -- "$arbeit"' EXIT

kc() {
  if ! "$kcadm" "$@" 2>"$arbeit/fehler"; then
    echo "Keycloak-Aufruf $1 $2 fehlgeschlagen: $(tail -n 1 "$arbeit/fehler")" >&2
    return 1
  fi
}

# ---- Soll-Werte (identisch zu deploy/keycloak/realm-export.json) -------------------------------------------------
oben=browser-totp-pflicht
step_up=browser-passkey-step-up
stufe1=browser-passkey-stufe-1
stufe2=browser-passkey-stufe-2
formulare=browser-totp-pflicht-formulare
otp=browser-passkey-otp
otp_konfig=otp-nur-ohne-passkey
loa1=api-token-loa-1
loa2=api-token-loa-2
loa1_alter=36000
hilfe_suffix=-neu
acr_karte='{"2":2}'

declare -A beschreibung=(
  [$oben]="Anmeldung im Browser: Cookie, Passkey oder Passwort und TOTP (Req 2.1, Spec 06 Req 10)"
  [$step_up]="Anmeldung und bedingter Passkey-Step-up"
  [$stufe1]="Gewöhnliche Anmeldung"
  [$stufe2]="Passkey für API-Token-Ausstellung"
  [$formulare]="Passkey oder Passwort mit TOTP"
  [$otp]="TOTP ausser nach Anmeldung mit Passkey"
)

flows_lesen() { kc get authentication/flows -r "$realm" > "$arbeit/flows.json"; }
flow_id() { jq -r --arg a "$1" '[.[] | select(.alias == $a) | .id][0] // ""' "$arbeit/flows.json"; }
ausfuehrungen() { kc get "authentication/flows/$1/executions" -r "$realm" > "$2"; }

# Form des Zielflows (wie OtpPruefung.passkeyStepUp in den Backend-Tests); $1 = Alias des obersten Flows.
ziel_form='length == 12
  and .[0].level == 0 and .[0].providerId == "auth-cookie" and .[0].requirement == "ALTERNATIVE"
  and .[1].level == 0 and .[1].authenticationFlow == true and .[1].requirement == "ALTERNATIVE"
  and .[2].level == 1 and .[2].authenticationFlow == true and .[2].requirement == "CONDITIONAL"
  and .[3].level == 2 and .[3].providerId == "conditional-level-of-authentication" and .[3].requirement == "REQUIRED"
  and .[4].level == 2 and .[4].authenticationFlow == true and .[4].requirement == "REQUIRED"
  and .[5].level == 3 and .[5].providerId == "auth-username-password-form" and .[5].requirement == "REQUIRED"
  and .[6].level == 3 and .[6].authenticationFlow == true and .[6].requirement == "CONDITIONAL"
  and .[7].level == 4 and .[7].providerId == "conditional-credential" and .[7].requirement == "REQUIRED"
  and .[8].level == 4 and .[8].providerId == "auth-otp-form" and .[8].requirement == "REQUIRED"
  and .[9].level == 1 and .[9].authenticationFlow == true and .[9].requirement == "CONDITIONAL"
  and .[10].level == 2 and .[10].providerId == "conditional-level-of-authentication" and .[10].requirement == "REQUIRED"
  and .[11].level == 2 and .[11].providerId == "webauthn-authenticator-passwordless" and .[11].requirement == "REQUIRED"'

# Stand nach Aufgabe 24.1 (passkey-einrichten-vorlage.sh).
alt_form='length == 6
  and .[0].level == 0 and .[0].providerId == "auth-cookie" and .[0].requirement == "ALTERNATIVE"
  and .[1].level == 0 and .[1].authenticationFlow == true and .[1].requirement == "ALTERNATIVE"
  and .[2].level == 1 and .[2].providerId == "auth-username-password-form" and .[2].requirement == "REQUIRED"
  and .[3].level == 1 and .[3].authenticationFlow == true and .[3].requirement == "CONDITIONAL"
  and .[4].level == 2 and .[4].providerId == "conditional-credential" and .[4].requirement == "REQUIRED"
  and .[5].level == 2 and .[5].providerId == "auth-otp-form" and .[5].requirement == "REQUIRED"'

konfig_soll() { # <Ausführungen-Datei> <Index> <jq-Bedingung auf die Konfiguration>
  local id
  id=$(jq -r --argjson i "$2" '.[$i].authenticationConfig // ""' "$1")
  [[ -n $id ]] || return 1
  kc get "authentication/config/$id" -r "$realm" | jq -e "$3" >/dev/null
}

ist_ziel() { # <Alias des obersten Flows> <Namen-Suffix der Teilflows formulare/otp und der OTP-Konfiguration>
  local datei="$arbeit/ziel.json" s=$2
  ausfuehrungen "$1" "$datei" || return 1
  jq -e "$ziel_form" "$datei" >/dev/null || return 1
  jq -e --arg a "$step_up" --arg b "$stufe1" --arg c "$formulare$s" --arg d "$otp$s" --arg e "$stufe2" \
    '.[1].displayName == $a and .[2].displayName == $b and .[4].displayName == $c and .[6].displayName == $d
     and .[9].displayName == $e' "$datei" >/dev/null || return 1
  konfig_soll "$datei" 3 ".alias == \"$loa1\" and .config == {\"loa-condition-level\": \"1\", \"loa-max-age\": \"$loa1_alter\"}" &&
    konfig_soll "$datei" 7 ".alias == \"$otp_konfig$s\" and .config == {credentials: \"webauthn-passwordless\", included: \"false\"}" &&
    konfig_soll "$datei" 10 ".alias == \"$loa2\" and .config == {\"loa-condition-level\": \"2\", \"loa-max-age\": \"0\"}"
}

ist_alt() {
  local datei="$arbeit/alt.json"
  ausfuehrungen "$oben" "$datei" || return 1
  jq -e "$alt_form" "$datei" >/dev/null &&
    jq -e --arg c "$formulare" --arg d "$otp" '.[1].displayName == $c and .[3].displayName == $d' "$datei" >/dev/null &&
    konfig_soll "$datei" 4 '.config == {credentials: "webauthn-passwordless", included: "false"}'
}

# ---- Bausteine ---------------------------------------------------------------------------------------------------
ausfuehrung_anlegen() { # <Flow> <Provider> <Anforderung> <Priorität> [Konfig-Alias Konfig-JSON]
  kc create "authentication/flows/$1/executions/execution" -r "$realm" -s "provider=$2" >/dev/null
  ausfuehrungen "$1" "$arbeit/a.json"
  local id
  id=$(jq -r --arg p "$2" '[.[] | select(.level == 0 and .providerId == $p)] | last | .id' "$arbeit/a.json")
  setzen "$1" "$id" "$3" "$4"
  if (($# == 6)); then
    jq -n --arg alias "$5" --argjson config "$6" '{alias: $alias, config: $config}' > "$arbeit/k.json"
    kc create "authentication/executions/$id/config" -r "$realm" -f "$arbeit/k.json" >/dev/null
  fi
}

teilflow_anlegen() { # <Elternflow> <Alias> <Anforderung> <Priorität> <Beschreibung>
  kc create "authentication/flows/$1/executions/flow" -r "$realm" \
    -s "alias=$2" -s type=basic-flow -s "description=$5" >/dev/null
  ausfuehrungen "$1" "$arbeit/a.json"
  local id
  id=$(jq -r --arg a "$2" '.[] | select(.level == 0 and .displayName == $a) | .id' "$arbeit/a.json")
  setzen "$1" "$id" "$3" "$4"
}

setzen() { # <Flow> <Ausführungs-ID> <Anforderung> <Priorität>
  jq -n --arg id "$2" --arg anf "$3" --argjson prio "$4" '{id: $id, requirement: $anf, priority: $prio}' > "$arbeit/s.json"
  kc update "authentication/flows/$1/executions" -r "$realm" -f "$arbeit/s.json" >/dev/null
}

# Teilflows fehlen in authentication/flows; ihre ID steht in den Ausführungen des obersten Flows.
umbenennen() { # <alter Alias> <neuer Alias> <oberster Flow>
  local id
  flows_lesen
  if [[ $1 == "$3" ]]; then
    id=$(flow_id "$1")
  else
    ausfuehrungen "$3" "$arbeit/r.json"
    id=$(jq -r --arg a "$1" '[.[] | select(.authenticationFlow == true and .displayName == $a) | .flowId][0] // ""' "$arbeit/r.json")
  fi
  [[ -n $id ]] || return 0
  kc get "authentication/flows/$id" -r "$realm" | jq --arg a "$2" '{alias: $a, description, providerId, topLevel, builtIn}' \
    > "$arbeit/f.json"
  kc update "authentication/flows/$id" -r "$realm" -f "$arbeit/f.json" >/dev/null
  echo "Angepasst: Flow $1 heisst jetzt $2"
}

konfig_umbenennen() { # <alter Alias> <neuer Alias>
  local datei="$arbeit/u.json" id
  ausfuehrungen "$oben" "$datei"
  id=$(jq -r '.[7].authenticationConfig // ""' "$datei")
  [[ -n $id ]] || abbruch "Die Konfiguration der TOTP-Bedingung fehlt; manuell prüfen."
  kc get "authentication/config/$id" -r "$realm" > "$arbeit/k.json"
  jq -e --arg a "$1" '.alias == $a' "$arbeit/k.json" >/dev/null || return 0
  jq --arg a "$2" '.alias = $a' "$arbeit/k.json" > "$arbeit/k2.json"
  kc update "authentication/config/$id" -r "$realm" -f "$arbeit/k2.json" >/dev/null
  echo "Angepasst: Konfiguration $1 heisst jetzt $2"
}

neu_aufbauen() {
  local s=$hilfe_suffix neu=$oben$hilfe_suffix
  kc create authentication/flows -r "$realm" -s "alias=$neu" -s providerId=basic-flow -s topLevel=true \
    -s builtIn=false -s "description=${beschreibung[$oben]}" >/dev/null
  ausfuehrung_anlegen "$neu" auth-cookie ALTERNATIVE 10
  teilflow_anlegen "$neu" "$step_up" ALTERNATIVE 20 "${beschreibung[$step_up]}"
  teilflow_anlegen "$step_up" "$stufe1" CONDITIONAL 10 "${beschreibung[$stufe1]}"
  teilflow_anlegen "$step_up" "$stufe2" CONDITIONAL 20 "${beschreibung[$stufe2]}"
  ausfuehrung_anlegen "$stufe1" conditional-level-of-authentication REQUIRED 10 "$loa1" \
    "{\"loa-condition-level\": \"1\", \"loa-max-age\": \"$loa1_alter\"}"
  teilflow_anlegen "$stufe1" "$formulare$s" REQUIRED 20 "${beschreibung[$formulare]}"
  ausfuehrung_anlegen "$formulare$s" auth-username-password-form REQUIRED 10
  teilflow_anlegen "$formulare$s" "$otp$s" CONDITIONAL 20 "${beschreibung[$otp]}"
  ausfuehrung_anlegen "$otp$s" conditional-credential REQUIRED 10 "$otp_konfig$s" \
    '{"credentials": "webauthn-passwordless", "included": "false"}'
  ausfuehrung_anlegen "$otp$s" auth-otp-form REQUIRED 20
  ausfuehrung_anlegen "$stufe2" conditional-level-of-authentication REQUIRED 10 "$loa2" \
    '{"loa-condition-level": "2", "loa-max-age": "0"}'
  ausfuehrung_anlegen "$stufe2" webauthn-authenticator-passwordless REQUIRED 20
  ist_ziel "$neu" "$s" || abbruch "Der neu aufgebaute Flow $neu hat nicht die erwartete Form; er ist nicht gebunden, manuell prüfen."
  echo "Angepasst: Flow $neu vollständig aufgebaut (noch nicht gebunden)"
}

# Kein Client und kein Identity Provider darf den alten Browser-Flow direkt binden (er wird ersetzt).
bindungen_pruefen() {
  local alt_id
  alt_id=$(flow_id "$oben")
  [[ -n $alt_id ]] || return 0
  kc get clients -r "$realm" --fields clientId,authenticationFlowBindingOverrides > "$arbeit/clients.json"
  jq -e --arg id "$alt_id" 'all(.[]; (.authenticationFlowBindingOverrides // {}) | all(.[]; . != $id))' \
    "$arbeit/clients.json" >/dev/null || abbruch "Ein Client bindet $oben direkt; manuell prüfen."
  kc get identity-provider/instances -r "$realm" > "$arbeit/idp.json"
  jq -e --arg a "$oben" 'all(.[]; .firstBrokerLoginFlowAlias != $a and (.postBrokerLoginFlowAlias // "") != $a)' \
    "$arbeit/idp.json" >/dev/null || abbruch "Ein Identity Provider verwendet $oben; manuell prüfen."
}

# ---- Schritt Flow ------------------------------------------------------------------------------------------------
abweichungen=0
melden() { abweichungen=$((abweichungen + 1)); echo "Abweichung: $*"; }

schritt_flow() {
  local neu=$oben$hilfe_suffix gebunden
  kc get "realms/$realm" > "$arbeit/realm.json"
  gebunden=$(jq -r '.browserFlow' "$arbeit/realm.json")
  flows_lesen
  if [[ $gebunden == "$oben" ]] && [[ -z $(flow_id "$neu") ]] && ist_ziel "$oben" ""; then
    return 0
  fi
  if [[ $gebunden == "$oben" ]]; then
    ist_alt || ist_ziel "$oben" "" ||
      abbruch "Der Flow $oben hat weder den Stand nach Aufgabe 24.1 noch den Step-up-Stand; zuerst passkey-einrichten-vorlage.sh, sonst manuell prüfen."
    if ist_ziel "$oben" ""; then
      # Nur ein übriggebliebener, ungebundener Hilfsflow.
      melden "ungebundener Hilfsflow $neu vorhanden"
      [[ $modus == pruefen ]] && return 0
      kc delete "authentication/flows/$(flow_id "$neu")" -r "$realm"
      echo "Angepasst: ungebundener Hilfsflow $neu entfernt"
      return 0
    fi
    melden "Browser-Flow $oben ohne Passkey-Step-up"
    [[ $modus == pruefen ]] && return 0
    bindungen_pruefen
    if [[ -n $(flow_id "$neu") ]]; then
      kc delete "authentication/flows/$(flow_id "$neu")" -r "$realm"
      echo "Angepasst: unvollständigen, ungebundenen Hilfsflow $neu verworfen"
      flows_lesen
    fi
    for alias in "$step_up" "$stufe1" "$stufe2" "$formulare$hilfe_suffix" "$otp$hilfe_suffix"; do
      ! "$kcadm" get "authentication/flows/$alias/executions" -r "$realm" >/dev/null 2>&1 || abbruch "Ein Flow $alias besteht bereits ausserhalb des Hilfsflows; manuell prüfen."
    done
    neu_aufbauen
    kc update "realms/$realm" -s "browserFlow=$neu" >/dev/null
    echo "Angepasst: Realm bindet den Browser-Flow $neu"
    gebunden=$neu
    flows_lesen
  elif [[ $gebunden != "$neu" ]]; then
    abbruch "Der Realm verwendet browserFlow $gebunden; erwartet $oben oder $neu. Manuell prüfen."
  else
    melden "Umstellung auf $oben nicht abgeschlossen"
    [[ $modus == pruefen ]] && return 0
  fi
  # Gebunden ist der Hilfsflow: alten Flow entfernen, dann auf die Namen des Exports umbenennen.
  ausfuehrungen "$neu" "$arbeit/gebunden.json"
  jq -e "$ziel_form" "$arbeit/gebunden.json" >/dev/null ||
    abbruch "Der gebundene Flow $neu hat nicht die erwartete Form; manuell prüfen."
  if [[ -n $(flow_id "$oben") ]]; then
    bindungen_pruefen
    kc delete "authentication/flows/$(flow_id "$oben")" -r "$realm"
    echo "Angepasst: alter Browser-Flow $oben entfernt"
  fi
  umbenennen "$formulare$hilfe_suffix" "$formulare" "$neu"
  umbenennen "$otp$hilfe_suffix" "$otp" "$neu"
  umbenennen "$neu" "$oben" "$neu"
  konfig_umbenennen "$otp_konfig$hilfe_suffix" "$otp_konfig"
  kc get "realms/$realm" --fields browserFlow | jq -e --arg a "$oben" '.browserFlow == $a' >/dev/null ||
    abbruch "Nach dem Umbenennen bindet der Realm nicht $oben; manuell prüfen."
}

# ---- Schritt Client archiv-pwa: acr-Zuordnung und Scope acr ---------------------------------------------------------
schritt_client() {
  kc get clients -r "$realm" -q clientId=archiv-pwa > "$arbeit/pwa.json"
  local id
  id=$(jq -er '[.[] | select(.clientId == "archiv-pwa") | .id] | if length == 1 then .[0] else error("mehrdeutig") end' \
    "$arbeit/pwa.json") || abbruch "Der Client archiv-pwa fehlt oder ist nicht eindeutig."
  # Nur Keycloak setzt acr aus der erreichten Stufe; ein eigener Mapper auf den Claim würde den Step-up aushebeln.
  local fremd scope_id
  fremd=$(jq -r '[.[0].protocolMappers // [] | .[] | select(.config["claim.name"] == "acr") | "archiv-pwa/" + .name] | join(", ")' \
    "$arbeit/pwa.json")
  kc get "clients/$id/default-client-scopes" -r "$realm" > "$arbeit/scopes.json"
  kc get "clients/$id/optional-client-scopes" -r "$realm" > "$arbeit/optional.json"
  for scope_id in $(jq -r '.[].id' "$arbeit/scopes.json" "$arbeit/optional.json"); do
    [[ $scope_id =~ ^[A-Za-z0-9-]+$ ]] || abbruch "Unerwartete Scope-ID bei archiv-pwa."
    kc get "client-scopes/$scope_id" -r "$realm" > "$arbeit/scope.json"
    fremd+=$(jq -r '[.protocolMappers // [] | .[] | select(.config["claim.name"] == "acr") | ", Scope " + $n + "/" + .name] | join("")' \
      --arg n "$(jq -r .name "$arbeit/scope.json")" "$arbeit/scope.json")
  done
  [[ -z $fremd ]] || abbruch "Eigene Mapper auf den Claim acr gefunden (${fremd#, }); nichts geändert, manuell prüfen."
  if ! jq -e --arg k "$acr_karte" '.[0].attributes["acr.loa.map"] == $k' "$arbeit/pwa.json" >/dev/null; then
    melden "archiv-pwa: acr.loa.map"
    if [[ $modus == anwenden ]]; then
      jq -n --arg k "$acr_karte" '{attributes: {"acr.loa.map": $k}}' > "$arbeit/c.json"
      kc update "clients/$id" -r "$realm" -f "$arbeit/c.json" >/dev/null
      echo "Angepasst: archiv-pwa meldet die Passkey-Stufe als acr 2"
    fi
  fi
  if ! jq -e 'any(.[]; .name == "acr")' "$arbeit/scopes.json" >/dev/null; then
    melden "archiv-pwa: Standard-Scope acr"
    if [[ $modus == anwenden ]]; then
      local scope
      scope=$(kc get client-scopes -r "$realm" | jq -er '[.[] | select(.name == "acr") | .id] | if length == 1 then .[0] else error("fehlt") end') ||
        abbruch "Der Client-Scope acr fehlt im Realm; manuell prüfen."
      kc update "clients/$id/default-client-scopes/$scope" -r "$realm" >/dev/null
      echo "Angepasst: archiv-pwa erhält den Standard-Scope acr"
    fi
  fi
}

# ---- Schritt Required Action (Passkey registrieren) ----------------------------------------------------------------
schritt_aktion() {
  kc get authentication/required-actions -r "$realm" > "$arbeit/aktionen.json"
  jq -e 'any(.[]; .alias == "webauthn-register-passwordless" and .enabled == true)' "$arbeit/aktionen.json" >/dev/null ||
    abbruch "Die Required Action webauthn-register-passwordless ist nicht aktiv; zuerst passkey-einrichten-vorlage.sh ausführen."
}

lauf() {
  abweichungen=0
  schritt_aktion
  schritt_client
  schritt_flow
}

if ! "$kcadm" get "realms/$realm" --fields realm >/dev/null 2>"$arbeit/fehler"; then
  abbruch "Der Realm $realm ist nicht lesbar; Anmeldung (kcadm config credentials, Realm master) und KC_REALM prüfen: $(tail -n 1 "$arbeit/fehler")"
fi

if [[ $modus == pruefen ]]; then
  lauf
  if (( abweichungen == 0 )); then echo "Passkey-Step-up: nichts zu tun."; exit 0; fi
  echo "Passkey-Step-up: $abweichungen Abweichung(en); Einrichtung ohne --pruefen ausführen."
  exit 10
fi

# Probelauf ohne Änderung: Bricht er ab, ist nichts verändert.
modus=pruefen
lauf > /dev/null
modus=anwenden
lauf
modus=pruefen
lauf > "$arbeit/nachpruefung"
if (( abweichungen != 0 )); then
  cat "$arbeit/nachpruefung" >&2
  abbruch "Nachprüfung meldet $abweichungen Abweichung(en)."
fi
echo "Passkey-Step-up eingerichtet und nachgeprüft."

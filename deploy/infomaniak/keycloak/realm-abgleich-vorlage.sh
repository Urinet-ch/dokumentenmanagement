#!/usr/bin/env bash
# Rein lesender Abgleich; kcadm ist über vorlage-ausfuehren.sh angemeldet.
set -euo pipefail

soll="$(dirname "$0")/../../keycloak/realm-export.json"
realm=${KC_REALM:-urinet-archiv}
kcadm=${KCADM:-/opt/keycloak/bin/kcadm.sh}
while (($#)); do
  case $1 in
    --soll)
      (($# >= 2)) && [[ -n $2 ]] || { echo "Aufruf: --soll <Realm-Datei>" >&2; exit 2; }
      soll=$2
      shift 2 ;;
    *) echo "Aufruf: realm-abgleich-vorlage.sh [--soll <Realm-Datei>]" >&2; exit 2 ;;
  esac
done

abbruch() { echo "Abbruch: $*" >&2; exit 3; }
command -v jq >/dev/null || abbruch "jq fehlt."
[[ $realm =~ ^[A-Za-z0-9_-]+$ ]] || abbruch "Realm-Name ungültig."
[[ -r $soll ]] || abbruch "Realm-Datei nicht lesbar."

umask 077
arbeit=$(mktemp -d "${TMPDIR:-/tmp}/realm-abgleich.XXXXXX")
trap 'rm -rf -- "$arbeit"' EXIT

# Keycloak-Fehler können Betriebsdaten enthalten und werden daher nicht ausgegeben.
kc() {
  "$kcadm" get "$@" </dev/null 2>/dev/null || abbruch "Keycloak-Abfrage fehlgeschlagen; Anmeldung und Erreichbarkeit prüfen."
}

if ! jq -e --arg realm "$realm" '. as $d |
  .realm == $realm and
  (.clients | type == "array") and (.requiredActions | type == "array") and
  (.authenticationFlows | type == "array") and
  (["archiv-pwa", "archiv-verwaltung"] | all(. as $name |
    [$d.clients[] | select(.clientId == $name)] | length == 1)) and
  (.components["org.keycloak.userprofile.UserProfileProvider"][0].config["kc.user.profile.config"][0] | type == "string")
' "$soll" >/dev/null 2>&1; then
  abbruch "Realm-Datei ungültig oder für einen anderen Realm."
fi
if jq -e '[.clients[] | select(.clientId == "archiv-pwa" or .clientId == "archiv-verwaltung") |
  .redirectUris[]?, .webOrigins[]? | select(contains("${ARCHIV_BASIS_URL}"))] | length > 0' "$soll" >/dev/null; then
  [[ -n ${ARCHIV_BASIS_URL:-} ]] || abbruch "ARCHIV_BASIS_URL fehlt für den Platzhaltervergleich."
fi

# SMTP wird sofort auf drei Wahrheitswerte reduziert; ein Passwort wird nicht gespeichert.
if ! kc "realms/$realm" --fields registrationAllowed,loginWithEmailAllowed,bruteForceProtected,sslRequired,passwordPolicy,smtpServer,browserFlow,directGrantFlow,resetCredentialsFlow,otpPolicyType,otpPolicyAlgorithm,otpPolicyDigits,otpPolicyPeriod,otpPolicyLookAheadWindow,otpPolicyCodeReusable,webAuthnPolicyPasswordlessRpEntityName,webAuthnPolicyPasswordlessRpId,webAuthnPolicyPasswordlessAttestationConveyancePreference,webAuthnPolicyPasswordlessResidentKey,webAuthnPolicyPasswordlessUserVerificationRequirement,webAuthnPolicyPasswordlessPasskeysEnabled,webAuthnPolicyPasswordlessMediation |
  jq -e '{registrationAllowed,loginWithEmailAllowed,bruteForceProtected,sslRequired,passwordPolicy,
    browserFlow,directGrantFlow,resetCredentialsFlow,otpPolicyType,otpPolicyAlgorithm,otpPolicyDigits,
    otpPolicyPeriod,otpPolicyLookAheadWindow,otpPolicyCodeReusable,webAuthnPolicyPasswordlessRpEntityName,
    webAuthnPolicyPasswordlessRpId,webAuthnPolicyPasswordlessAttestationConveyancePreference,
    webAuthnPolicyPasswordlessResidentKey,webAuthnPolicyPasswordlessUserVerificationRequirement,
    webAuthnPolicyPasswordlessPasskeysEnabled,webAuthnPolicyPasswordlessMediation,
    smtpServer: {host: ((.smtpServer.host // "") | length > 0),
      from: ((.smtpServer.from // "") | length > 0),
      auth: (.smtpServer.auth == true or .smtpServer.auth == "true")}}' > "$arbeit/realm.json" 2>/dev/null; then
  abbruch "Realm-Antwort ungültig."
fi
kc events/config -r "$realm" > "$arbeit/events.json"
kc clients -r "$realm" -q max=10000 --fields id,clientId,redirectUris,webOrigins,fullScopeAllowed,publicClient,standardFlowEnabled,directAccessGrantsEnabled > "$arbeit/clients.json"
for client in archiv-pwa archiv-verwaltung; do
  client_id=$(jq -r --arg client "$client" \
    '[.[] | select(.clientId == $client)] | if length == 1 then .[0].id else "" end' \
    "$arbeit/clients.json") || abbruch "Client-Antwort ist nicht auswertbar."
  if [[ -n $client_id ]]; then
    kc "clients/$client_id/scope-mappings/realm" -r "$realm" --fields name > "$arbeit/$client-rollen.json"
  else
    printf '[]\n' > "$arbeit/$client-rollen.json"
  fi
done
client_id=$(jq -r '[.[] | select(.clientId == "archiv-pwa")] | if length == 1 then .[0].id else "" end' \
  "$arbeit/clients.json") || abbruch "Client-Antwort ist nicht auswertbar."
if [[ -n $client_id ]]; then
  kc "clients/$client_id/protocol-mappers/models" -r "$realm" --fields name,protocolMapper,config \
    > "$arbeit/archiv-pwa-mapper.json"
else
  printf '[]\n' > "$arbeit/archiv-pwa-mapper.json"
fi
kc authentication/required-actions -r "$realm" > "$arbeit/aktionen.json"
kc users/profile -r "$realm" > "$arbeit/profil.json"
kc roles -r "$realm" -q max=10000 --fields name > "$arbeit/rollen.json"
kc authentication/flows -r "$realm" --fields alias,builtIn > "$arbeit/flows.json"

if ! jq -n -r --slurpfile soll "$soll" --slurpfile realm "$arbeit/realm.json" \
  --slurpfile events "$arbeit/events.json" --slurpfile clients "$arbeit/clients.json" \
  --slurpfile aktionen "$arbeit/aktionen.json" --slurpfile profil "$arbeit/profil.json" \
  --slurpfile rollen "$arbeit/rollen.json" --slurpfile flows "$arbeit/flows.json" \
  --slurpfile pwa_rollen "$arbeit/archiv-pwa-rollen.json" \
  --slurpfile verwaltung_rollen "$arbeit/archiv-verwaltung-rollen.json" \
  --slurpfile pwa_mapper "$arbeit/archiv-pwa-mapper.json" '
  def einzeln: if length == 1 then .[0] else {} end;
  def wert: if type == "boolean" then tostring elif . == null then "nicht verfügbar" else "gesetzt" end;
  def ergebnis($name; $a; $b):
    [$name, (if $a != null and $a == $b then "gleich" else "abweichend" end),
     ("Soll: " + ($a | wert)), ("Ist: " + ($b | wert))] | join(" | ");
  def menge($name; $a; $b):
    [$name, (if ($a | type) == "array" and ($b | type) == "array" and
      ($a | sort) == ($b | sort) then "gleich" else "abweichend" end),
      ("Soll: " + (if ($a | type) == "array" then ($a | length | tostring) else "nicht verfügbar" end)),
      ("Ist: " + (if ($b | type) == "array" then ($b | length | tostring) else "nicht verfügbar" end))] | join(" | ");
  def urls: if type == "array" then map(if type == "string" then
    split("${ARCHIV_BASIS_URL}") | join(env.ARCHIV_BASIS_URL // "") else . end) else . end;
  def smtp($s): {host: (($s.host // "") | length > 0), from: (($s.from // "") | length > 0),
    auth: ($s.auth == true or $s.auth == "true")};
  def mandant_profil($p): {
    single: (if $p | has("multivalued") then $p.multivalued == false else null end),
    required: (if $p.required.roles | type == "array" then ($p.required.roles | sort) else null end),
    validations: $p.validations,
    permissions: {
      view: (if $p.permissions.view | type == "array" then ($p.permissions.view | sort) else null end),
      edit: (if $p.permissions.edit | type == "array" then ($p.permissions.edit | sort) else null end)
    }
  };
  def mandant_mapper($items):
    [$items[] | select(.name == "mandant") |
      {protocolMapper, userAttribute: .config["user.attribute"], claim: .config["claim.name"],
       jsonType: .config["jsonType.label"], access: .config["access.token.claim"],
       id: .config["id.token.claim"], multi: .config.multivalued}];
  $soll[0] as $s | $realm[0] as $r |
  if ($events[0] | type) != "object" or ($clients[0] | type) != "array" or
     ($aktionen[0] | type) != "array" or ($profil[0].attributes | type) != "array" or
     ($rollen[0] | type) != "array" or ($flows[0] | type) != "array" or
     ($pwa_rollen[0] | type) != "array" or ($verwaltung_rollen[0] | type) != "array" or
     ($pwa_mapper[0] | type) != "array" or
     ($clients[0] | length) >= 10000 or ($rollen[0] | length) >= 10000
  then error("Antwortformat") else . end |
  ($s.components["org.keycloak.userprofile.UserProfileProvider"][0].config["kc.user.profile.config"][0] | fromjson |
    [.attributes[] | select(.name == "mandant")] | einzeln) as $sp |
  ([$profil[0].attributes[] | select(.name == "mandant")] | einzeln) as $ip |
  (
    (["archiv-pwa", "archiv-verwaltung"][] as $name |
      ([$s.clients[] | select(.clientId == $name)] | einzeln) as $sc |
      ([$clients[0][] | select(.clientId == $name)] | einzeln) as $ic |
      ergebnis("Client " + $name + " vorhanden"; ($sc.clientId == $name); ($ic.clientId == $name)),
      (["redirectUris", "webOrigins"][] as $feld |
        menge("Client " + $name + " " + $feld; (($sc[$feld] // []) | urls); ($ic[$feld] // []))),
      (["fullScopeAllowed", "publicClient", "standardFlowEnabled", "directAccessGrantsEnabled"][] as $feld |
        ergebnis("Client " + $name + " " + $feld; $sc[$feld]; $ic[$feld]))),
    (["VERIFY_EMAIL", "UPDATE_PASSWORD", "CONFIGURE_TOTP", "webauthn-register-passwordless"][] as $name |
      ([$s.requiredActions[] | select(.alias == $name)] | einzeln) as $sa |
      ([$aktionen[0][] | select(.alias == $name)] | einzeln) as $ia |
    ergebnis("Required Action " + $name + " enabled"; $sa.enabled; $ia.enabled),
    if $name == "CONFIGURE_TOTP" then
      ergebnis("Required Action " + $name + " defaultAction"; $sa.defaultAction; $ia.defaultAction)
    elif $name == "webauthn-register-passwordless" then
      ergebnis("Required Action " + $name + " defaultAction"; $sa.defaultAction; $ia.defaultAction)
    else empty end),
    (["registrationAllowed", "loginWithEmailAllowed", "bruteForceProtected", "sslRequired", "passwordPolicy",
    "browserFlow", "directGrantFlow", "resetCredentialsFlow", "otpPolicyType", "otpPolicyAlgorithm",
    "otpPolicyDigits", "otpPolicyPeriod", "otpPolicyLookAheadWindow", "otpPolicyCodeReusable",
    "webAuthnPolicyPasswordlessRpEntityName", "webAuthnPolicyPasswordlessRpId",
    "webAuthnPolicyPasswordlessAttestationConveyancePreference", "webAuthnPolicyPasswordlessResidentKey",
    "webAuthnPolicyPasswordlessUserVerificationRequirement", "webAuthnPolicyPasswordlessPasskeysEnabled",
    "webAuthnPolicyPasswordlessMediation"][] as $feld |
      ergebnis("Realm " + $feld; $s[$feld]; $r[$feld])),
    ergebnis("Realm eventsEnabled"; $s.eventsEnabled; $events[0].eventsEnabled),
    menge("Realm enabledEventTypes"; $s.enabledEventTypes; $events[0].enabledEventTypes),
    (smtp($s.smtpServer // {}) as $ss |
      ["host", "from", "auth"][] as $feld | ergebnis("SMTP " + $feld + " gesetzt"; $ss[$feld]; $r.smtpServer[$feld])),
    ergebnis("Profil mandant Einzelwert"; (mandant_profil($sp)).single; (mandant_profil($ip)).single),
    ergebnis("Profil mandant Pflicht für admin";
      (if $sp.required.roles | type == "array" then ($sp.required.roles | index("admin") != null) else null end);
      (if $ip.required.roles | type == "array" then ($ip.required.roles | index("admin") != null) else null end)),
    ergebnis("Profil mandant Validierung"; $sp.validations; $ip.validations),
    ergebnis("Profil mandant Berechtigungen"; (mandant_profil($sp)).permissions; (mandant_profil($ip)).permissions),
    ergebnis("Client archiv-pwa Mandant-Tokenabbildung";
      mandant_mapper($s.clients[] | select(.clientId == "archiv-pwa") | .protocolMappers // []);
      mandant_mapper($pwa_mapper[0])),
    (["inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"][] as $name |
      ergebnis("Rolle " + $name; (any($s.roles.realm[]; .name == $name)); (any($rollen[0][]; .name == $name)))),
    (["archiv-pwa", "archiv-verwaltung"][] as $name |
      (if $name == "archiv-pwa" then $pwa_rollen[0] else $verwaltung_rollen[0] end) as $zugeordnet |
      menge("Client " + $name + " Archiv-Rollen";
        [$s.scopeMappings[] | select(.client == $name) | .roles[]];
        [$zugeordnet[].name])),
    menge("Authentifizierungsflows (eigene Aliasse)";
      [$s.authenticationFlows[] | select(.builtIn == false) | .alias];
      [$flows[0][] | select(.builtIn == false) | .alias])
  )
' > "$arbeit/ausgabe" 2>/dev/null; then
  abbruch "Antworten oder Realm-Datei sind nicht auswertbar."
fi
cat "$arbeit/ausgabe"
if grep -q ' | abweichend | ' "$arbeit/ausgabe"; then exit 1; fi

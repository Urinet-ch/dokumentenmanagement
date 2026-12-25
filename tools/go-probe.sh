#!/usr/bin/env bash
# Öffentliche Liveness belegt keine Readiness; deren öffentliche Sperre wird geprüft.
set -o pipefail

json=false
zeitgrenze=8
fehler=0
ergebnisse='[]'

while (($#)); do
  case $1 in
    --json) json=true; shift ;;
    --zeitgrenze)
      if (($# < 2)) || [[ ! $2 =~ ^[1-9][0-9]{0,3}$ ]]; then
        printf '%s\n' 'FEHLT: --zeitgrenze verlangt eine positive Sekundenzahl bis 9999.' >&2
        exit 2
      fi
      zeitgrenze=$2
      shift 2
      ;;
    *)
      printf '%s\n' 'FEHLT: Unbekannte Option; erlaubt sind --json und --zeitgrenze <s>.' >&2
      exit 2
      ;;
  esac
done

melden() {
  local name=$1 status=$2 grund=$3
  if [[ $status == FEHLT ]]; then fehler=1; fi
  if "$json"; then
    ergebnisse=$(jq -cn --argjson bisher "$ergebnisse" --arg name "$name" \
      --arg status "$status" --arg grund "$grund" \
      '$bisher + [{name: $name, status: $status, begruendung: $grund}]') || exit 2
  else
    printf '%s: %s – %s\n' "$status" "$name" "$grund"
  fi
}

ausgeben() {
  if "$json"; then printf '%s\n' "$ergebnisse"; fi
}

for programm in curl openssl jq; do
  if ! command -v "$programm" >/dev/null 2>&1; then
    printf 'FEHLT: Benötigtes Programm %s ist nicht installiert.\n' "$programm" >&2
    exit 2
  fi
done

# Nur Ursprünge, keine Pfade, Zugangsdaten, Fragmente oder curl-Optionen zulassen.
url_muster='^https://[a-zA-Z0-9.-]+(:[0-9]+)?/?$'
if [[ ! ${ARCHIV_BASIS_URL:-} =~ $url_muster || ! ${ARCHIV_AUTH_URL:-} =~ $url_muster ]]; then
  melden 'Konfiguration' FEHLT 'Beide Basis-URLs müssen HTTPS-Ursprünge ohne Pfad und Zugangsdaten sein.'
  ausgeben
  exit 2
fi
basis=${ARCHIV_BASIS_URL%/}
auth=${ARCHIV_AUTH_URL%/}

http_status=000
antwort_header=
server_version=false
server_geprueft=false
anfrage() {
  local url=$1 zeile
  http_status=000
  antwort_header=
  if ! antwort_header=$(curl -q --noproxy '*' --proto '=https' --silent --show-error \
    --max-time "$zeitgrenze" --output /dev/null --dump-header - \
    --write-out $'\nGO_PROBE_STATUS:%{http_code}\n' "$url" 2>/dev/null); then
    return 1
  fi
  while IFS= read -r zeile; do
    zeile=${zeile%$'\r'}
    if [[ $zeile =~ ^GO_PROBE_STATUS:([0-9]{3})$ ]]; then
      http_status=${BASH_REMATCH[1]}
    elif [[ $zeile =~ ^[Ss][Ee][Rr][Vv][Ee][Rr]:[[:space:]]*(.*)$ ]]; then
      if [[ ${BASH_REMATCH[1]} =~ (^|[/[:space:]])[vV]?[0-9]+([.][0-9]+)*([+_-][a-zA-Z0-9._-]+)?($|[[:space:]]) ]]; then
        server_version=true
      fi
    fi
  done <<< "$antwort_header"
  if [[ $http_status != 000 ]]; then
    server_geprueft=true
    return 0
  fi
  return 1
}

status_pruefen() {
  local name=$1 url=$2 erwartet=$3
  if ! anfrage "$url"; then
    melden "$name" FEHLT 'HTTPS-Anfrage fehlgeschlagen oder Zeitgrenze überschritten.'
  elif [[ ",$erwartet," == *",$http_status,"* ]]; then
    melden "$name" OK "HTTP $http_status."
  else
    melden "$name" FEHLT "HTTP $http_status statt $erwartet."
  fi
}

json_pruefen() {
  local name=$1 url=$2 filter=$3 erwartet=${4:-} inhalt
  if inhalt=$(curl -q --noproxy '*' --proto '=https' --silent --show-error --fail \
      --max-time "$zeitgrenze" --max-filesize 16384 "$url" 2>/dev/null) &&
      jq -es --arg erwartet "$erwartet" "length == 1 and (.[0] | $filter)" >/dev/null 2>&1 <<< "$inhalt"; then
    melden "$name" OK 'Antwort enthält die erwarteten Angaben.'
  else
    melden "$name" FEHLT 'Antwort nicht erreichbar oder enthält nicht die erwarteten Angaben.'
  fi
}

header_pruefen() {
  local name=$1 muster=$2 zeile wert gefunden=false
  while IFS= read -r zeile; do
    zeile=${zeile%$'\r'}
    if [[ $zeile =~ ^([^:]+):[[:space:]]*(.*)$ ]]; then
      if [[ ${BASH_REMATCH[1]} == "$name" ]]; then
        wert=${BASH_REMATCH[2]}
        if [[ $wert =~ $muster ]]; then gefunden=true; fi
      fi
    fi
  done <<< "$antwort_header"
  if "$gefunden"; then
    melden "$name" OK 'Header vorhanden und gültig.'
  else
    melden "$name" FEHLT 'Header fehlt oder hat keinen gültigen Wert.'
  fi
}

if anfrage "$basis/"; then
  if [[ $http_status == 200 ]]; then
    melden 'Startseite' OK 'HTTP 200.'
  else
    melden 'Startseite' FEHLT "HTTP $http_status statt 200."
  fi
  shopt -s nocasematch
  header_pruefen 'Strict-Transport-Security' '(^|;)[[:space:]]*max-age[[:space:]]*=[[:space:]]*0*[1-9][0-9]*([[:space:]]*;|[[:space:]]*$)'
  header_pruefen 'X-Content-Type-Options' '^nosniff[[:space:]]*$'
  header_pruefen 'Content-Security-Policy' '[^[:space:]]'
  header_pruefen 'Referrer-Policy' '[^[:space:]]'
  shopt -u nocasematch
else
  melden 'Startseite' FEHLT 'HTTPS-Anfrage fehlgeschlagen oder Zeitgrenze überschritten.'
  for header in Strict-Transport-Security X-Content-Type-Options Content-Security-Policy Referrer-Policy; do
    melden "$header" FEHLT 'Startseite nicht erreichbar; Header nicht geprüft.'
  done
fi

if curl -q --noproxy '*' --proto '=https' --silent --show-error --max-time "$zeitgrenze" \
    --output /dev/null --write-out '%{certs}' "$basis/" 2>/dev/null |
    openssl x509 -noout -checkend 1209600 >/dev/null 2>&1; then
  melden 'Zertifikat' OK 'TLS gültig und mindestens 14 Tage gültig.'
else
  melden 'Zertifikat' FEHLT 'TLS ungültig, Zertifikat nicht prüfbar oder weniger als 14 Tage gültig.'
fi

status_pruefen 'Liveness' "$basis/q/health/live" 200
json_pruefen 'Liveness-Inhalt' "$basis/q/health/live" '.status == "UP"'
status_pruefen 'Admin-Konsole ohne Schrägstrich' "$auth/admin" 403,404
status_pruefen 'Admin-Konsole' "$auth/admin/" 403,404
status_pruefen 'Realm master ohne Schrägstrich' "$auth/realms/master" 403,404
status_pruefen 'Realm master' "$auth/realms/master/" 403,404
status_pruefen 'Realm master Discovery' "$auth/realms/master/.well-known/openid-configuration" 403,404
status_pruefen 'OIDC-Discovery' "$auth/realms/urinet-archiv/.well-known/openid-configuration" 200
json_pruefen 'OIDC-Discovery-Inhalt' "$auth/realms/urinet-archiv/.well-known/openid-configuration" \
  ".issuer == \$erwartet" "$auth/realms/urinet-archiv"
status_pruefen 'Metriken nicht öffentlich' "$basis/q/metrics" 403,404
status_pruefen 'Readiness nicht öffentlich' "$basis/q/health/ready" 403,404
for pfad in /api/v1/dokumente /api/v1/dokumentarten /api/v1/kontakte '/api/v1/kontakte/treffer?suche=probe'; do
  status_pruefen "API $pfad ohne Anmeldung" "$basis$pfad" 401
done
if "$server_version"; then
  melden 'Server-Header' FEHLT 'Mindestens eine Antwort nennt eine Version.'
elif ! "$server_geprueft"; then
  melden 'Server-Header' FEHLT 'Keine Antwort empfangen; Server-Header nicht geprüft.'
else
  melden 'Server-Header' OK 'Keine Versionsangabe in den empfangenen Antworten.'
fi
ausgeben
exit "$fehler"

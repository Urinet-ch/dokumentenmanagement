#!/usr/bin/env bash
# Stub-Test mit synthetischen Client-Daten.
set -euo pipefail

repo=$(cd "$(dirname "$0")/../../../.." && pwd)
vorlage="$repo/deploy/infomaniak/keycloak/sr-b2-03-redirect-uris-vorlage.sh"
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
mkdir -p "$temp/bin"

cat > "$temp/bin/kcadm-stub" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >> "$KC_KCADM_AUFRUFPROTOKOLL"
case "$1/$2" in
  get/clients)
    if [[ ${KC_ZUSTAND:-aktuell} == unerreichbar ]]; then
      echo "synthetischer Fehler" >&2
      exit 1
    fi
    jq -s '[.[0]]' "$KC_CLIENT_DATEI" ;;
  update/clients/*)
    [[ $2 == clients/client-id ]] || { echo "Unerwartete Client-ID." >&2; exit 1; }
    payload=
    while (($#)); do
      if [[ $1 == -f ]]; then payload=$2; break; fi
      shift
    done
    [[ -n $payload ]] || exit 1
    if [[ ${KC_ZUSTAND:-aktuell} != nicht-speichern ]]; then
      cp "$payload" "$KC_CLIENT_DATEI"
    fi
    ;;
  *)
    echo "Unerwarteter Stub-Aufruf." >&2
    exit 1 ;;
esac
STUB
chmod +x "$temp/bin/kcadm-stub"

client_vorbereiten() {
  local zustand=$1
  jq -n --arg zustand "$zustand" '
    {
      id: "client-id",
      clientId: "archiv-pwa",
      name: "synthetischer Client",
      redirectUris: (if $zustand == "aktuell" then ["https://synthetisch.example.invalid/anmeldung"]
                     elif $zustand == "mehrere" then ["https://synthetisch.example.invalid/anmeldung", "https://anders.example.invalid/anmeldung"]
                     else ["https://synthetisch.example.invalid/alt"] end),
      webOrigins: ["https://synthetisch.example.invalid"],
      attributes: {
        "pkce.code.challenge.method": "S256",
        "post.logout.redirect.uris": (if $zustand == "aktuell" then "https://synthetisch.example.invalid/"
                                      else "https://synthetisch.example.invalid/alt" end)
      },
      publicClient: true,
      standardFlowEnabled: true
    }' > "$temp/client.json"
  : > "$temp/aufrufe.log"
}

lauf() {
  local zustand=$1
  shift
  client_vorbereiten "$zustand"
  status=0
  KC_ZUSTAND="$zustand" \
  KC_CLIENT_DATEI="$temp/client.json" \
  KC_KCADM_AUFRUFPROTOKOLL="$temp/aufrufe.log" \
  KCADM="$temp/bin/kcadm-stub" \
  ARCHIV_BASIS_URL=https://synthetisch.example.invalid \
    bash "$vorlage" "$@" > "$temp/ausgabe" 2>&1 || status=$?
}

erwarte() {
  [[ $status == "$1" ]] || {
    cat "$temp/ausgabe" >&2
    echo "Erwartet: Exit $1, erhalten: $status." >&2
    exit 1
  }
}

keine_aenderungen() {
  if grep -q '^update ' "$temp/aufrufe.log"; then
    echo "Unerwartete Änderung." >&2
    exit 1
  fi
}

lauf abweichend --pruefen
erwarte 10
keine_aenderungen

lauf abweichend
erwarte 0
[[ $(grep -c '^update ' "$temp/aufrufe.log") == 1 ]]
jq -e '
  .redirectUris == ["https://synthetisch.example.invalid/anmeldung"]
  and .attributes["post.logout.redirect.uris"] == "https://synthetisch.example.invalid/"
  and .webOrigins == ["https://synthetisch.example.invalid"]
  and .attributes["pkce.code.challenge.method"] == "S256"
  and .publicClient == true and .standardFlowEnabled == true
' "$temp/client.json" >/dev/null

lauf aktuell --pruefen
erwarte 0
keine_aenderungen

lauf aktuell
erwarte 0
keine_aenderungen

lauf mehrere --pruefen
erwarte 10
keine_aenderungen

lauf nicht-speichern
erwarte 1

lauf unerreichbar --pruefen
erwarte 1

lauf abweichend --unbekannt
erwarte 2
[[ ! -s $temp/aufrufe.log ]]

status=0
KC_KCADM_AUFRUFPROTOKOLL="$temp/aufrufe.log" \
KCADM="$temp/bin/kcadm-stub" \
ARCHIV_BASIS_URL=https://synthetisch.example.invalid \
  bash "$vorlage" --pruefen > "$temp/ausgabe" 2>&1 || status=$?
[[ $status == 1 ]]

for verboten in synthetisch.example.invalid anders.example.invalid; do
  ! grep -Fq "$verboten" "$temp/ausgabe" || { echo "Adresse in der Ausgabe." >&2; exit 1; }
done

echo "SR-B2-03-Vorlage mit synthetischem kcadm-Stub geprüft."

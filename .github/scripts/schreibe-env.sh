#!/usr/bin/env bash
# Schreibt die .env des Bundles (Aufgabe 5.6; Aufruf aus infomaniak-deploy.yml, «Bundle schnüren»): eine Zeile je
# Variable, Compose interpoliert sie in compose.yml (deploy-app.sh legt die Datei neben compose.yml). Keine Geheimnisse,
# die gehen nur als Dateien unter secrets/. Die Alarm-Empfänger sind leer oder genau eine Adresse ohne Leerraum,
# Anführungszeichen oder $; die Scan-Zuordnung enthält eindeutige Benutzerzuordnungen. Ungültige Werte brechen ab,
# ohne sie zu nennen, und die Datei bleibt ungeschrieben. Zusätzlich schreibt es ARCHIV_BASIS_URL aus HOST_ARCHIV
# (Workflow-env). Test: DeployBenachrichtigungTest.
set -euo pipefail
umask 077

ziel="${1:?Aufruf: schreibe-env.sh <ziel>}"
empfaenger="${ARCHIV_ALARM_EMPFAENGER_URINET:-}"
adresse_muster='^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$'
pruefe_empfaenger() {
  local name=$1 adresse=$2
  if [[ -n "$adresse" && ! "$adresse" =~ $adresse_muster ]]; then
    echo "::error::Variable ARCHIV_ALARM_EMPFAENGER_${name} ist keine einzelne E-Mail-Adresse; kein Deploy."
    exit 1
  fi
}
pruefe_empfaenger URINET "$empfaenger"
scan_mandanten="${ARCHIV_SCAN_MANDANTEN:-scan-urinet=urinet}"
if [[ ! "$scan_mandanten" =~ ^scan-[a-z0-9]+(-[a-z0-9]+)*=[a-z0-9]+(-[a-z0-9]+)*(,scan-[a-z0-9]+(-[a-z0-9]+)*=[a-z0-9]+(-[a-z0-9]+)*)*$ ]]; then
  echo "::error::Variable ARCHIV_SCAN_MANDANTEN enthält keine gültige Liste; kein Deploy."
  exit 1
fi
if ! printf '%s\n' "$scan_mandanten" | awk -F, '
  {
    for (i = 1; i <= NF; i++) {
      split($i, teile, "=")
      if (benutzer[teile[1]]++) bad = 1
    }
  }
  END { exit bad }
'; then
  echo "::error::Variable ARCHIV_SCAN_MANDANTEN ordnet einen Scan-Benutzer mehrfach zu; kein Deploy."
  exit 1
fi
IFS=',' read -r -a scan_eintraege <<< "$scan_mandanten"
for eintrag in "${scan_eintraege[@]}"; do
  if [[ "${eintrag%%=*}" != "scan-${eintrag#*=}" ]]; then
    echo "::warning::Scan-Benutzername entspricht nicht dem Mandanten; Zuordnung und beabsichtigten Alias prüfen."
  fi
done
sicherung_aktiv="${ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV:-false}"
if [[ "$sicherung_aktiv" != "true" && "$sicherung_aktiv" != "false" ]]; then
  echo "::error::Variable ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV muss true oder false sein; kein Deploy."
  exit 1
fi
# ARCHIV_BASIS_URL braucht start.sh von Keycloak (Realm-Import: Redirect-URIs); ohne den Wert startet Keycloak nicht.
host="${HOST_ARCHIV:-}"
if [[ ! "$host" =~ ^[a-zA-Z0-9]([a-zA-Z0-9-]*[a-zA-Z0-9])?(\.[a-zA-Z0-9]([a-zA-Z0-9-]*[a-zA-Z0-9])?)+$ ]]; then
  echo "::error::Variable HOST_ARCHIV fehlt oder ist kein Hostname; kein Deploy."
  exit 1
fi
netz="${ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE:-}"
if ! python3 -c 'import ipaddress,sys; n=ipaddress.ip_network(sys.argv[1], strict=True); sys.exit(0 if n.is_private and n.prefixlen > 0 else 1)' "$netz" 2>/dev/null; then
  echo "::error::ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE muss das gültige CIDR-Netz von web-archiv enthalten; kein Deploy."
  exit 1
fi
printf 'ARCHIV_ALARM_EMPFAENGER_URINET=%s\nARCHIV_SCAN_MANDANTEN=%s\nARCHIV_BASIS_URL=https://%s\nARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV=%s\nARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE=%s\n' \
  "$empfaenger" "$scan_mandanten" "$host" "$sicherung_aktiv" "$netz" > "$ziel"

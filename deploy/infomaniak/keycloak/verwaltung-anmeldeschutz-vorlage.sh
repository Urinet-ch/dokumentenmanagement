#!/usr/bin/env bash
set -euo pipefail

kcadm=${KCADM:-/opt/keycloak/bin/kcadm.sh}
modus=anwenden
if (($# > 1)); then
  echo "Aufruf: verwaltung-anmeldeschutz-vorlage.sh [--pruefen|--zurueck]" >&2
  exit 1
fi
case ${1:-} in
  '') ;;
  --pruefen) modus=pruefen ;;
  --zurueck) modus=zurueck ;;
  *) echo "Aufruf: verwaltung-anmeldeschutz-vorlage.sh [--pruefen|--zurueck]" >&2; exit 1 ;;
esac
command -v jq >/dev/null || { echo "Abbruch: jq fehlt." >&2; exit 1; }

lesen() {
  if ! zustand=$("$kcadm" get realms/master 2>/dev/null); then
    echo "Abbruch: Realm konnte nicht gelesen werden." >&2
    exit 1
  fi
  if ! jq -e 'type == "object" and .realm == "master" and
    (.bruteForceProtected | type == "boolean") and
    (.failureFactor | type == "number") and
    (.maxFailureWaitSeconds | type == "number") and
    (.waitIncrementSeconds | type == "number") and
    (.permanentLockout | type == "boolean")' <<<"$zustand" >/dev/null 2>&1; then
    echo "Abbruch: Realm-Antwort ist unvollständig oder ungültig." >&2
    exit 1
  fi
}

stimmt() {
  if [[ $modus == zurueck ]]; then
    jq -e '.bruteForceProtected == false' <<<"$zustand" >/dev/null
  else
    jq -e '.bruteForceProtected == true and .failureFactor == 5 and
      .maxFailureWaitSeconds == 900 and .waitIncrementSeconds == 60 and
      .permanentLockout == false' <<<"$zustand" >/dev/null
  fi
}

lesen
if stimmt; then
  echo "Anmeldeschutz: nichts zu tun."
  exit 0
fi
if [[ $modus == pruefen ]]; then
  echo "Anmeldeschutz: Änderung nötig."
  exit 10
fi

if [[ $modus == zurueck ]]; then
  werte=(-s bruteForceProtected=false)
else
  werte=(-s bruteForceProtected=true -s failureFactor=5 -s maxFailureWaitSeconds=900
    -s waitIncrementSeconds=60 -s permanentLockout=false)
fi
if ! "$kcadm" update realms/master "${werte[@]}" >/dev/null 2>&1; then
  echo "Abbruch: Änderung fehlgeschlagen; Zustand prüfen." >&2
  exit 1
fi
lesen
if ! stimmt; then
  echo "Abbruch: Nachprüfung fehlgeschlagen; Zustand prüfen." >&2
  exit 1
fi
echo "Anmeldeschutz angepasst und nachgeprüft."

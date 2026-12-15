#!/usr/bin/env bash
# Vorflug-Prüfung vor dem B-Deploy (17.12.) und vor jedem weiteren Deploy: prüft lesend, ob alle vom Deploy-Workflow
# gelesenen GitHub-Secrets und -Variablen vorhanden sind (nur Namen) und ob die nicht geheimen Variablenwerte gültig sind.
# Es gibt keine Werte aus und ändert nichts. Exit 0 = alles ok (Hinweise erlaubt), 1 = mindestens ein FEHLT, 2 = Aufruf/Umgebung.
# Aufruf: tools/wechsel/vorflug.sh [--repo <owner/repo>] [--umgebung <name>]   (Standard: aktuelles Repo, Umgebung produktion)
set -uo pipefail

repo=""
umgebung="produktion"
while (($#)); do
  case $1 in
    --repo) repo=${2:-}; shift 2 || exit 2 ;;
    --umgebung) umgebung=${2:-}; shift 2 || exit 2 ;;
    *) echo "FEHLT: Unbekannte Option; erlaubt sind --repo <owner/repo> und --umgebung <name>." >&2; exit 2 ;;
  esac
done

gh_bin=${VORFLUG_GH:-gh}
workflow=${VORFLUG_WORKFLOW:-$(cd "$(dirname "$0")/../.." && pwd)/.github/workflows/infomaniak-deploy.yml}
compose=${VORFLUG_COMPOSE:-$(cd "$(dirname "$0")/../.." && pwd)/deploy/infomaniak/compose.yml}
[[ -f $workflow ]] || { echo "FEHLT: Deploy-Workflow nicht gefunden." >&2; exit 2; }
repo_args=()
[[ -z $repo ]] || repo_args=(-R "$repo")

# Optional: leer oder nicht gesetzt ist zulässig (Standardwert im Deploy)
OPTIONAL_SECRETS=" ARCHIV_DATA_KEY_VORHER "
OPTIONAL_VARS=" ARCHIV_SCAN_MANDANTEN ARCHIV_ALARM_EMPFAENGER_URINET ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV INFOMANIAK_ANDERE_APPS_HEALTH "

fehler=0
melden() {
  local status=$1 name=$2 grund=$3
  [[ $status != FEHLT ]] || fehler=1
  printf '%s: %s – %s\n' "$status" "$name" "$grund"
}
namen_aus() { # stdin: Ausgabe von gh secret/variable list (Name in Spalte 1; Zeilen mehrzeiliger Werte werden ignoriert)
  awk -F'\t' 'NF >= 2 && $1 ~ /^[A-Za-z_][A-Za-z0-9_]*$/ {print $1}' | sort -u
}

benoetigte_secrets=$(grep -o 'secrets\.[A-Z0-9_]*' "$workflow" | sed 's/secrets\.//' | sort -u)
benoetigte_vars=$(grep -o 'vars\.[A-Z0-9_]*' "$workflow" | sed 's/vars\.//' | sort -u)
[[ -n $benoetigte_secrets ]] || { echo "FEHLT: Keine Secrets im Workflow gefunden (Format geändert?)." >&2; exit 2; }

lesen() { "$gh_bin" "$@" 2>/dev/null; }
hat_secrets=$( { lesen secret list ${repo_args[@]+"${repo_args[@]}"}; lesen secret list --env "$umgebung" ${repo_args[@]+"${repo_args[@]}"}; } | namen_aus)
hat_vars=$( { lesen variable list ${repo_args[@]+"${repo_args[@]}"}; lesen variable list --env "$umgebung" ${repo_args[@]+"${repo_args[@]}"}; } | namen_aus)
[[ -n $hat_secrets ]] || { echo "FEHLT: GitHub-Secrets nicht lesbar (gh angemeldet? Rechte?)." >&2; exit 2; }

for name in $benoetigte_secrets; do
  if grep -qx "$name" <<< "$hat_secrets"; then melden OK "Secret $name" "vorhanden."
  elif [[ $OPTIONAL_SECRETS == *" $name "* ]]; then melden HINWEIS "Secret $name" "nicht gesetzt (optional; nur bei Datenschlüssel-Rotation)."
  else melden FEHLT "Secret $name" "fehlt; der Deploy bricht ab."; fi
done
for name in $benoetigte_vars; do
  if grep -qx "$name" <<< "$hat_vars"; then melden OK "Variable $name" "vorhanden."
  elif [[ $OPTIONAL_VARS == *" $name "* ]]; then melden HINWEIS "Variable $name" "nicht gesetzt (optional; Standardwert gilt)."
  else melden FEHLT "Variable $name" "fehlt; der Deploy bricht ab."; fi
done

# Werte nicht geheimer Variablen prüfen (nur Urteil, kein Wert in der Ausgabe)
wert() { lesen variable get "$1" ${repo_args[@]+"${repo_args[@]}"}; }
proxy=$(wert ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE)
if [[ -n $proxy ]]; then
  if python3 -c 'import ipaddress,sys; n=ipaddress.ip_network(sys.argv[1], strict=True); sys.exit(0 if n.is_private and n.prefixlen > 0 else 1)' "$proxy" 2>/dev/null
  then melden OK "Wert ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE" "gültiges privates CIDR."
  else melden FEHLT "Wert ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE" "kein gültiges privates CIDR."; fi
fi
sicherung=$(wert ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV)
if [[ -n $sicherung && $sicherung != true && $sicherung != false ]]; then
  melden FEHLT "Wert ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV" "muss true oder false sein."
fi
gj=$(wert ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM)
if [[ -n $gj ]]; then
  if [[ $gj =~ ^[a-z0-9]+(-[a-z0-9]+)*(,[a-z0-9]+(-[a-z0-9]+)*)*$ ]]; then melden OK "Wert ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM" "gültige Mandantenliste."
  else melden FEHLT "Wert ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM" "keine gültige kommagetrennte Mandantenliste (Kleinbuchstaben, kein Leerzeichen)."; fi
fi
scan=$(wert ARCHIV_SCAN_MANDANTEN)
if [[ -n $scan ]]; then
  if [[ $scan =~ ^scan-[a-z0-9]+(-[a-z0-9]+)*=[a-z0-9]+(-[a-z0-9]+)*(,scan-[a-z0-9]+(-[a-z0-9]+)*=[a-z0-9]+(-[a-z0-9]+)*)*$ ]]
  then melden OK "Wert ARCHIV_SCAN_MANDANTEN" "gültige Zuordnung (Schlüsselzeilen je Benutzer prüft der Deploy)."
  else melden FEHLT "Wert ARCHIV_SCAN_MANDANTEN" "ungültige Zuordnung (erwartet scan-<name>=<mandant>[,…])."; fi
fi
alarm=$(wert ARCHIV_ALARM_EMPFAENGER_URINET)
if [[ -z $alarm ]]; then melden HINWEIS "Wert ARCHIV_ALARM_EMPFAENGER_URINET" "leer: Alarme werden nur geloggt, keine Mail (gilt für beide Mandanten)."
elif [[ $alarm =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$ ]]; then melden OK "Wert ARCHIV_ALARM_EMPFAENGER_URINET" "einzelne E-Mail-Adresse."
else melden FEHLT "Wert ARCHIV_ALARM_EMPFAENGER_URINET" "keine einzelne E-Mail-Adresse."; fi

# Stufe im Repo-Stand (Wechsel am 17.12.: compose.yml muss ARCHIV_STUFE: B tragen, App-PR #757)
if [[ -f $compose ]]; then
  stufen=$(grep -E '^[[:space:]]+ARCHIV_STUFE:' "$compose" | awk '{print $2}' | sort -u | tr '\n' ' ')
  case "$stufen" in
    "B ") melden OK "Compose-Stufe" "ARCHIV_STUFE ist B." ;;
    "A ") melden HINWEIS "Compose-Stufe" "ARCHIV_STUFE ist A (vor dem Wechsel erwartet; für den B-Deploy muss #757 gemergt sein)." ;;
    *) melden FEHLT "Compose-Stufe" "ARCHIV_STUFE uneinheitlich oder nicht lesbar." ;;
  esac
fi

((fehler == 0)) && echo "Ergebnis: Vorflug bestanden." || echo "Ergebnis: Vorflug NICHT bestanden."
exit "$fehler"

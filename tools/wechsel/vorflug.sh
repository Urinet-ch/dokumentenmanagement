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
OPTIONAL_SECRETS=" ARCHIV_DATA_KEY_VORHER ARCHIV_TAILNET_BEREICHE "
OPTIONAL_VARS=" ARCHIV_SCAN_MANDANTEN ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV ARCHIV_LANDSPERRE ARCHIV_ANMELDUNG_NUR_TAILNET ARCHIV_NUR_TAILNET_NOTAUS "
# Schon prüfen, obwohl der Deploy-Workflow diese Variable noch nicht referenziert.
VORAB_OPTIONALE_VARS=" ARCHIV_NUR_TAILNET_NOTAUS "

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
for name in $VORAB_OPTIONALE_VARS; do
  benoetigte_vars=$(printf '%s\n%s\n' "$benoetigte_vars" "$name" | sort -u)
done

lesen() { "$gh_bin" "$@" 2>/dev/null; }
hat_secrets=$( { lesen secret list ${repo_args[@]+"${repo_args[@]}"}; lesen secret list --env "$umgebung" ${repo_args[@]+"${repo_args[@]}"}; } | namen_aus)
repo_vars=$(lesen variable list ${repo_args[@]+"${repo_args[@]}"}) || { echo "FEHLT: Repo-Variablen nicht lesbar." >&2; exit 2; }
umgebungs_vars=$(lesen variable list --env "$umgebung" ${repo_args[@]+"${repo_args[@]}"}) || { echo "FEHLT: Umgebungsvariablen nicht lesbar." >&2; exit 2; }
hat_repo_vars=$(namen_aus <<< "$repo_vars")
hat_umgebungs_vars=$(namen_aus <<< "$umgebungs_vars")
hat_vars=$(printf '%s\n%s\n' "$hat_repo_vars" "$hat_umgebungs_vars" | sort -u)
[[ -n $hat_secrets ]] || { echo "FEHLT: GitHub-Secrets nicht lesbar (gh angemeldet? Rechte?)." >&2; exit 2; }

wert() {
  if [[ $1 != DEPLOY_AKTIV ]] && grep -Fxq "$1" <<< "$hat_umgebungs_vars"; then
    lesen variable get "$1" --env "$umgebung" ${repo_args[@]+"${repo_args[@]}"}
  elif grep -Fxq "$1" <<< "$hat_repo_vars"; then
    lesen variable get "$1" ${repo_args[@]+"${repo_args[@]}"}
  fi
}

for name in $benoetigte_secrets; do
  if grep -qx "$name" <<< "$hat_secrets"; then melden OK "Secret $name" "vorhanden."
  elif [[ $name == ARCHIV_TAILNET_BEREICHE ]]; then
    anmeldung=$(wert ARCHIV_ANMELDUNG_NUR_TAILNET) || anmeldung=""
    if [[ $anmeldung == ein ]]; then
      melden FEHLT "Secret $name" "fehlt; bei aktiver Anmeldevariante erforderlich."
    else
      melden HINWEIS "Secret $name" "nicht gesetzt (nur bei aktiver Anmeldevariante nötig)."
    fi
  elif [[ $name == ARCHIV_DATA_KEY_VORHER ]]; then
    melden HINWEIS "Secret $name" "nicht gesetzt (optional; nur bei Datenschlüssel-Rotation)."
  elif [[ $OPTIONAL_SECRETS == *" $name "* ]]; then melden HINWEIS "Secret $name" "nicht gesetzt (optional)."
  else melden FEHLT "Secret $name" "fehlt; der Deploy bricht ab."; fi
done
for name in $benoetigte_vars; do
  # Den Schalter liest die Job-Bedingung, sie kennt nur Variablen des Repos, nicht die der Umgebung
  if [[ $name == DEPLOY_AKTIV ]] && ! grep -qx "$name" <<< "$hat_repo_vars"; then
    melden FEHLT "Repo-Variable $name" "fehlt als Repo-Variable; GitHub überspringt den Deploy."
  elif grep -qx "$name" <<< "$hat_vars"; then melden OK "Variable $name" "vorhanden."
  elif [[ $OPTIONAL_VARS == *" $name "* ]]; then melden HINWEIS "Variable $name" "nicht gesetzt (optional; Standardwert gilt)."
  else melden FEHLT "Variable $name" "fehlt; der Deploy bricht ab."; fi
done

# Werte nicht geheimer Variablen prüfen (nur Urteil, kein Wert in der Ausgabe)
aktiv=$(wert DEPLOY_AKTIV) || melden FEHLT "Wert DEPLOY_AKTIV" "nicht lesbar; Berechtigungen prüfen."
if [[ -n $aktiv && $aktiv != true ]]; then
  melden FEHLT "Wert DEPLOY_AKTIV" "muss aktiviert sein, sonst überspringt GitHub den Deploy."
fi
sicherung=$(wert ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV) || melden FEHLT "Wert ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV" "nicht lesbar; Berechtigungen prüfen."
if [[ -n $sicherung && $sicherung != true && $sicherung != false ]]; then
  melden FEHLT "Wert ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV" "muss ein gültiger boolescher Wert sein."
fi
gj=$(wert ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM) || melden FEHLT "Wert ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM" "nicht lesbar; Berechtigungen prüfen."
if [[ -n $gj ]]; then
  if [[ $gj =~ ^[a-z0-9]+(-[a-z0-9]+)*(,[a-z0-9]+(-[a-z0-9]+)*)*$ ]]; then melden OK "Wert ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM" "gültige Mandantenliste."
  else melden FEHLT "Wert ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM" "keine gültige kommagetrennte Mandantenliste (Kleinbuchstaben, kein Leerzeichen)."; fi
fi
scan=$(wert ARCHIV_SCAN_MANDANTEN) || melden FEHLT "Wert ARCHIV_SCAN_MANDANTEN" "nicht lesbar; Berechtigungen prüfen."
if [[ -n $scan ]]; then
  if [[ $scan =~ ^scan-[a-z0-9]+(-[a-z0-9]+)*=[a-z0-9]+(-[a-z0-9]+)*(,scan-[a-z0-9]+(-[a-z0-9]+)*=[a-z0-9]+(-[a-z0-9]+)*)*$ ]]
  then melden OK "Wert ARCHIV_SCAN_MANDANTEN" "gültige Zuordnung (Schlüsselzeilen je Benutzer prüft der Deploy)."
  else melden FEHLT "Wert ARCHIV_SCAN_MANDANTEN" "ungültige Zuordnung (erwartet scan-<name>=<mandant>[,…])."; fi
fi
for name in ARCHIV_LANDSPERRE ARCHIV_ANMELDUNG_NUR_TAILNET ARCHIV_NUR_TAILNET_NOTAUS; do
  if grep -qx "$name" <<< "$hat_vars"; then
    schalter=$(wert "$name") || { melden FEHLT "Wert $name" "nicht lesbar; Berechtigungen prüfen."; continue; }
    case "$schalter" in
      ""|ein|aus) melden OK "Wert $name" "gültiger Schalter." ;;
      *) melden FEHLT "Wert $name" "muss leer sein oder einem gültigen Schalter entsprechen." ;;
    esac
    if [[ $name == ARCHIV_LANDSPERRE && $schalter == aus ]] ||
       [[ $name == ARCHIV_NUR_TAILNET_NOTAUS && $schalter == ein ]]; then
      melden HINWEIS "Notfallvariante $name" "ist gesetzt; nach dem Notfall zurückstellen."
    fi
  fi
done
# Betriebswerte als Secrets sind nicht lesbar; ihr Format prüft der Deploy, bevor er auf den Server zugreift
for name in ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE ARCHIV_SFTP_ALLOWED_CIDRS ARCHIV_ALARM_EMPFAENGER_URINET; do
  melden HINWEIS "Wert $name" "als Secret nicht lesbar; das Format prüft der Deploy."
done

# Stufe im Repo-Stand
if [[ -f $compose && -r $compose ]]; then
  stufen=$(grep -E '^[[:space:]]+ARCHIV_STUFE:' "$compose" | awk '{print $2}' | sort -u | tr '\n' ' ')
  case "$stufen" in
    "B ") melden OK "Compose-Stufe" "Produktionsstufe im Repo-Stand vorhanden." ;;
    *) melden FEHLT "Compose-Stufe" "Repo-Stand muss einheitlich auf Produktionsstufe eingestellt sein." ;;
  esac
else
  melden FEHLT "Compose-Stufe" "Compose-Datei fehlt oder ist nicht lesbar; Repo-Stand prüfen."
fi

((fehler == 0)) && echo "Ergebnis: Vorflug bestanden." || echo "Ergebnis: Vorflug NICHT bestanden."
exit "$fehler"

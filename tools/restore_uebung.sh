#!/usr/bin/env bash
set -euo pipefail
umask 077
trap 'printf "NICHT BESTANDEN: Der Schritt wurde unerwartet abgebrochen.\n" >&2' ERR

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)
source "$root/tools/restore_uebung_rechte.sh"
projekt_angabe=${ARCHIV_RESTORE_UEBUNG_PROJEKT:-}
projekt=${projekt_angabe:-archiv-restore-uebung}
sperre="$root/.restore-uebung.lock"
basis="$root/deploy/backup/test/restore-compose.yml"
zusatz="$root/deploy/backup/restore-uebung-ziel.yml"

fehler() {
  printf 'NICHT BESTANDEN: %s\n' "$*" >&2
  exit 1
}

aufruf() {
  printf 'Aufruf: bash tools/restore_uebung.sh vorbereiten <neues Arbeitsverzeichnis> <ausgewählter Lauf> <klartext/> <A|B>\n'
  printf '        bash tools/restore_uebung.sh einspielen <Arbeitsverzeichnis>\n'
  printf '        bash tools/restore_uebung.sh pruefen <Arbeitsverzeichnis>\n'
  printf '        bash tools/restore_uebung.sh aufraeumen <Arbeitsverzeichnis>\n'
}

compose() {
  local test_tsa=
  [[ ! -f $arbeit/.restore-test-tsa ]] || test_tsa=haupt
  env -i HOME="$HOME" PATH="$PATH" ARCHIV_RESTORE_TMP="$arbeit" COMPOSE_PROJECT_NAME="$projekt" \
    ARCHIV_RESTORE_MARKIERUNG="$markierung" ARCHIV_RESTORE_QUELLSTUFE="$quellstufe" \
    ARCHIV_RESTORE_TEST_TSA="$test_tsa" \
    docker compose --env-file /dev/null --project-name "$projekt" --file "$basis" --file "$zusatz" "$@"
}

kontext_pruefen() {
  local host
  host=$(env -i HOME="$HOME" PATH="$PATH" docker context inspect --format '{{.Endpoints.docker.Host}}') \
    || fehler 'Docker-Kontext konnte nicht gelesen werden.'
  [[ $host == unix:///* ]] || fehler 'Nur ein lokaler Docker-Kontext ist zulässig.'
}

projekt_frei() {
  local container volumen netz
  container=$(env -i HOME="$HOME" PATH="$PATH" docker ps -aq --filter "label=com.docker.compose.project=$projekt") \
    || fehler 'Docker-Container konnten nicht geprüft werden.'
  volumen=$(env -i HOME="$HOME" PATH="$PATH" docker volume ls -q --filter "label=com.docker.compose.project=$projekt") \
    || fehler 'Docker-Volumes konnten nicht geprüft werden.'
  netz=$(env -i HOME="$HOME" PATH="$PATH" docker network ls -q --filter "label=com.docker.compose.project=$projekt") \
    || fehler 'Docker-Netze konnten nicht geprüft werden.'
  [[ -z $container && -z $volumen && -z $netz ]] \
    || fehler 'Das Übungsprojekt ist bereits belegt; keine Ressourcen wurden verändert.'
}

konfiguration_pruefen() {
  compose config --format json | python3 -c '
import json, sys
from urllib.parse import urlsplit
c = json.load(sys.stdin)
assert c["name"] == sys.argv[1]
networks = c["networks"]
assert networks and all(n.get("internal") is True for n in networks.values())
for name, service in c["services"].items():
    assert service.get("labels", {}).get("ch.urinet.restore-uebung") == sys.argv[2], name
    assert not service.get("ports"), name
    assert not service.get("privileged", False), name
    assert set(service.get("networks", {})) <= set(networks), name
    env = service.get("environment", {})
    if "QUARKUS_S3_ENDPOINT_OVERRIDE" in env:
        url = urlsplit(env["QUARKUS_S3_ENDPOINT_OVERRIDE"])
        assert url.scheme == "http" and url.hostname == "minio" and url.port and not url.username, name
        assert not url.path and not url.query and not url.fragment, name
    if "ARCHIV_ABLAGE_BUCKET_PRAEFIX" in env:
        assert env["ARCHIV_ABLAGE_BUCKET_PRAEFIX"] == "urinet-archiv-p-", name
    if "ARCHIV_STUFE" in env:
        assert env["ARCHIV_STUFE"] == "P", name
' "$projekt" "$markierung" || fehler 'Die Zielkonfiguration ist nicht vollständig abgeschottet.'
}

docker_pfad_pruefen() {
  local image
  image=$(compose config --format json | python3 -c 'import json,sys; print(json.load(sys.stdin)["services"]["db"]["image"])') \
    || fehler 'Das Image für die Docker-Pfadprüfung konnte nicht bestimmt werden.'
  env -i HOME="$HOME" PATH="$PATH" docker run --rm --pull never --network none \
    --user 10001:10001 --mount "type=bind,source=$arbeit,target=/uebung,readonly" \
    "$image" /bin/true >/dev/null 2>&1 \
    || fehler 'Docker kann das Arbeitsverzeichnis nicht einbinden. Gib den Ordner in Docker frei und starte erneut.'
}

images_pruefen() {
  local images dienst image
  images=$(compose config --format json | python3 -c '
import json, sys
services = json.load(sys.stdin)["services"]
seen = set()
for name in ["db", "minio"] + sorted(services):
    image = services[name]["image"]
    if image not in seen:
        print(f"{name}\t{image}")
        seen.add(image)
') || fehler 'Die benötigten Images konnten nicht bestimmt werden.'
  while IFS=$'\t' read -r dienst image; do
    [[ -n $image ]] || fehler 'Ein benötigter Image-Name fehlt.'
    if ! env -i HOME="$HOME" PATH="$PATH" docker image inspect "$image" >/dev/null 2>&1; then
      case "$dienst" in
        db|minio) fehler "Image fehlt: $image. Führe in der Anleitung «Images bereitstellen» den passenden docker-pull-Befehl aus." ;;
        *) fehler "Image fehlt: $image. Führe in der Anleitung «Images bereitstellen» den Schritt «laden» mit den Image-Dateien aus oder erstelle die künstliche Sicherung erneut." ;;
      esac
    fi
  done <<< "$images"
}

ressourcen_pruefen() {
  local art id ids wert
  for art in container volume network; do
    case "$art" in
      container) ids=$(env -i HOME="$HOME" PATH="$PATH" docker ps -aq --filter "label=com.docker.compose.project=$projekt") ;;
      volume) ids=$(env -i HOME="$HOME" PATH="$PATH" docker volume ls -q --filter "label=com.docker.compose.project=$projekt") ;;
      network) ids=$(env -i HOME="$HOME" PATH="$PATH" docker network ls -q --filter "label=com.docker.compose.project=$projekt") ;;
    esac
    while IFS= read -r id; do
      [[ -n $id ]] || continue
      if [[ $art == container ]]; then
        wert=$(env -i HOME="$HOME" PATH="$PATH" docker inspect \
          --format '{{ index .Config.Labels "ch.urinet.restore-uebung" }}' "$id") \
          || fehler 'Übungscontainer konnten nicht geprüft werden.'
      else
        wert=$(env -i HOME="$HOME" PATH="$PATH" docker "$art" inspect \
          --format '{{ index .Labels "ch.urinet.restore-uebung" }}' "$id") \
          || fehler 'Übungsressourcen konnten nicht geprüft werden.'
      fi
      [[ $wert == "$markierung" ]] || fehler 'Eine Ressource gehört nicht zu dieser Übung.'
    done <<< "$ids"
  done
}

markierte_ressourcen_pruefen() {
  local art ids
  for art in container volume network; do
    case "$art" in
      container) ids=$(env -i HOME="$HOME" PATH="$PATH" docker ps -aq \
        --filter "label=ch.urinet.restore-uebung=$markierung") \
        || fehler 'Übungscontainer konnten nach dem Aufräumen nicht geprüft werden.' ;;
      volume) ids=$(env -i HOME="$HOME" PATH="$PATH" docker volume ls -q \
        --filter "label=ch.urinet.restore-uebung=$markierung") \
        || fehler 'Übungsvolumes konnten nach dem Aufräumen nicht geprüft werden.' ;;
      network) ids=$(env -i HOME="$HOME" PATH="$PATH" docker network ls -q \
        --filter "label=ch.urinet.restore-uebung=$markierung") \
        || fehler 'Übungsnetze konnten nach dem Aufräumen nicht geprüft werden.' ;;
    esac
    [[ -z $ids ]] || fehler "Aufräumen unvollständig: Markierte $art sind übrig; erneut aufräumen."
  done
}

dateien_entfernen() {
  if [[ -d $arbeit/secrets && ! -L $arbeit/secrets ]]; then
    restore_verzeichnisse_schreibbar "$arbeit/secrets" || fehler 'Schreibrechte im Übungsverzeichnis konnten nicht wiederhergestellt werden.'
    rm -f -- "$arbeit/secrets/postgres_password" "$arbeit/secrets/archiv_db_owner" \
      "$arbeit/secrets/archiv_db_app" "$arbeit/secrets/archiv_api_token_pepper" \
      "$arbeit/secrets/keycloak_db" "$arbeit/secrets/keycloak_admin" \
      "$arbeit/secrets/keycloak_verwaltung_secret" "$arbeit/secrets/namenssperre_salz" \
      "$arbeit/secrets/s3_app_zugang_id" "$arbeit/secrets/s3_app_zugang_geheimnis" \
      "$arbeit/secrets/infomaniak_ai_token" "$arbeit/secrets/archiv_manifest_public_key" \
      "$arbeit/secrets/archiv_manifest_key" "$arbeit/secrets/tsa_test_ca"
    rmdir -- "$arbeit/secrets"
  fi
  if [[ -d $arbeit/entschluesselt-probe && ! -L $arbeit/entschluesselt-probe ]]; then
    restore_verzeichnisse_schreibbar "$arbeit/entschluesselt-probe" || fehler 'Schreibrechte im Übungsverzeichnis konnten nicht wiederhergestellt werden.'
    rm -rf -- "$arbeit/entschluesselt-probe"
  fi
  rm -f -- "$arbeit/.DS_Store" "$arbeit/.restore-uebung" "$arbeit/.gestartet" \
    "$arbeit/.projekt" \
    "$arbeit/.vorbereitung-abgeschlossen" "$arbeit/.datenumfang" \
    "$arbeit/.eingespielt" "$arbeit/.quellstufe" "$arbeit/.manifest-pruefung" "$arbeit/.restore-test-tsa" \
    "$arbeit/.einspielen.log" "$arbeit/.prueflauf-pruefung" "$arbeit/.anmeldung-pruefung"
}

abbruch_vorbereitung() {
  if [[ ${sperre_eigen:-0} == 1 ]]; then
    dateien_entfernen
    [[ ! -d $arbeit ]] || rmdir -- "$arbeit"
    rm -f -- "$sperre/markierung"
    rm -f -- "$sperre/arbeitsverzeichnis"
    rm -f -- "$sperre/projekt"
    rmdir -- "$sperre"
  fi
}

markierung_laden() {
  [[ -f $sperre/markierung && ! -L $sperre/markierung \
    && -f $sperre/arbeitsverzeichnis && ! -L $sperre/arbeitsverzeichnis \
    && -f $sperre/projekt && ! -L $sperre/projekt ]] \
    || fehler 'Die Übungssperre ist unvollständig oder das Arbeitsverzeichnis gehört nicht zu dieser Übung. Siehe «Unterbrochene Vorbereitung» in docs/betrieb/restore-uebung.md.'
  markierung=$(< "$sperre/markierung")
  [[ $markierung =~ ^[0-9a-f]{64}$ && $(< "$sperre/arbeitsverzeichnis") == "$arbeit" ]] \
    || fehler 'Die Übungsmarkierung ist ungültig.'
  local sperrprojekt arbeitsprojekt arbeitsmarkierung
  sperrprojekt=$(< "$sperre/projekt")
  [[ $sperrprojekt =~ ^[a-z0-9][a-z0-9_-]{0,62}$ ]] \
    || fehler 'Der gespeicherte Projektname ist ungültig.'
  [[ -z $projekt_angabe || $projekt_angabe == "$sperrprojekt" ]] \
    || fehler 'Der angegebene Projektname weicht von der Vorbereitung ab.'
  projekt=$sperrprojekt
  arbeitsprojekt=
  if [[ -f $arbeit/.projekt && ! -L $arbeit/.projekt ]]; then
    arbeitsprojekt=$(< "$arbeit/.projekt")
  elif [[ -e $arbeit/.projekt || -L $arbeit/.projekt ]]; then
    fehler 'Der gespeicherte Projektname ist ungültig oder stimmt nicht überein.'
  fi
  if [[ $sperrprojekt == "$arbeitsprojekt" ]]; then
    :
  elif [[ $aktion == aufraeumen && $sperrprojekt == "$arbeitsprojekt"* ]]; then
    [[ ! -e $arbeit || ( -d $arbeit && ! -L $arbeit ) ]] \
      || fehler 'Das Arbeitsverzeichnis gehört nicht zu dieser Übung.'
    unvollstaendige_vorbereitung=1
    vor_projekt=1
    if [[ -d $arbeit ]]; then
      local eintrag
      for eintrag in "$arbeit"/* "$arbeit"/.[!.]* "$arbeit"/..?*; do
        [[ -e $eintrag || -L $eintrag ]] || continue
        [[ $eintrag == "$arbeit/.restore-uebung" || $eintrag == "$arbeit/.DS_Store" \
          || $eintrag == "$arbeit/.projekt" ]] \
          || fehler "Unbekannte Datei im Arbeitsverzeichnis: $eintrag. Bitte prüfen und separat entfernen."
      done
    fi
  else
    fehler 'Das Arbeitsverzeichnis gehört nicht zu dieser Übung.'
  fi
  if [[ -f $arbeit/.restore-uebung && ! -L $arbeit/.restore-uebung ]]; then
    arbeitsmarkierung=$(< "$arbeit/.restore-uebung")
    [[ $arbeitsmarkierung == "$markierung" \
      || ( ${vor_projekt:-0} == 1 && $markierung == "$arbeitsmarkierung"* ) ]] \
      || fehler 'Die Übungsmarkierung ist ungültig.'
  elif [[ -e $arbeit/.restore-uebung || -L $arbeit/.restore-uebung ]]; then
    fehler 'Die Übungsmarkierung ist ungültig.'
  fi
  [[ -f $arbeit/.vorbereitung-abgeschlossen && ! -L $arbeit/.vorbereitung-abgeschlossen ]] \
    || unvollstaendige_vorbereitung=1
  if [[ ${unvollstaendige_vorbereitung:-0} == 0 ]]; then
    [[ -f $arbeit/.quellstufe && ! -L $arbeit/.quellstufe ]] || fehler 'Die Quellstufe fehlt.'
    quellstufe=$(< "$arbeit/.quellstufe")
    [[ $quellstufe == A || $quellstufe == B ]] || fehler 'Die Quellstufe ist ungültig.'
  fi
}

mandanten_lesen() {
  python3 - "$arbeit/entschluesselt-probe/index" <<'PY'
import re
import sys

codes = set()
with open(sys.argv[1], encoding="utf-8") as index:
    for zeile in index:
        felder = zeile.rstrip("\n").split("\t")
        if len(felder) != 4:
            raise SystemExit("Ungültiger Restore-Index.")
        if felder[0] == "inventar":
            code = felder[1]
            if (len(code) > 40 or not re.fullmatch(r"[a-z0-9]+(-[a-z0-9]+)*", code)
                    or code.startswith(("a-", "p-")) or code in codes):
                raise SystemExit("Ungültiger Mandant im Restore-Index.")
            codes.add(code)
if not codes:
    raise SystemExit("Keine Mandanten im Restore-Index.")
print("\n".join(sorted(codes)))
PY
}

kommando() {
  if [[ ${1:-} == manifest && ${2:-} == pruefen && -f $arbeit/secrets/tsa_test_ca ]]; then
    compose run --rm --no-deps --pull never \
      -e QUARKUS_LOG_CONSOLE_JSON=false \
      -e ARCHIV_TSA_DIENSTE=haupt \
      -e ARCHIV_TSA_DIENST_HAUPT_URL=http://tsa.invalid/ \
      -e ARCHIV_TSA_DIENST_HAUPT_POLICIES=1.2.3.4 \
      -e ARCHIV_TSA_DIENST_HAUPT_CA=/run/secrets/tsa-test-ca.pem \
      -e ARCHIV_TSA_DIENST_HAUPT_CRL_URL=http://tsa.invalid/crl \
      -v "$arbeit/secrets/tsa_test_ca:/run/secrets/tsa-test-ca.pem:ro" \
      restore sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar "$@"' _ "$@" < /dev/null
  else
    compose run --rm --no-deps --pull never restore sh -c \
      'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar "$@"' _ "$@" < /dev/null
  fi
}

restore_fehlergrund() {
  local protokoll=${1:-}
  if [[ -n $protokoll ]] && grep -Fq 'Wiederherstellung wegen eines Format-, Zuordnungs-, Prüf- oder Schreibfehlers abgebrochen.' \
      "$protokoll"; then
    printf 'Eine Datei der Sammlung ist verändert oder ungültig; verwende eine unveränderte vollständige Sammlung.'
  elif [[ -n $protokoll ]] && grep -Fq 'Restore-Artefakt fehlt.' "$protokoll"; then
    printf 'Eine Datei der Sammlung fehlt; stelle die vollständige Sammlung wieder her.'
  elif [[ -n $protokoll ]] && grep -Fq 'Prüfsumme' "$protokoll"; then
    printf 'Eine Datei der Sammlung wurde verändert; stelle die unveränderte Datei wieder her.'
  elif [[ -n $protokoll ]] && grep -Fq 'ArtefaktlisteAbweichung' "$protokoll"; then
    printf 'Die Sammlung ist unvollständig oder enthält zusätzliche Dateien; Index und Dateien müssen übereinstimmen.'
  elif [[ -n $protokoll ]] && grep -Eiq 'Hash.*abweich|Prüfsumme.*abweich' "$protokoll"; then
    printf 'Eine Datei der Sammlung wurde verändert; stelle die unveränderte Datei wieder her.'
  elif compose logs --no-color --tail 40 restore_vorbereitung restore 2>/dev/null \
      | grep -Eq 'ArtefaktlisteAbweichung|Artefaktliste abweichend'; then
    printf 'Die Sammlung ist unvollständig oder enthält zusätzliche Dateien; Index und Dateien müssen übereinstimmen.'
  elif compose logs --no-color --tail 40 restore_vorbereitung restore 2>/dev/null \
      | grep -Eiq 'Restore-Artefakt fehlt|Prüfsumme.*abweich|Hash.*abweich'; then
    printf 'Mindestens eine Datei in der Sammlung fehlt oder wurde verändert; stelle eine unveränderte Sammlung bereit.'
  fi
}

[[ $# -ge 2 ]] || { aufruf >&2; exit 2; }
aktion=$1
arbeit=$2
while [[ $arbeit != / && $arbeit == */ ]]; do arbeit=${arbeit%/}; done
[[ $arbeit == /* && $arbeit != / && ! -L $arbeit ]] || fehler 'Ein absoluter Arbeitsverzeichnispfad ohne Symlink ist nötig.'
eltern=$(cd -- "$(dirname -- "$arbeit")" && pwd -P) || fehler 'Das Elternverzeichnis ist nicht verfügbar.'
arbeitsname=${arbeit##*/}
[[ $arbeitsname != . && $arbeitsname != .. ]] || fehler 'Das Arbeitsverzeichnis ist ungültig.'
arbeit="$eltern/$arbeitsname"

case "$aktion" in
  vorbereiten)
    [[ $# == 5 && -d $3 && ! -L $3 && -d $4 && ! -L $4 ]] \
      || fehler 'Ein ausgewählter Lauf, ein Klartextordner und eine Quellstufe sind nötig.'
    quellstufe=$5
    [[ $quellstufe == A || $quellstufe == B ]] || fehler 'Die Quellstufe muss A oder B sein.'
    [[ $projekt =~ ^[a-z0-9][a-z0-9_-]{0,62}$ ]] || fehler 'Der Name des Restore-Projekts ist ungültig.'
    [[ ! -e $arbeit ]] || fehler 'Das Arbeitsverzeichnis existiert bereits.'
    for programm in docker python3 openssl; do
      command -v "$programm" >/dev/null || fehler "Voraussetzung fehlt: $programm."
    done
    openssl genpkey -algorithm Ed25519 -out /dev/null >/dev/null 2>&1 \
      || fehler $'Das lokale OpenSSL unterstützt Ed25519 nicht. Installiere Homebrew gemäss https://brew.sh/ und führe auf einem Mac mit Apple-Chip im Terminal aus:\n/opt/homebrew/bin/brew install openssl@3\nexport PATH="/opt/homebrew/opt/openssl@3/bin:$PATH"\nPrüfe mit «openssl version» (Ausgabe: OpenSSL 3...) und «openssl genpkey -algorithm Ed25519 -out /dev/null» (ohne Fehler). Starte im selben Terminal erneut. Für Intel-Macs siehe «OpenSSL 3 installieren und prüfen» in docs/betrieb/restore-uebung.md.'
    [[ $(uname -s) == Darwin ]] || fehler 'Die lokale Restore-Übung muss auf macOS ausgeführt werden.'
    kontext_pruefen
    mkdir -m 700 -- "$sperre" || fehler 'Eine andere Restore-Übung ist bereits reserviert.'
    sperre_eigen=1
    trap 'abbruch_vorbereitung' EXIT
    markierung=$(openssl rand -hex 32)
    printf '%s\n' "$markierung" > "$sperre/markierung"
    printf '%s\n' "$arbeit" > "$sperre/arbeitsverzeichnis"
    printf '%s\n' "$projekt" > "$sperre/projekt"
    mkdir -m 700 -- "$arbeit"
    printf '%s\n' "$markierung" > "$arbeit/.restore-uebung"
    printf '%s\n' "$projekt" > "$arbeit/.projekt"
    mkdir -m 700 -- "$arbeit/secrets" "$arbeit/entschluesselt-probe"
    projekt_frei
    bytes=$(python3 "$root/tools/restore_uebung_sammlung.py" "$3" "$4" \
      "$arbeit/entschluesselt-probe" "$quellstufe") || fehler 'Der ausgewählte Lauf konnte nicht als Restore-Sammlung vorbereitet werden.'
    [[ $bytes =~ ^[0-9]+$ ]] || fehler 'Der benötigte Speicherplatz konnte nicht geprüft werden.'
    for name in postgres_password archiv_db_owner archiv_db_app archiv_api_token_pepper keycloak_db keycloak_admin \
        keycloak_verwaltung_secret namenssperre_salz; do
      openssl rand -hex 32 > "$arbeit/secrets/$name"
    done
    printf '%s' archiv-dev > "$arbeit/secrets/s3_app_zugang_id"
    printf '%s' archiv-dev-zugang > "$arbeit/secrets/s3_app_zugang_geheimnis"
    printf '%s' synthetisch > "$arbeit/secrets/infomaniak_ai_token"
    if [[ -f $4/../tsa-test-ca.pem && ! -L $4/../tsa-test-ca.pem ]]; then
      cp -- "$4/../tsa-test-ca.pem" "$arbeit/secrets/tsa_test_ca"
      : > "$arbeit/.restore-test-tsa"
    else
      : > "$arbeit/secrets/tsa_test_ca"
    fi
    schluessel=$(awk -F '\t' '$1 == "schluessel" && $2 == "-" && $3 == "-" {print $4}' \
      "$arbeit/entschluesselt-probe/index")
    [[ $schluessel =~ ^[0-9a-f]{64}$ && -f $arbeit/entschluesselt-probe/$schluessel \
      && ! -L $arbeit/entschluesselt-probe/$schluessel ]] \
      || fehler 'Der Manifest-Schlüssel fehlt in der Sammlung.'
    openssl pkey -in "$arbeit/entschluesselt-probe/$schluessel" -pubout \
      -out "$arbeit/secrets/archiv_manifest_public_key" 2>/dev/null \
      || fehler 'Der Manifest-Schlüssel ist nicht lesbar.'
    cp -- "$arbeit/entschluesselt-probe/$schluessel" "$arbeit/secrets/archiv_manifest_key"
    chmod 444 "$arbeit"/secrets/*
    konfiguration_pruefen
    images_pruefen
    docker_pfad_pruefen
    printf '%s\n' "$quellstufe" > "$arbeit/.quellstufe"
    printf '%s\n' "$bytes" > "$arbeit/.datenumfang"
    : > "$arbeit/.vorbereitung-abgeschlossen"
    trap - EXIT
    printf 'Vorbereitung abgeschlossen.\n'
    ;;
  einspielen)
    [[ $# == 2 ]] || { aufruf >&2; exit 2; }
    markierung_laden
    [[ ${unvollstaendige_vorbereitung:-0} == 0 ]] \
      || fehler 'Die Vorbereitung wurde unterbrochen; bitte aufräumen und neu beginnen.'
    [[ ! -e $arbeit/.gestartet ]] || fehler 'Übung bereits gestartet; bitte aufräumen und neu beginnen.'
    kontext_pruefen
    konfiguration_pruefen
    projekt_frei
    [[ -f $arbeit/.datenumfang && ! -L $arbeit/.datenumfang ]] \
      || fehler 'Der vorbereitete Datenumfang fehlt; bitte aufräumen und neu beginnen.'
    bytes=$(< "$arbeit/.datenumfang")
    [[ $bytes =~ ^[0-9]+$ ]] || fehler 'Der vorbereitete Datenumfang ist ungültig; bitte aufräumen und neu beginnen.'
    docker_speicher=$(env -i HOME="$HOME" PATH="$PATH" docker info --format '{{.MemTotal}}') \
      || fehler 'Der Docker-Arbeitsspeicher konnte nicht geprüft werden.'
    [[ $docker_speicher =~ ^[0-9]+$ ]] && (( docker_speicher >= 4294967296 )) \
      || fehler 'Docker benötigt mindestens 4 GiB Arbeitsspeicher für diese Übung.'
    mandanten=$(mandanten_lesen) || fehler 'Die Mandanten im Restore-Index konnten nicht gelesen werden.'
    konfig=$(compose config --format json)
    endpoint=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["services"]["restore"]["environment"]["QUARKUS_S3_ENDPOINT_OVERRIDE"])' <<< "$konfig")
    praefix=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["services"]["restore"]["environment"]["ARCHIV_ABLAGE_BUCKET_PRAEFIX"])' <<< "$konfig")
    : > "$arbeit/.gestartet"
    compose up -d --no-build --pull never db minio || fehler 'Datenbank und Objektspeicher konnten nicht gestartet werden.'
    bereit=0
    for ((versuch = 0; versuch < 60; versuch++)); do
      # shellcheck disable=SC2016
      if compose exec -T minio sh -c \
        'mc --config-dir /tmp/restore-mc alias set ziel "$1" "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" >/dev/null 2>&1' \
        _ "$endpoint"; then
        bereit=1
        break
      fi
      sleep 2
    done
    [[ $bereit == 1 ]] || fehler 'Der lokale Objektspeicher wurde nicht bereit.'
    freier_docker_speicher=$(compose exec -T minio df -Pk /tmp/daten 2>/dev/null | awk 'NR == 2 {print $4}')
    [[ $freier_docker_speicher =~ ^[0-9]+$ ]] \
      || fehler 'Der freie Speicher des Docker-Volumes konnte nicht geprüft werden.'
    benoetigt_kb=$(( (bytes * 3 / 1024) + 2097152 ))
    (( freier_docker_speicher >= benoetigt_kb )) \
      || fehler 'Im Docker-Volume fehlt freier Speicher; bitte Platz schaffen und neu beginnen.'
    while IFS= read -r mandant; do
      compose exec -T minio mc --config-dir /tmp/restore-mc mb --with-lock "ziel/$praefix$mandant" \
        < /dev/null || fehler 'Ein lokaler Übungsbucket konnte nicht angelegt werden.'
    done <<< "$mandanten"
    [[ ! -e $arbeit/.einspielen.log && ! -L $arbeit/.einspielen.log ]] \
      || fehler 'Das Einspielprotokoll ist bereits belegt.'
    if compose run --rm --pull never restore > "$arbeit/.einspielen.log" 2>&1; then
      rm -f -- "$arbeit/.einspielen.log"
    else
      status=$?
      grund=$(restore_fehlergrund "$arbeit/.einspielen.log")
      if [[ $status == 137 ]] || grep -Eiq 'exit code 137|signal: killed|oomkilled' "$arbeit/.einspielen.log"; then
        grund='Docker hat den Einspiel-Container wegen Speichermangels beendet; die Speicher- und Platzanforderungen erhöhen.'
      fi
      [[ -z $grund ]] || fehler "$grund Bitte aufräumen."
      tail -n 8 "$arbeit/.einspielen.log" >&2 || true
      fehler 'Das Einspielen ist fehlgeschlagen; Details prüfen und bitte aufräumen.'
    fi
    : > "$arbeit/.eingespielt"
    printf 'Einspielen abgeschlossen; die gesonderte Prüfung steht noch aus.\n'
    ;;
  pruefen)
    [[ $# == 2 ]] || { aufruf >&2; exit 2; }
    markierung_laden
    [[ -f $arbeit/.eingespielt && ! -L $arbeit/.eingespielt ]] \
      || fehler 'Die Sicherung wurde noch nicht vollständig eingespielt.'
    kontext_pruefen
    konfiguration_pruefen
    ressourcen_pruefen
    mandanten=$(mandanten_lesen) || fehler 'Die Mandanten im Restore-Index konnten nicht gelesen werden.'
    while IFS= read -r mandant; do
      if kommando sicherung prueflauf --mandant "$mandant" \
          > "$arbeit/.prueflauf-pruefung" 2>&1; then
        rm -f -- "$arbeit/.prueflauf-pruefung"
      else
        tail -n 8 "$arbeit/.prueflauf-pruefung" >&2 || true
        fehler "Der Prüflauf für Mandant $mandant ist fehlgeschlagen."
      fi
      schema="m_${mandant//-/_}"
      zeitraum=$(compose exec -T db psql --no-password -U postgres -d archiv_restore -At \
        -c "select min(datum), max(datum) from \"$schema\".manifest" < /dev/null) \
        || fehler "Die Manifeste für Mandant $mandant konnten nicht ermittelt werden."
      IFS='|' read -r von bis <<< "$zeitraum"
      if [[ -n $von || -n $bis ]]; then
        [[ $von =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ && $bis =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] \
          || fehler 'Der Manifestzeitraum ist ungültig.'
        if kommando manifest pruefen "$von" "$bis" --mandant "$mandant" \
            > "$arbeit/.manifest-pruefung" 2>&1; then
          printf 'Mandant %s: Manifeste gültig.\n' "$mandant"
        else
          python3 - "$arbeit/.manifest-pruefung" <<'PY'
import json
import sys

hinweise = []
with open(sys.argv[1], encoding="utf-8") as protokoll:
    for zeile in protokoll:
        try:
            meldung = json.loads(zeile).get("message", "")
        except json.JSONDecodeError:
            meldung = zeile.strip()
        if any(wort in meldung for wort in ("FEHLER", "Ergebnis:", "Zeitstempel", "Manifest")):
            hinweise.append(meldung)
for meldung in hinweise[-12:]:
    print(meldung, file=sys.stderr)
PY
          fehler "Die Manifeste für Mandant $mandant sind ungültig."
        fi
      else
        printf 'Mandant %s: Keine Manifeste vorhanden.\n' "$mandant"
      fi
    done <<< "$mandanten"
    konfig=$(compose config --format json)
    endpoint=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["services"]["restore"]["environment"]["QUARKUS_S3_ENDPOINT_OVERRIDE"])' <<< "$konfig")
    # shellcheck disable=SC2016
    if compose run --rm --no-deps --pull never -e "QUARKUS_S3_ENDPOINT_OVERRIDE=$endpoint" restore_auth sh -c \
        'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar restore anmeldung datei' \
        > "$arbeit/.anmeldung-pruefung" 2>&1; then
      rm -f -- "$arbeit/.anmeldung-pruefung"
    else
      tail -n 8 "$arbeit/.anmeldung-pruefung" >&2 || true
      fehler 'Die Anmeldung oder das Öffnen eines Dokuments ist fehlgeschlagen.'
    fi
    printf 'BESTANDEN: Die Wiederherstellung wurde geprüft.\n'
    ;;
  aufraeumen)
    [[ $# == 2 ]] || { aufruf >&2; exit 2; }
    markierung_laden
    if [[ ${unvollstaendige_vorbereitung:-0} == 0 ]]; then
      kontext_pruefen
      konfiguration_pruefen
      ressourcen_pruefen
    else
      kontext_pruefen
    fi
    if [[ -e $arbeit/.gestartet ]]; then
      compose down --volumes --remove-orphans || fehler 'Das Übungsprojekt konnte nicht entfernt werden.'
    fi
    markierte_ressourcen_pruefen
    if [[ -d $arbeit ]]; then
      for eintrag in "$arbeit"/* "$arbeit"/.[!.]* "$arbeit"/..?*; do
        [[ -e $eintrag || -L $eintrag ]] || continue
        case "${eintrag##*/}" in
          secrets|entschluesselt-probe|.DS_Store|.restore-uebung|.gestartet|.projekt|.vorbereitung-abgeschlossen|.datenumfang|.eingespielt|.quellstufe|.manifest-pruefung|.restore-test-tsa|.einspielen.log|.prueflauf-pruefung|.anmeldung-pruefung) ;;
          *) fehler "Unbekannte Datei im Arbeitsverzeichnis: $eintrag. Bitte prüfen und separat entfernen." ;;
        esac
      done
    fi
    if [[ -d $arbeit/secrets && ! -L $arbeit/secrets ]]; then
      for eintrag in "$arbeit"/secrets/* "$arbeit"/secrets/.[!.]* "$arbeit"/secrets/..?*; do
        [[ -e $eintrag || -L $eintrag ]] || continue
        case "${eintrag##*/}" in
          postgres_password|archiv_db_owner|archiv_db_app|archiv_api_token_pepper|keycloak_db|keycloak_admin|keycloak_verwaltung_secret|namenssperre_salz|s3_app_zugang_id|s3_app_zugang_geheimnis|infomaniak_ai_token|archiv_manifest_public_key|archiv_manifest_key|tsa_test_ca) ;;
          *) fehler "Unbekannte Datei im Arbeitsverzeichnis: $eintrag. Bitte prüfen und separat entfernen." ;;
        esac
      done
    fi
    dateien_entfernen
    [[ ! -d $arbeit ]] || rmdir -- "$arbeit"
    [[ ! -e $sperre/markierung ]] || rm -- "$sperre/markierung"
    [[ ! -e $sperre/arbeitsverzeichnis ]] || rm -- "$sperre/arbeitsverzeichnis"
    [[ ! -e $sperre/projekt ]] || rm -- "$sperre/projekt"
    rmdir -- "$sperre"
    printf 'Übungsdaten entfernt.\n'
    ;;
  *) aufruf >&2; exit 2 ;;
esac

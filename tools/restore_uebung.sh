#!/usr/bin/env bash
set -euo pipefail
umask 077
trap 'printf "NICHT BESTANDEN: Der Schritt wurde unerwartet abgebrochen.\n" >&2' ERR

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)
projekt=archiv-restore-uebung
sperre=/tmp/archiv-restore-uebung.lock
basis="$root/deploy/backup/test/restore-compose.yml"
zusatz="$root/deploy/backup/restore-uebung-ziel.yml"

fehler() {
  printf 'NICHT BESTANDEN: %s\n' "$*" >&2
  exit 1
}

aufruf() {
  printf 'Aufruf: bash tools/restore_uebung.sh vorbereiten <neues Arbeitsverzeichnis> <Sammlung> <A|B>\n'
  printf '        bash tools/restore_uebung.sh einspielen <Arbeitsverzeichnis>\n'
  printf '        bash tools/restore_uebung.sh pruefen <Arbeitsverzeichnis>\n'
  printf '        bash tools/restore_uebung.sh aufraeumen <Arbeitsverzeichnis>\n'
}

compose() {
  env -i HOME="$HOME" PATH="$PATH" ARCHIV_RESTORE_TMP="$arbeit" COMPOSE_PROJECT_NAME="$projekt" \
    ARCHIV_RESTORE_MARKIERUNG="$markierung" ARCHIV_RESTORE_QUELLSTUFE="$quellstufe" \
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
assert c["name"] == "archiv-restore-uebung"
networks = c["networks"]
assert networks and all(n.get("internal") is True for n in networks.values())
for name, service in c["services"].items():
    assert service.get("labels", {}).get("ch.urinet.restore-uebung") == sys.argv[1], name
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
' "$markierung" 2>/dev/null || fehler 'Die Zielkonfiguration ist nicht vollständig abgeschottet.'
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

dateien_entfernen() {
  rm -f -- "$arbeit/secrets/postgres_password" "$arbeit/secrets/archiv_db_owner" \
    "$arbeit/secrets/archiv_db_app" "$arbeit/secrets/archiv_api_token_pepper" \
    "$arbeit/secrets/keycloak_db" "$arbeit/secrets/keycloak_admin" \
    "$arbeit/secrets/keycloak_verwaltung_secret" "$arbeit/secrets/namenssperre_salz" \
    "$arbeit/secrets/s3_app_zugang_id" "$arbeit/secrets/s3_app_zugang_geheimnis" \
    "$arbeit/secrets/infomaniak_ai_token" "$arbeit/secrets/archiv_manifest_public_key" \
    "$arbeit/secrets/archiv_manifest_key"
  rmdir -- "$arbeit/secrets"
  rm -f -- "$arbeit/entschluesselt-probe" "$arbeit/.restore-uebung" "$arbeit/.gestartet" \
    "$arbeit/.eingespielt" "$arbeit/.quellstufe"
  rmdir -- "$arbeit"
}

abbruch_vorbereitung() {
  dateien_entfernen
  if [[ ${sperre_eigen:-0} == 1 ]]; then
    rm -f -- "$sperre/markierung"
    rmdir -- "$sperre"
  fi
}

markierung_laden() {
  [[ -f $arbeit/.restore-uebung && ! -L $arbeit/.restore-uebung && -f $sperre/markierung ]] \
    || fehler 'Das Arbeitsverzeichnis gehört nicht zu dieser Übung.'
  markierung=$(< "$arbeit/.restore-uebung")
  [[ $markierung =~ ^[0-9a-f]{64}$ && $(< "$sperre/markierung") == "$markierung" ]] \
    || fehler 'Die Übungsmarkierung ist ungültig.'
  [[ -f $arbeit/.quellstufe && ! -L $arbeit/.quellstufe ]] || fehler 'Die Quellstufe fehlt.'
  quellstufe=$(< "$arbeit/.quellstufe")
  [[ $quellstufe == A || $quellstufe == B ]] || fehler 'Die Quellstufe ist ungültig.'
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
  # shellcheck disable=SC2016
  compose run --rm --no-deps --pull never restore sh -c \
    'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar "$@"' _ "$@" < /dev/null
}

[[ $# -ge 2 ]] || { aufruf >&2; exit 2; }
aktion=$1
arbeit=$2
[[ $arbeit == /* && $arbeit != / && ! -L $arbeit ]] || fehler 'Ein absoluter Arbeitsverzeichnispfad ohne Symlink ist nötig.'

case "$aktion" in
  vorbereiten)
    [[ $# == 4 && -d $3 && ! -L $3 && -f $3/index && ! -L $3/index ]] \
      || fehler 'Eine lesbare Sammlung mit Index und Quellstufe ist nötig.'
    quellstufe=$4
    [[ $quellstufe == A || $quellstufe == B ]] || fehler 'Die Quellstufe muss A oder B sein.'
    [[ ! -e $arbeit ]] || fehler 'Das Arbeitsverzeichnis existiert bereits.'
    for programm in docker python3 openssl; do
      command -v "$programm" >/dev/null || fehler "Voraussetzung fehlt: $programm."
    done
    kontext_pruefen
    mkdir -m 700 -- "$arbeit"
    mkdir -m 700 -- "$arbeit/secrets"
    trap 'abbruch_vorbereitung' EXIT
    mkdir -m 700 -- "$sperre" || fehler 'Eine andere Restore-Übung ist bereits reserviert.'
    sperre_eigen=1
    markierung=$(openssl rand -hex 32)
    printf '%s\n' "$markierung" > "$sperre/markierung"
    projekt_frei
    ln -s -- "$(cd -- "$3" && pwd -P)" "$arbeit/entschluesselt-probe"
    for name in postgres_password archiv_db_owner archiv_db_app archiv_api_token_pepper keycloak_db keycloak_admin \
        keycloak_verwaltung_secret namenssperre_salz; do
      openssl rand -hex 32 > "$arbeit/secrets/$name"
    done
    printf '%s' archiv-dev > "$arbeit/secrets/s3_app_zugang_id"
    printf '%s' archiv-dev-zugang > "$arbeit/secrets/s3_app_zugang_geheimnis"
    printf '%s' synthetisch > "$arbeit/secrets/infomaniak_ai_token"
    schluessel=$(awk -F '\t' '$1 == "schluessel" && $2 == "-" && $3 == "-" {print $4}' "$3/index")
    [[ $schluessel =~ ^[0-9a-f]{64}$ && -f $3/$schluessel && ! -L $3/$schluessel ]] \
      || fehler 'Der Manifest-Schlüssel fehlt in der Sammlung.'
    openssl pkey -in "$3/$schluessel" -pubout -out "$arbeit/secrets/archiv_manifest_public_key" 2>/dev/null \
      || fehler 'Der Manifest-Schlüssel ist nicht lesbar.'
    cp -- "$3/$schluessel" "$arbeit/secrets/archiv_manifest_key"
    chmod 444 "$arbeit"/secrets/*
    konfiguration_pruefen
    printf '%s\n' "$markierung" > "$arbeit/.restore-uebung"
    printf '%s\n' "$quellstufe" > "$arbeit/.quellstufe"
    trap - EXIT
    printf 'Vorbereitung abgeschlossen.\n'
    ;;
  einspielen)
    [[ $# == 2 ]] || { aufruf >&2; exit 2; }
    markierung_laden
    [[ ! -e $arbeit/.gestartet ]] || fehler 'Übung bereits gestartet; zuerst aufräumen.'
    kontext_pruefen
    konfiguration_pruefen
    projekt_frei
    mandanten=$(mandanten_lesen) || fehler 'Die Mandanten im Restore-Index konnten nicht gelesen werden.'
    konfig=$(compose config --format json)
    endpoint=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["services"]["restore"]["environment"]["QUARKUS_S3_ENDPOINT_OVERRIDE"])' <<< "$konfig")
    praefix=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["services"]["restore"]["environment"]["ARCHIV_ABLAGE_BUCKET_PRAEFIX"])' <<< "$konfig")
    : > "$arbeit/.gestartet"
    compose up -d --no-build --pull never minio || fehler 'Der lokale Objektspeicher konnte nicht gestartet werden.'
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
    while IFS= read -r mandant; do
      compose exec -T minio mc --config-dir /tmp/restore-mc mb --with-lock "ziel/$praefix$mandant" \
        < /dev/null || fehler 'Ein lokaler Übungsbucket konnte nicht angelegt werden.'
    done <<< "$mandanten"
    compose run --rm --pull never restore || fehler 'Das Einspielen ist fehlgeschlagen; bitte aufräumen.'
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
      kommando sicherung prueflauf --mandant "$mandant" \
        || fehler "Der Prüflauf für Mandant $mandant ist fehlgeschlagen."
      schema="m_${mandant//-/_}"
      zeitraum=$(compose exec -T db psql --no-password -U postgres -d archiv_restore -At \
        -c "select min(datum), max(datum) from \"$schema\".manifest" < /dev/null) \
        || fehler "Die Manifeste für Mandant $mandant konnten nicht ermittelt werden."
      IFS='|' read -r von bis <<< "$zeitraum"
      if [[ -n $von || -n $bis ]]; then
        [[ $von =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ && $bis =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] \
          || fehler 'Der Manifestzeitraum ist ungültig.'
        kommando manifest pruefen "$von" "$bis" --mandant "$mandant" \
          || fehler "Die Manifeste für Mandant $mandant sind ungültig."
      else
        printf 'Mandant %s: Keine Manifeste vorhanden.\n' "$mandant"
      fi
    done <<< "$mandanten"
    konfig=$(compose config --format json)
    endpoint=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["services"]["restore"]["environment"]["QUARKUS_S3_ENDPOINT_OVERRIDE"])' <<< "$konfig")
    # shellcheck disable=SC2016
    compose run --rm --no-deps --pull never -e "QUARKUS_S3_ENDPOINT_OVERRIDE=$endpoint" restore_auth sh -c \
      'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar restore anmeldung datei' \
      || fehler 'Die Anmeldung oder das Öffnen eines Dokuments ist fehlgeschlagen.'
    printf 'BESTANDEN: Die Wiederherstellung wurde geprüft.\n'
    ;;
  aufraeumen)
    [[ $# == 2 ]] || { aufruf >&2; exit 2; }
    markierung_laden
    kontext_pruefen
    konfiguration_pruefen
    ressourcen_pruefen
    if [[ -e $arbeit/.gestartet ]]; then
      compose down --volumes --remove-orphans || fehler 'Das Übungsprojekt konnte nicht entfernt werden.'
    fi
    dateien_entfernen
    rm -- "$sperre/markierung"
    rmdir -- "$sperre"
    printf 'Übungsdaten entfernt.\n'
    ;;
  *) aufruf >&2; exit 2 ;;
esac

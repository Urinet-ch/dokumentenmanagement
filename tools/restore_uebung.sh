#!/usr/bin/env bash
set -euo pipefail
umask 077

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)
projekt=archiv-restore-uebung
basis="$root/deploy/backup/test/restore-compose.yml"
zusatz="$root/deploy/backup/restore-uebung-ziel.yml"

fehler() {
  printf 'NICHT BESTANDEN: %s\n' "$*" >&2
  exit 1
}

aufruf() {
  printf 'Aufruf: bash tools/restore_uebung.sh vorbereiten <neues Arbeitsverzeichnis> <Sammlung>\n'
  printf '        bash tools/restore_uebung.sh aufraeumen <Arbeitsverzeichnis>\n'
}

compose() {
  env -i HOME="$HOME" PATH="$PATH" ARCHIV_RESTORE_TMP="$arbeit" COMPOSE_PROJECT_NAME="$projekt" \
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
  container=$(env -i HOME="$HOME" PATH="$PATH" docker ps -aq --filter "label=com.docker.compose.project=$projekt")
  volumen=$(env -i HOME="$HOME" PATH="$PATH" docker volume ls -q --filter "label=com.docker.compose.project=$projekt")
  netz=$(env -i HOME="$HOME" PATH="$PATH" docker network ls -q --filter "label=com.docker.compose.project=$projekt")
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
' || fehler 'Die Zielkonfiguration ist nicht vollständig abgeschottet.'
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
  rm -f -- "$arbeit/entschluesselt-probe" "$arbeit/.restore-uebung"
  rmdir -- "$arbeit"
}

[[ $# -ge 2 ]] || { aufruf >&2; exit 2; }
aktion=$1
arbeit=$2
[[ $arbeit == /* && $arbeit != / && ! -L $arbeit ]] || fehler 'Ein absoluter Arbeitsverzeichnispfad ohne Symlink ist nötig.'

case "$aktion" in
  vorbereiten)
    [[ $# == 3 && -d $3 && ! -L $3 && -f $3/index ]] || fehler 'Eine lesbare Sammlung mit Index ist nötig.'
    [[ ! -e $arbeit ]] || fehler 'Das Arbeitsverzeichnis existiert bereits.'
    for programm in docker python3 openssl; do
      command -v "$programm" >/dev/null || fehler "Voraussetzung fehlt: $programm."
    done
    kontext_pruefen
    projekt_frei
    mkdir -m 700 -- "$arbeit"
    mkdir -m 700 -- "$arbeit/secrets"
    trap 'dateien_entfernen' EXIT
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
    printf '%s\n' "$projekt" > "$arbeit/.restore-uebung"
    trap - EXIT
    printf 'Vorbereitung abgeschlossen.\n'
    ;;
  aufraeumen)
    [[ $# == 2 && -f $arbeit/.restore-uebung && ! -L $arbeit/.restore-uebung ]] \
      || fehler 'Das Arbeitsverzeichnis gehört nicht zu dieser Übung.'
    [[ $(< "$arbeit/.restore-uebung") == "$projekt" ]] || fehler 'Die Übungsmarkierung ist ungültig.'
    kontext_pruefen
    projekt_frei
    dateien_entfernen
    printf 'Übungsdaten entfernt.\n'
    ;;
  *) aufruf >&2; exit 2 ;;
esac

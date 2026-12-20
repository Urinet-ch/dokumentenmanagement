#!/usr/bin/env bash
set -euo pipefail
umask 077

fehler() {
  printf 'NICHT BESTANDEN: %s\n' "$*" >&2
  exit 1
}

kontext_pruefen() {
  local host
  host=$(docker context inspect --format '{{.Endpoints.docker.Host}}') \
    || fehler 'Docker-Kontext konnte nicht gelesen werden.'
  [[ $host == unix:///* ]] || fehler 'Für den Image-Schritt ist ein lokaler Docker-Kontext erforderlich.'
}

pruefsummen_pruefen() {
  local ordner=$1
  [[ -d $ordner && ! -L $ordner && -f $ordner/SHA256SUMS && ! -L $ordner/SHA256SUMS ]] \
    || fehler 'Das Image-Verzeichnis oder seine Prüfsummenliste fehlt.'
  [[ -f $ordner/archiv-api.tar && ! -L $ordner/archiv-api.tar \
    && -f $ordner/archiv-keycloak.tar && ! -L $ordner/archiv-keycloak.tar ]] \
    || fehler 'Eine Image-Datei fehlt oder ist kein reguläres Dokument.'
  awk '
    $2 == "archiv-api.tar" { api++ }
    $2 == "archiv-keycloak.tar" { keycloak++ }
    END { exit !(NR == 2 && api == 1 && keycloak == 1) }
  ' "$ordner/SHA256SUMS" || fehler 'SHA256SUMS muss genau die beiden Image-Dateien enthalten.'
  if command -v sha256sum >/dev/null 2>&1; then
    (cd "$ordner" && sha256sum --strict --check SHA256SUMS) || fehler 'Eine Image-Datei stimmt nicht mit ihrer Prüfsumme überein.'
  elif command -v shasum >/dev/null 2>&1; then
    (cd "$ordner" && shasum -a 256 --strict -c SHA256SUMS) || fehler 'Eine Image-Datei stimmt nicht mit ihrer Prüfsumme überein.'
  else
    fehler 'Kein SHA-256-Werkzeug gefunden.'
  fi
}

[[ $# -ge 2 ]] || fehler 'Aufruf: export <neues Verzeichnis> <Projektname> <API-Image> <Keycloak-Image> | pruefen <Verzeichnis> | laden <Verzeichnis>'
aktion=$1
ordner=$2

case "$aktion" in
  export)
    [[ $# == 5 && $ordner == /* && $ordner != / && ! -e $ordner && ! -L $ordner ]] \
      || fehler 'Export braucht ein neues absolutes Verzeichnis, einen Projektnamen und zwei vorhandene Images.'
    projekt=$3
    [[ $projekt =~ ^[a-z0-9][a-z0-9_-]{0,62}$ ]] || fehler 'Der Name des Restore-Projekts ist ungültig.'
    command -v docker >/dev/null || fehler 'Voraussetzung fehlt: docker.'
    kontext_pruefen
    docker image inspect "$4" >/dev/null 2>&1 || fehler "API-Image fehlt: $4"
    docker image inspect "$5" >/dev/null 2>&1 || fehler "Keycloak-Image fehlt: $5"
    api="archiv:restore-roundtrip-$projekt"
    keycloak="archiv:restore-roundtrip-kc-$projekt"
    if [[ $4 != "$api" ]]; then
      docker image inspect "$api" >/dev/null 2>&1 && fehler "Das vorgesehene API-Image-Tag ist bereits belegt: $api"
    fi
    if [[ $5 != "$keycloak" ]]; then
      docker image inspect "$keycloak" >/dev/null 2>&1 && fehler "Das vorgesehene Keycloak-Image-Tag ist bereits belegt: $keycloak"
    fi
    mkdir -m 700 -- "$ordner"
    if [[ $4 != "$api" ]]; then
      docker image tag "$4" "$api"
    fi
    if [[ $5 != "$keycloak" ]]; then
      docker image tag "$5" "$keycloak"
    fi
    docker image save --output "$ordner/archiv-api.tar" "$api"
    docker image save --output "$ordner/archiv-keycloak.tar" "$keycloak"
    if command -v sha256sum >/dev/null 2>&1; then
      (cd "$ordner" && sha256sum archiv-api.tar archiv-keycloak.tar > SHA256SUMS)
    else
      (cd "$ordner" && shasum -a 256 archiv-api.tar archiv-keycloak.tar > SHA256SUMS)
    fi
    chmod 444 "$ordner/archiv-api.tar" "$ordner/archiv-keycloak.tar" "$ordner/SHA256SUMS"
    printf 'Image-Dateien und SHA256SUMS erstellt.\n'
    ;;
  pruefen)
    [[ $# == 2 ]] || fehler 'Aufruf: pruefen <Verzeichnis>'
    pruefsummen_pruefen "$ordner"
    ;;
  laden)
    [[ $# == 2 ]] || fehler 'Aufruf: laden <Verzeichnis>'
    command -v docker >/dev/null || fehler 'Voraussetzung fehlt: docker.'
    command -v python3 >/dev/null || fehler 'Voraussetzung fehlt: python3.'
    kontext_pruefen
    pruefsummen_pruefen "$ordner"
    architektur=$(docker info --format '{{.Architecture}}') \
      || fehler 'Die Architektur von Docker konnte nicht ermittelt werden.'
    python3 - "$ordner" "$architektur" <<'PY' \
      || fehler 'Image-Dateien passen nicht zur Architektur von Docker oder sind ungültig.'
import json
import sys
import tarfile
from pathlib import Path

ordner = Path(sys.argv[1])
architektur = {"aarch64": "arm64", "x86_64": "amd64"}.get(sys.argv[2], sys.argv[2])
try:
    for name in ("archiv-api.tar", "archiv-keycloak.tar"):
        with tarfile.open(ordner / name) as archiv:
            manifest_datei = archiv.getmember("manifest.json")
            if not manifest_datei.isfile() or manifest_datei.size > 1024 * 1024:
                raise ValueError("Manifest zu gross")
            manifest = json.load(archiv.extractfile(manifest_datei))
            if len(manifest) != 1:
                raise ValueError("Unerwartetes Manifest")
            konfig_datei = archiv.getmember(manifest[0]["Config"])
            if not konfig_datei.isfile() or konfig_datei.size > 1024 * 1024:
                raise ValueError("Konfiguration zu gross")
            konfig = json.load(archiv.extractfile(konfig_datei))
            if konfig.get("architecture") != architektur or konfig.get("os") != "linux":
                raise ValueError("Falsche Plattform")
except (OSError, KeyError, ValueError, TypeError, AttributeError, tarfile.TarError):
    sys.exit(1)
PY
    docker image load --input "$ordner/archiv-api.tar"
    docker image load --input "$ordner/archiv-keycloak.tar"
    ;;
  *)
    fehler 'Erlaubte Schritte: export, pruefen, laden.'
    ;;
esac

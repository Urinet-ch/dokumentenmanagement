#!/usr/bin/env bash
set -euo pipefail
umask 077

repo_root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd -P)
backend="$repo_root/backend"
compose_file="$repo_root/deploy/backup/test/restore-compose.yml"
read -r -a mandanten <<< "${ARCHIV_RESTORE_MANDANTEN:-urinet fabian-aschwanden vhf-gsk}"
(( ${#mandanten[@]} >= 2 )) || {
  printf 'FEHLER  Für die Restore-Übung sind mindestens zwei Mandanten nötig.\n' >&2
  exit 2
}
for ((i = 0; i < ${#mandanten[@]}; i++)); do
  case "${mandanten[i]}" in
    urinet|fabian-aschwanden|vhf-gsk) ;;
    *) printf 'FEHLER  Unbekannter synthetischer Restore-Mandant.\n' >&2; exit 2 ;;
  esac
  for ((j = 0; j < i; j++)); do
    [[ ${mandanten[i]} != "${mandanten[j]}" ]] || {
      printf 'FEHLER  Ein Restore-Mandant wurde mehrfach angegeben.\n' >&2
      exit 2
    }
  done
done
mandanten_parameter=$(IFS=,; printf '%s' "${mandanten[*]}")
temp=$(mktemp -d "${TMPDIR:-/tmp}/archiv-restore.XXXXXX")
chmod 700 "$temp"
suffix=$(printf '%s' "${temp##*.}" | tr '[:upper:]' '[:lower:]')
project="archiv-restore-$$-$suffix"
api_image="archiv:restore-roundtrip-$project"
keycloak_image="archiv:restore-roundtrip-kc-$project"
api_image_gebaut=0
keycloak_image_gebaut=0
compose_started=0
network_retry=0
export ARCHIV_RESTORE_TMP="$temp"
export COMPOSE_PROJECT_NAME="$project"

bericht() {
  printf '%-7s %s (%ss)\n' "$1" "$2" "$3"
}

fehler() {
  printf 'FEHLER  %s\n' "$*" >&2
  exit 3
}

voraussetzung() {
  command -v "$1" >/dev/null 2>&1 || {
    printf 'FEHLER  Voraussetzung fehlt: %s\n' "$1" >&2
    exit 2
  }
}

compose() {
  docker compose --project-name "$project" --file "$compose_file" "$@"
}

pruefsummen_pruefen() {
  if command -v sha256sum >/dev/null 2>&1; then
    (cd "$1" && sha256sum --strict --check SHA256SUMS)
  else
    (cd "$1" && shasum -a 256 --strict -c SHA256SUMS)
  fi
}

# Jede verschlüsselte Datei steht genau einmal in SHA256SUMS, und SHA256SUMS nennt keine weiteren Dateien.
pruefsummen_vollstaendig() {
  local verzeichnis=$1
  local erwartet gelistet
  erwartet=$(cd "$verzeichnis" && find . -maxdepth 1 -type f -name '*.age' | sed 's|^\./||' | LC_ALL=C sort)
  gelistet=$(awk '{ sub(/^\*/, "", $2); print $2 }' "$verzeichnis/SHA256SUMS" | LC_ALL=C sort)
  [[ -n $erwartet && $erwartet == "$gelistet" ]]
}

# Die Test-Images kommen aus der Restore-Compose-Datei und den Dockerfiles, die das Skript baut; eine eigene Liste
# mit Digests gibt es hier nicht, damit sie nicht von den Quellen abweichen kann.
erwartete_images() {
  compose config --images | grep -v '^archiv:'
  awk 'toupper($1) == "FROM" && $2 ~ /[:@]/ { print $2 }' \
    "$repo_root/deploy/infomaniak/keycloak/Dockerfile" "$backend/src/main/docker/Dockerfile.jvm"
}

aufräumen() {
  local status=$?
  trap - EXIT
  if (( compose_started )); then
    if ! compose down --remove-orphans --volumes >/dev/null 2>&1; then
      printf 'FEHLER  Eigener Restore-Compose-Stack konnte nicht entfernt werden.\n' >&2
      (( status != 0 )) || status=3
    fi
  fi
  for image in "$api_image" "$keycloak_image"; do
    if [[ $image == "$api_image" && $api_image_gebaut == 0 ]] \
      || [[ $image == "$keycloak_image" && $keycloak_image_gebaut == 0 ]]; then
      continue
    fi
    if ! docker image rm "$image" >/dev/null 2>&1; then
      printf 'FEHLER  Eigenes Restore-Testimage konnte nicht entfernt werden: %s\n' "$image" >&2
      (( status != 0 )) || status=3
    fi
  done
  if [[ -d $temp/entschluesselt-probe ]]; then
    chmod u+w "$temp/entschluesselt-probe" || status=3
  fi
  if ! rm -rf -- "$temp"; then
    printf 'FEHLER  Temporäre Restore-Testdaten konnten nicht entfernt werden.\n' >&2
    (( status != 0 )) || status=3
  fi
  exit "$status"
}
trap aufräumen EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

quellstufe=${ARCHIV_RESTORE_UEBUNG_QUELLSTUFE:-A}
case "$quellstufe" in
  A|B) ;;
  *) printf 'FEHLER  Ungültige Quellstufe der Restore-Übung.\n' >&2; exit 2 ;;
esac

for programm in bash mvn docker age age-keygen openssl curl tar awk grep cmp comm jq python3; do
  voraussetzung "$programm"
done
if ! command -v sha256sum >/dev/null 2>&1 && ! command -v shasum >/dev/null 2>&1; then
  printf 'FEHLER  Kein SHA-256-Werkzeug gefunden.\n' >&2
  exit 2
fi

if ! docker info >/dev/null 2>&1; then
  printf 'FEHLER  Docker ist nicht verfügbar.\n' >&2
  exit 2
fi

if [[ -n ${ARCHIV_RESTORE_PROBE_EXPORT_DIR:-} ]]; then
  zielprojekt=${ARCHIV_RESTORE_UEBUNG_PROJEKT:-archiv-restore-uebung}
  [[ $zielprojekt =~ ^[a-z0-9][a-z0-9_-]{0,62}$ ]] || fehler "Name des Restore-Projekts ist ungültig."
  [[ -n ${ARCHIV_RESTORE_PROBE_API_IMAGE:-} && -n ${ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE:-} \
    && $ARCHIV_RESTORE_PROBE_API_IMAGE != "$ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE" ]] \
    || fehler "Zwei verschiedene Image-Tags für den Probe-Export angeben."
  for image in "$ARCHIV_RESTORE_PROBE_API_IMAGE" "$ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE" \
    "archiv:restore-roundtrip-$zielprojekt" "archiv:restore-roundtrip-kc-$zielprojekt"; do
    if docker image inspect "$image" >/dev/null 2>&1; then
      fehler "Image-Tag ist bereits belegt: $image. Ein neues Projekt und neue Image-Tags wählen."
    fi
  done
fi

compose config --quiet || fehler "Restore-Compose-Konfiguration ist ungültig."
images=$(erwartete_images | LC_ALL=C sort -u) || fehler "Test-Images konnten nicht ermittelt werden."
[[ -n $images ]] || fehler "Test-Images konnten nicht ermittelt werden."
while IFS= read -r image; do
  if ! docker image inspect "$image" >/dev/null 2>&1; then
    printf 'FEHLER  Lokales Test-Image fehlt: %s – vorher «docker pull %s» ausführen.\n' "$image" "$image" >&2
    exit 2
  fi
done <<< "$images"

mkdir -p "$temp/secrets" "$temp/backup" "$temp/entschluesselt" \
  "$temp/entschluesselt-vergleich" "$temp/entschluesselt-probe"

geheimnis_erzeugen() {
  openssl rand -hex 32 > "$temp/secrets/$1"
}

for geheimnis in postgres_password archiv_db_owner archiv_db_app archiv_api_token_pepper keycloak_db keycloak_admin keycloak_verwaltung_secret; do
  geheimnis_erzeugen "$geheimnis"
done
openssl rand -base64 32 > "$temp/secrets/namenssperre_salz"
: > "$temp/secrets/tsa_test_ca"
printf '%s' archiv-dev > "$temp/secrets/s3_app_zugang_id"
printf '%s' archiv-dev-zugang > "$temp/secrets/s3_app_zugang_geheimnis"
printf '%s' archiv-dev > "$temp/secrets/zugang_id"
printf '%s' archiv-dev-zugang > "$temp/secrets/zugang_geheimnis"
printf '%s' synthetischer-test-token > "$temp/secrets/infomaniak_ai_token"
# shellcheck disable=SC2016 # Quarkus liest diese Platzhalter aus den Secret-Dateien.
printf '%s' '${archiv_db_app}' > "$temp/secrets/quarkus.datasource.password"
# shellcheck disable=SC2016 # Quarkus liest diesen Platzhalter aus der Secret-Datei.
printf '%s' '${archiv_db_owner}' > "$temp/secrets/quarkus.liquibase.password"
openssl genpkey -algorithm Ed25519 -out "$temp/secrets/archiv_manifest_key" >/dev/null 2>&1
openssl pkey -in "$temp/secrets/archiv_manifest_key" -pubout \
  -out "$temp/secrets/archiv_manifest_public_key" >/dev/null 2>&1
chmod 444 "$temp"/secrets/*

age-keygen -o "$temp/sicherung.agekey" >/dev/null 2>&1
age-keygen -o "$temp/probe.agekey" >/dev/null 2>&1
age-keygen -o "$temp/falsch.agekey" >/dev/null 2>&1
sicherung_empfaenger=$(age-keygen -y "$temp/sicherung.agekey")
probe_empfaenger=$(age-keygen -y "$temp/probe.agekey")

start=$SECONDS
if bash "$repo_root/deploy/backup/test/taeglich-test.sh" >"$temp/taeglich-shelltest.log" 2>&1; then
  bericht OK "Shelltests des täglichen Exports" "$((SECONDS - start))"
else
  status=$?
  bericht FEHLER "Shelltests des täglichen Exports (Exit $status)" "$((SECONDS - start))"
  tail -n 12 "$temp/taeglich-shelltest.log" >&2 || true
  exit 3
fi

freier_testport() {
  local test_port
  if [[ -n ${ARCHIV_RESTORE_TEST_PORT:-} ]]; then
    test_port=$ARCHIV_RESTORE_TEST_PORT
  else
    test_port=$(python3 "$repo_root/deploy/backup/test/freier-testport.py") \
      || fehler "Freier Testport konnte nicht ermittelt werden."
  fi
  if [[ ! $test_port =~ ^[1-9][0-9]{0,4}$ ]] || (( test_port > 65535 )); then
    fehler "Ermittelter Testport ist ungültig."
  fi
  printf '%s\n' "$test_port"
}

baue_maven() {
  local start=$SECONDS test_port
  test_port=$(freier_testport) || exit 3
  if (cd "$backend" && mvn -ntp -Dquarkus.quinoa=false "-Dquarkus.http.test-port=$test_port" \
    "-Dquarkus.smallrye-openapi.store-schema-directory=$temp/openapi" -DskipTests package) >"$temp/package.log" 2>&1; then
    bericht OK "Quarkus-Artefakt bauen" "$((SECONDS - start))"
  else
    local status=$?
    bericht FEHLER "Quarkus-Artefakt bauen (Exit $status)" "$((SECONDS - start))"
    grep -E 'BUILD FAILURE|\[ERROR\]' "$temp/package.log" | tail -n 12 >&2 || true
    exit 3
  fi
}

baue_image() {
  local name=$1
  shift
  local start=$SECONDS
  if "$@" >"$temp/$name.log" 2>&1; then
    bericht OK "$name" "$((SECONDS - start))"
  else
    local status=$?
    bericht FEHLER "$name (Exit $status)" "$((SECONDS - start))"
    tail -n 12 "$temp/$name.log" >&2 || true
    exit 3
  fi
}

baue_maven
baue_image "API-Testimage bauen" docker build --target archiv --tag "$api_image" \
  --file "$backend/src/main/docker/Dockerfile.jvm" "$backend"
api_image_gebaut=1
baue_image "Keycloak-Testimage bauen" docker build --tag "$keycloak_image" \
  --file "$repo_root/deploy/infomaniak/keycloak/Dockerfile" "$repo_root/deploy"
keycloak_image_gebaut=1

start_dienste() {
  local ausgabe="$temp/compose-up.log"
  compose_started=1
  if compose up -d "$@" >"$ausgabe" 2>&1; then
    return 0
  fi
  if (( ! network_retry )) && grep -Fq 'all predefined address pools have been fully subnetted' "$ausgabe"; then
    network_retry=1
    compose down --remove-orphans --volumes >/dev/null 2>&1 || true
    if compose up -d "$@" >"$ausgabe" 2>&1; then
      bericht OK "Compose-Netzwerk nach Bereinigung des eigenen Stacks erneut gestartet" 0
      return 0
    fi
  fi
  tail -n 12 "$ausgabe" >&2 || true
  fehler "Eigener Restore-Compose-Stack konnte nicht gestartet werden."
}

# Nur PostgreSQL und MinIO veröffentlichen einen Port an 127.0.0.1 (Netz «hostzugang»).
dienstport() {
  local adresse port
  if ! adresse=$(compose port "$1" "$2"); then
    [[ $1 != minio ]] || compose logs --no-color --tail 20 minio >&2 || true
    fehler "Compose-Port von $1 konnte nicht gelesen werden."
  fi
  port=${adresse##*:}
  if [[ ! $port =~ ^[0-9]+$ ]] || (( port <= 0 )); then
    fehler "Compose-Port von $1 fehlt (Antwort: ${adresse:-leer})."
  fi
  printf '%s\n' "$port"
}

warte_url() {
  local dienst=$1 port_container=$2 pfad=$3 beschreibung=$4
  local port url
  port=$(dienstport "$dienst" "$port_container")
  url="http://127.0.0.1:$port$pfad"
  for ((versuch = 0; versuch < 90; versuch++)); do
    if curl --fail --silent --show-error --max-time 2 "$url" >/dev/null 2>&1; then
      bericht OK "$beschreibung" 0
      return 0
    fi
    sleep 2
  done
  fehler "$beschreibung nicht bereit."
}

http_intern() {
  local dienst=$1 port=$2 pfad=$3
  # shellcheck disable=SC2016 # Der Container-Shellprozess wertet die Platzhalter aus.
  compose exec -T "$dienst" timeout 3 bash -c \
    'exec 3<>"/dev/tcp/$1/$2" && printf "GET %s HTTP/1.0\r\nHost: %s:%s\r\n\r\n" "$3" "$1" "$2" >&3 && cat <&3' \
    _ 127.0.0.1 "$port" "$pfad" 2>/dev/null
}

http_ok() {
  local statuszeile=${1%%$'\n'*}
  [[ $statuszeile =~ ^HTTP/1\.[01]\ 200[[:space:]] ]]
}

warte_intern() {
  local dienst=$1 port=$2 pfad=$3 beschreibung=$4 antwort
  for ((versuch = 0; versuch < 90; versuch++)); do
    if antwort=$(http_intern "$dienst" "$port" "$pfad") && http_ok "$antwort"; then
      bericht OK "$beschreibung" 0
      return 0
    fi
    sleep 2
  done
  compose logs --no-color --tail 40 "$dienst" >&2 || true
  fehler "$beschreibung nicht bereit."
}

test_maven() {
  local phase=$1 stufe=$2 praefix=$3 datenbank=$4
  local start=$SECONDS test_port
  test_port=$(freier_testport) || exit 3
  local args=(
    -ntp
    -Dquarkus.quinoa=false
    -Dtest=SicherungPaketRoundtripTest
    "-Dquarkus.http.test-port=$test_port"
    "-Dquarkus.smallrye-openapi.store-schema-directory=$temp/openapi"
    -Darchiv.restore.e2e=true
    "-Darchiv.restore.phase=$phase"
    "-Darchiv.restore.mandanten=$mandanten_parameter"
    "-Darchiv.restore.stufe=$stufe"
    "-Darchiv.restore.quellstufe=$quellstufe"
    "-Darchiv.restore.bucket-praefix=$praefix"
    "-Darchiv.restore.state=$temp/zustand.properties"
    "-Darchiv.restore.verzeichnis=$temp/entschluesselt"
    "-Dsmallrye.config.source.file.locations=$temp/secrets"
    "-Dquarkus.datasource.jdbc.url=jdbc:postgresql://127.0.0.1:$db_port/$datenbank"
    "-Dquarkus.datasource.username=archiv_app"
    "-Dquarkus.liquibase.username=archiv_owner"
    "-Dquarkus.s3.endpoint-override=http://127.0.0.1:$minio_port"
    "-Dquarkus.s3.aws.region=us-east-1"
  )
  if [[ -n ${ARCHIV_RESTORE_PROBE_EXPORT_DIR:-} ]]; then
    args+=("-Darchiv.restore.manifest.key-file=$temp/secrets/archiv_manifest_key"
      "-Darchiv.restore.manifest.public-file=$temp/secrets/archiv_manifest_public_key"
      "-Darchiv.restore.test-ca-file=$temp/tsa-test-ca.pem")
  fi
  if (cd "$backend" && mvn "${args[@]}" test) >"$temp/$phase-test.log" 2>&1; then
    if [[ $phase == probe-ohne-oidc ]]; then
      bericht OK "Restore-Zählvergleich je Mandant: Wissensseiten, Versionen, Quellen, Dokumente, Webfreigaben, öffentliche Fragen, Benutzereinladungen" "$((SECONDS - start))"
    else
      bericht OK "Echter Sicherungs-Roundtrip: Phase $phase" "$((SECONDS - start))"
    fi
  else
    local status=$?
    bericht FEHLER "Sicherungs-Roundtrip Phase $phase (Exit $status)" "$((SECONDS - start))"
    grep -E 'Tests run:|BUILD FAILURE|\[ERROR\]' "$temp/$phase-test.log" | tail -n 12 >&2 || true
    exit 3
  fi
}

pruefe_mandantendateien() {
  local mandant datei
  for mandant in "${mandanten[@]}"; do
    for datei in "inventar-$mandant.jsonl" "bucket-$mandant.bin"; do
      [[ -s $temp/entschluesselt/$datei ]] \
        || fehler "Sicherungspaket für Mandant $mandant ist unvollständig ($datei fehlt)."
    done
  done
}

probe_sammlung_vollstaendig() {
  local erwartete vorhanden
  erwartete=$(awk -F '\t' 'NR > 1 {print $4}' "$lauf/LAUF-MANIFEST" | LC_ALL=C sort)
  vorhanden=$(find "$temp/entschluesselt-probe" -mindepth 1 -maxdepth 1 -type f \
    ! -name index -exec basename {} \; | LC_ALL=C sort)
  [[ -s $temp/entschluesselt-probe/index && $erwartete == "$vorhanden" ]]
}

simuliere_probe_gate() {
  local format lauf_id hash dateiname zeilen=0 erwartete quellen aktuelle quelllauf
  [[ -s $lauf/LAUF-MANIFEST ]] || fehler "Lauf-Manifest fehlt."
  IFS=$'\t' read -r format lauf_id < "$lauf/LAUF-MANIFEST"
  [[ $format == urinet-probe-lauf-v1 && $lauf_id == lauf-* ]] || fehler "Lauf-Manifest hat ein ungültiges Format."
  erwartete=$(awk -F '\t' 'NR > 1 {print $4}' "$lauf/LAUF-MANIFEST" | LC_ALL=C sort)
  quellen=$(cat "$voll_lauf/SHA256SUMS" "$lauf/SHA256SUMS" | awk '{print $1}' | LC_ALL=C sort -u)
  aktuelle=$(awk '{print $1}' "$lauf/SHA256SUMS" | LC_ALL=C sort)
  [[ -n $erwartete && -z $(comm -23 <(printf '%s\n' "$erwartete") <(printf '%s\n' "$quellen")) \
    && -z $(comm -23 <(printf '%s\n' "$aktuelle") <(printf '%s\n' "$erwartete")) ]] \
    || fehler "Lauf-Manifest und verschlüsselte Sicherungsartefakte sind unvollständig."

  : > "$temp/entschluesselt-probe/index"
  mkdir -p "$temp/klartext/kette"
  while IFS=$'\t' read -r art mandant position hash extra; do
    [[ -n $art && -n $mandant && -n $position && -z ${extra:-} \
      && $hash =~ ^[0-9a-f]{64}$ ]] || fehler "Lauf-Manifest enthält eine ungültige Artefaktzeile."
    quelllauf=$lauf
    dateiname=$(awk -v erwartet="$hash" '$1 == erwartet {sub(/^\*/, "", $2); print $2}' "$lauf/SHA256SUMS")
    if [[ -z $dateiname ]]; then
      quelllauf=$voll_lauf
      dateiname=$(awk -v erwartet="$hash" '$1 == erwartet {sub(/^\*/, "", $2); print $2}' "$voll_lauf/SHA256SUMS")
    fi
    [[ -n $dateiname && -s $quelllauf/$dateiname ]] || fehler "Verschlüsseltes Artefakt aus dem Manifest fehlt."
    age --decrypt --identity "$temp/probe.agekey" \
      --output "$temp/entschluesselt-probe/$hash" "$quelllauf/$dateiname"
    chmod 444 "$temp/entschluesselt-probe/$hash"
    case "$art" in
      db) klartext_datei="$temp/klartext/archiv.dump" ;;
      keycloak) klartext_datei="$temp/klartext/keycloak.dump" ;;
      realm) klartext_datei="$temp/klartext/keycloak-realm.tar" ;;
      schluessel) klartext_datei="$temp/klartext/manifest.key" ;;
      inventar) klartext_datei="$temp/klartext/inventar-$mandant.jsonl" ;;
      bucket) klartext_datei="$temp/klartext/kette/$mandant-$position.bin" ;;
      *) fehler "Unbekannte Artefaktart im Lauf-Manifest." ;;
    esac
    cp -- "$temp/entschluesselt-probe/$hash" "$klartext_datei"
    printf '%s\t%s\t%s\t%s\n' "$art" "$mandant" "$position" "$hash" \
      >> "$temp/entschluesselt-probe/index"
    ((zeilen += 1))
  done < <(awk 'NR > 1' "$lauf/LAUF-MANIFEST")
  chmod 444 "$temp/entschluesselt-probe/index"
  [[ $zeilen -eq $(awk 'END {print NR - 1}' "$lauf/LAUF-MANIFEST") ]] \
    || fehler "Gate-Simulation hat nicht alle Manifest-Artefakte gesammelt."
  probe_sammlung_vollstaendig || fehler "Gate-Simulation hat keine vollständige Artefaktsammlung erzeugt."
  bericht OK "Lauf-Manifest prüfen, synthetische Artefakte sammeln und Restore-Index schreiben" 0
}

probe_sammlung_exportieren() {
  local ziel=${ARCHIV_RESTORE_PROBE_EXPORT_DIR:-}
  [[ -n $ziel ]] || return 0
  [[ $ziel != / && ! -L $ziel ]] || fehler "Exportverzeichnis der Restore-Probe ist ungültig."
  [[ ! -e $ziel/lauf && ! -e $ziel/klartext && ! -e $ziel/sammlung && ! -e $ziel/images ]] \
    || fehler "Das Exportverzeichnis enthält bereits Restore-Dateien."
  mkdir -p "$ziel/lauf" "$ziel/klartext" "$ziel/sammlung" "$ziel/secrets"
  cp -R "$lauf/." "$ziel/lauf/"
  cp -R "$temp/klartext/." "$ziel/klartext/"
  cp -R "$temp/entschluesselt-probe/." "$ziel/sammlung/"
  cp "$temp/secrets/keycloak_admin" "$ziel/secrets/keycloak_admin"
  cp "$temp/tsa-test-ca.pem" "$ziel/tsa-test-ca.pem"
  chmod 700 "$ziel" "$ziel/lauf" "$ziel/klartext" "$ziel/sammlung" "$ziel/secrets"
  chmod -R a-w "$ziel/lauf" "$ziel/klartext" "$ziel/sammlung"
  chmod 444 "$ziel/secrets/keycloak_admin"
  [[ -n ${ARCHIV_RESTORE_PROBE_API_IMAGE:-} && -n ${ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE:-} ]] \
    || fehler "Eigene Image-Tags für den Probe-Export fehlen."
  local zielprojekt=${ARCHIV_RESTORE_UEBUNG_PROJEKT:-archiv-restore-uebung}
  [[ $zielprojekt =~ ^[a-z0-9][a-z0-9_-]{0,62}$ ]] || fehler "Name des Restore-Projekts ist ungültig."
  for image in "$ARCHIV_RESTORE_PROBE_API_IMAGE" "$ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE"; do
    if docker image inspect "$image" >/dev/null 2>&1; then
      fehler "Image-Tag für den Probe-Export ist bereits belegt: $image"
    fi
  done
  [[ $ARCHIV_RESTORE_PROBE_API_IMAGE != "$ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE" ]] \
    || fehler "Die Image-Tags für den Probe-Export müssen verschieden sein."
  docker image tag "$api_image" "$ARCHIV_RESTORE_PROBE_API_IMAGE"
  docker image tag "$keycloak_image" "$ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE"
  bash "$repo_root/tools/restore_uebung_images.sh" export "$ziel/images" "$zielprojekt" \
    "$ARCHIV_RESTORE_PROBE_API_IMAGE" "$ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE"
  bericht OK "Lauf, Klartexte, sammlung/ mit index und geprüfte Image-Dateien exportiert" "$((SECONDS))"
}

probe_gate_start() {
  if ! probe_sammlung_vollstaendig; then
    return 2
  fi
  printf 'aufgerufen\n' > "$temp/restore-gestartet"
  compose run --rm restore
}

start_dienste db minio kc

container=$(compose ps --quiet db)
for ((versuch = 0; versuch < 90; versuch++)); do
  status=$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$container")
  [[ $status == healthy ]] && break
  sleep 2
done
[[ $status == healthy ]] || fehler "PostgreSQL nicht bereit."
bericht OK "PostgreSQL bereit" 0
warte_url minio 9000 /minio/health/ready "MinIO bereit"
warte_intern kc 9000 /health/ready "Keycloak bereit"

start_dienste api
warte_intern api 9000 /q/health/ready "Quell-Anwendung bereit"

db_port=$(dienstport db 5432)
minio_port=$(dienstport minio 9000)

test_maven quelle A urinet-archiv-a- archiv

exportieren() {
  local voll=$1 start=$SECONDS
  if ARCHIV_COMPOSE_FILE="$compose_file" \
    ARCHIV_SICHERUNGSVERZEICHNIS="$temp/backup" \
    ARCHIV_MANDANTEN="${mandanten[*]}" \
    ARCHIV_AGE_EMPFAENGER_SICHERUNG="$sicherung_empfaenger" \
    ARCHIV_AGE_EMPFAENGER_PROBE="$probe_empfaenger" \
    ARCHIV_VOLLEXPORT="$voll" \
    bash "$repo_root/deploy/backup/taeglich.sh" >"$temp/taeglich.log" 2>&1; then
    bericht OK "Echter täglicher Export mit zwei Wegwerf-age-Schlüsseln" "$((SECONDS - start))"
  else
    status=$?
    bericht FEHLER "Täglicher Sicherungsexport (Exit $status)" "$((SECONDS - start))"
    tail -n 12 "$temp/taeglich.log" >&2 || true
    exit 3
  fi
}

exportieren 1
voll_lauf="$temp/backup/laeufe/$(cat "$temp/backup/.zustand/aktuell")"
test_maven zuwachs A urinet-archiv-a- archiv
exportieren 0
lauf="$temp/backup/laeufe/$(cat "$temp/backup/.zustand/aktuell")"
[[ $lauf != "$voll_lauf" ]] || fehler "Zuwachslauf fehlt."
for mandant in "${mandanten[@]}"; do
  [[ $(awk -F '\t' -v m="$mandant" '$1 == "bucket" && $2 == m {print $3}' "$lauf/LAUF-MANIFEST") == $'0\n1' ]] \
    || fehler "Bucket-Kette für Mandant $mandant enthält nicht Vollexport und Zuwachs."
done
pruefsummen_vollstaendig "$voll_lauf" && pruefsummen_pruefen "$voll_lauf" >"$temp/checksum-voll.log" 2>&1 \
  || fehler "Prüfsummen des Vollexports sind ungültig."
[[ -n $lauf && -s $lauf/FERTIG && -s $lauf/SHA256SUMS ]] || fehler "Vollständiger Sicherungslauf fehlt."
pruefsummen_vollstaendig "$lauf" || fehler "SHA256SUMS nennt nicht genau die verschlüsselten Dateien des Laufs."
if pruefsummen_pruefen "$lauf" >"$temp/checksum.log" 2>&1; then
  bericht OK "SHA256SUMS des Sicherungspakets prüfen" 0
else
  tail -n 8 "$temp/checksum.log" >&2 || true
  fehler "SHA256SUMS-Prüfung fehlgeschlagen."
fi

erste_datei=$(awk 'NR == 1 { print $2; exit }' "$lauf/SHA256SUMS")
[[ -n $erste_datei && -s $lauf/$erste_datei ]] || fehler "Sicherungsartefakt fehlt."
if age --decrypt --identity "$temp/falsch.agekey" --output /dev/null "$lauf/$erste_datei" \
  >/dev/null 2>&1; then
  fehler "Falscher age-Schlüssel wurde nicht zurückgewiesen."
fi
bericht OK "Falschen age-Schlüssel zurückweisen" 0

mkdir "$temp/manipuliert"
cp -- "$lauf"/*.age "$temp/manipuliert/"
# Nur die erste Prüfsumme ersetzen; Trennzeichen und Dateiname bleiben, damit «--strict» die Zeile als gültig
# formatiert annimmt und allein der falsche Hash zur Ablehnung führt.
sed -E "1s/^[0-9a-fA-F]{64}/$(printf '%064d' 0)/" "$lauf/SHA256SUMS" > "$temp/manipuliert/SHA256SUMS"
cmp -s -- "$lauf/SHA256SUMS" "$temp/manipuliert/SHA256SUMS" && fehler "SHA256SUMS konnte nicht manipuliert werden."
if pruefsummen_pruefen "$temp/manipuliert" >/dev/null 2>&1; then
  fehler "Manipulierte SHA256SUMS wurde nicht zurückgewiesen."
fi
bericht OK "Manipulierte SHA256SUMS zurückweisen" 0

for artefakt in "$lauf"/*.age; do
  dateiname=${artefakt##*/}
  age --decrypt --identity "$temp/sicherung.agekey" --output "$temp/entschluesselt/${dateiname%.age}" "$artefakt"
  age --decrypt --identity "$temp/probe.agekey" \
    --output "$temp/entschluesselt-vergleich/${dateiname%.age}" "$artefakt"
  cmp -- "$temp/entschluesselt/${dateiname%.age}" "$temp/entschluesselt-vergleich/${dateiname%.age}" \
    || fehler "Sicherungs- und Probe-Schlüssel liefern verschiedene Exportdateien."
done
pruefe_mandantendateien
tar -tf "$temp/entschluesselt/keycloak-realm.tar" >/dev/null \
  || fehler "Wiederhergestelltes Keycloak-Realm-Archiv ist ungültig."
openssl pkey -in "$temp/entschluesselt/manifest.key" -noout >/dev/null 2>&1 \
  || fehler "Wiederhergestellter Manifest-Schlüssel ist ungültig."
bericht OK "Alle Sicherungsartefakte mit beiden Wegwerf-Schlüsseln entschlüsseln" 0

simuliere_probe_gate
fehlender_hash=$(awk -F '\t' 'NR > 1 {print $4; exit}' "$lauf/LAUF-MANIFEST")
mv -- "$temp/entschluesselt-probe/$fehlender_hash" "$temp/fehlendes-artefakt"
if probe_gate_start >"$temp/probe-fehlt.log" 2>&1; then
  fehler "Unvollständige Probe-Sammlung wurde nicht zurückgewiesen."
fi
[[ ! -e $temp/restore-gestartet ]] || fehler "Restore wurde trotz fehlendem Artefakt gestartet."
mv -- "$temp/fehlendes-artefakt" "$temp/entschluesselt-probe/$fehlender_hash"
probe_sammlung_vollstaendig || fehler "Probe-Sammlung konnte für den vollständigen Lauf nicht repariert werden."
bericht OK "Fehlendes Artefakt vor API-Stopp zurückweisen" 0
compose stop api kc >/dev/null || fehler "Quell-Anwendung konnte vor dem Restore nicht angehalten werden."
test_maven probe-buckets P urinet-archiv-p- archiv

chmod 0555 "$temp/entschluesselt-probe"
probe_sammlung_exportieren
if [[ -n ${ARCHIV_RESTORE_PROBE_EXPORT_DIR:-} ]]; then
  bericht OK "Fixture-Erzeugung für den lokalen Ende-zu-Ende-Lauf abgeschlossen" "$((SECONDS))"
  exit 0
fi

start=$SECONDS
if probe_gate_start >"$temp/probe-restore.log" 2>&1; then
  bericht OK "compose run --rm restore, Anmeldung je Mandant und Prüflauf" "$((SECONDS - start))"
else
  status=$?
  bericht FEHLER "compose run --rm restore (Exit $status)" "$((SECONDS - start))"
  tail -n 20 "$temp/probe-restore.log" >&2 || true
  compose logs --no-color --tail 40 restore_db realm_import kc_restore api_restore restore_auth restore_vorbereitung >&2 || true
  exit 3
fi
# Der Restore ist hier schon erfolgreich. Trotzdem Abbruch, wenn die Logs nicht
# lesbar sind: Das Übungsprotokoll muss den wiederhergestellten Schalterwert
# belegen, und ein Compose-Fehler an dieser Stelle verdeckt sonst einen kaputten
# Stack für die folgenden Zählvergleiche.
restore_logs=$(compose logs --no-color --no-log-prefix restore_db) \
  || fehler "Wiederhergestellter Schalter «nur Tailnet» konnte nicht gelesen werden."
# Erster Treffer: Nach dem Rücksetzen folgt die Zeile «… zurückgesetzt: f».
restore_schalter=$(printf '%s\n' "$restore_logs" \
  | grep -E '^Wiederhergestellter Schalter «nur Tailnet»: [tf]$' | head -n 1 || true)
if [[ -n $restore_schalter ]]; then
  printf '%s\n' "$restore_schalter"
else
  # Ältere Sicherungen ohne Tabelle zugang_einstellung schreiben keine Zeile.
  printf 'HINWEIS Wiederhergestellter Schalter «nur Tailnet» fehlt im Restore-Protokoll.\n'
fi

erwartet_geloescht=${ARCHIV_RESTORE_UEBUNG_ERWARTET_GELOESCHT:-2}
[[ $erwartet_geloescht == 2 || $erwartet_geloescht == 3 ]] \
  || fehler "Erwartung für gelöschte Versionen ist ungültig."
restore_zaehler=$(python3 - "$erwartet_geloescht" "${mandanten[@]}" <<'PY'
import json
import sys

geloescht = int(sys.argv[1])
print(json.dumps([geloescht if mandant == "urinet" else 0 for mandant in sorted(sys.argv[2:])]))
PY
)
if ! jq -s -R -e --argjson erwartet "$restore_zaehler" --argjson anzahl "${#mandanten[@]}" '
  [split("\n")[] | fromjson? | select(type == "object")] as $berichte |
  [$berichte[] | select(has("seitherGeloescht"))] as $restore |
  [$berichte[] | select(has("dokumentIds") and has("zaehler"))] as $sperren |
  [$berichte[] | select(has("laufId") and has("zaehler"))] as $prueflaeufe |
  ($restore | length == $anzahl) and
  ([$restore[].seitherGeloescht] == $erwartet) and
  (all($restore[]; .abweichend == 0 and .ueberzaehlig == 0 and .fehlendInKette == 0)) and
  ($sperren | length == $anzahl) and (all($sperren[]; all(.zaehler[]; . == 0))) and
  ($prueflaeufe | length == $anzahl) and (all($prueflaeufe[]; .zaehler.abweichungen == 0))
' "$temp/probe-restore.log" >/dev/null; then
  jq -s -R -c '
    [split("\n")[] | fromjson? | select(type == "object") |
      if has("seitherGeloescht") then
        {abweichend, ueberzaehlig, fehlendInKette, seitherGeloescht}
      elif has("dokumentIds") then {sperren: .zaehler}
      elif has("laufId") then {prueflauf: .zaehler.abweichungen}
      else empty end]
  ' "$temp/probe-restore.log" >&2
  fehler "Restore-Berichte entsprechen nicht den erwarteten Zählern."
fi
[[ $erwartet_geloescht == 2 ]] || fehler "Die absichtlich falsche Erwartung darf nicht erfolgreich sein."
bericht OK "Restore-, Sperren- und Prüflaufzähler geprüft" 0

test_maven probe-ohne-oidc P urinet-archiv-p- archiv_restore

bericht OK "Vollständiger lokaler Sicherungs-Roundtrip abgeschlossen" "$((SECONDS))"

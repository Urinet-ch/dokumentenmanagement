#!/usr/bin/env bash
set -euo pipefail
umask 077

repo_root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)
override_file="$repo_root/tools/probe-lokal.override.yml"
temp=$(mktemp -d "$repo_root/.archiv-probe-lokal.XXXXXX")
chmod 700 "$temp"
lauf=${temp##*/}
lauf=${lauf//./-}
lauf=$(printf '%s' "$lauf" | tr '[:upper:]' '[:lower:]')
lauf=${lauf#-}
fixture_root="$temp/runtime"
events_pid=
run_pid=
aktuelles_projekt=
aktuelles_compose_file=
status=0

voraussetzung() {
  command -v "$1" >/dev/null 2>&1 || {
    printf 'Voraussetzung fehlt: %s\n' "$1" >&2
    exit 2
  }
}

bericht() {
  printf '%-8s %s (%ss)\n' "$1" "$2" "$3"
}

compose() {
  docker compose --project-name "$aktuelles_projekt" --file "$aktuelles_compose_file" \
    --file "$override_file" "$@"
}

stoppe_pid() {
  local pid=$1
  [[ -n $pid ]] || return 0
  if kill -0 "$pid" 2>/dev/null; then
    kill "$pid"
    wait "$pid" 2>/dev/null || true
  fi
}

raeume_projekt_auf() {
  local projekt=$1
  [[ -n $projekt ]] || return 0
  if docker container inspect "$projekt-minio" >/dev/null 2>&1; then
    if [[ $(docker inspect --format '{{index .Config.Labels "com.docker.compose.project"}}' "$projekt-minio") == "$projekt" ]]; then
      docker rm --force "$projekt-minio" >/dev/null || status=3
    else
      printf 'MinIO-Container gehört nicht zum eigenen Projekt: %s\n' "$projekt" >&2
      status=3
    fi
  fi
  if ! docker compose --project-name "$projekt" --file "$aktuelles_compose_file" --file "$override_file" \
    down --remove-orphans --volumes --timeout 20 >/dev/null; then
    printf 'Eigener Restore-Compose-Stack konnte nicht entfernt werden: %s\n' "$projekt" >&2
    status=3
  fi
}

aufräumen() {
  local code=$?
  trap - EXIT INT TERM
  stoppe_pid "$run_pid"
  stoppe_pid "$events_pid"
  raeume_projekt_auf "$aktuelles_projekt"
  if [[ -f $temp/eigene-images ]]; then
    while IFS= read -r image; do
      if docker image inspect "$image" >/dev/null 2>&1; then
        docker image rm "$image" >/dev/null || status=3
      fi
    done < "$temp/eigene-images"
  fi
  if ! rm -rf -- "$temp"; then
    printf 'Temporäre Restore-Probe-Daten konnten nicht entfernt werden.\n' >&2
    status=3
  fi
  (( code == 0 )) || status=$code
  exit "$status"
}
trap aufräumen EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

for programm in bash docker git mvn java age age-keygen openssl python3 curl tar; do
  voraussetzung "$programm"
done
docker info >/dev/null 2>&1 || {
  printf 'Docker ist nicht verfügbar.\n' >&2
  exit 2
}
git -C "$repo_root" rev-parse --verify "pr-897^{commit}" >/dev/null 2>&1 || {
  printf 'Der lokale Nur-Lese-Ref pr-897 fehlt; zuerst git fetch origin pull/897/head:pr-897 ausführen.\n' >&2
  exit 2
}
pr_ref=$(git -C "$repo_root" rev-parse --verify "pr-897^{commit}") || {
  printf 'Der lokale Nur-Lese-Ref pr-897 konnte nicht ermittelt werden.\n' >&2
  exit 2
}
[[ -f $override_file ]] || {
  printf 'Datei fehlt: %s\n' "$override_file" >&2
  exit 2
}

mkdir -p "$fixture_root/secrets" "$fixture_root/sammlung" "$temp/logs" "$temp/metrics"
archive_source="$temp/pr-897"
mkdir -p "$archive_source"
git -C "$repo_root" archive --format=tar "$pr_ref" backend deploy/probe/compose.yml docs/manifest-schluessel.pub.pem \
  deploy/infomaniak/sftp deploy/infomaniak/keycloak deploy/keycloak/realm-export.json \
  tools/drive_import tools/wissen_paket \
  | tar -xpf - -C "$archive_source"
main_compose_file="$repo_root/deploy/probe/compose.yml"
export ARCHIV_PROBE_LOCAL_ROOT=$fixture_root
export ARCHIV_RESTORE_PROBE_EXPORT_DIR=$fixture_root
export TMPDIR="$temp/fixture-tmp"
mkdir -p "$TMPDIR"

export ARCHIV_PROBE_API_IMAGE="archiv:probe-api-$lauf"
export ARCHIV_PROBE_KEYCLOAK_IMAGE="archiv:probe-kc-$lauf"
export ARCHIV_PROBE_DB_IMAGE="archiv:probe-db-$lauf"
alt_image="archiv:probe-alt-$lauf"
alt_kc_image="archiv:probe-alt-kc-$lauf"
for image in "$ARCHIV_PROBE_API_IMAGE" "$ARCHIV_PROBE_KEYCLOAK_IMAGE" "$ARCHIV_PROBE_DB_IMAGE" "$alt_image" "$alt_kc_image"; do
  if docker image inspect "$image" >/dev/null 2>&1; then
    printf 'Image-Tag ist bereits belegt und bleibt unverändert: %s\n' "$image" >&2
    exit 2
  fi
done
printf '%s\n' "$ARCHIV_PROBE_API_IMAGE" "$ARCHIV_PROBE_KEYCLOAK_IMAGE" "$ARCHIV_PROBE_DB_IMAGE" "$alt_image" "$alt_kc_image" \
  > "$temp/eigene-images"
export ARCHIV_RESTORE_PROBE_API_IMAGE=$ARCHIV_PROBE_API_IMAGE
export ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE=$ARCHIV_PROBE_KEYCLOAK_IMAGE

for name in archiv_db_app archiv_db_owner archiv_db_postgres archiv_api_token_pepper keycloak_db; do
  openssl rand -hex 32 > "$fixture_root/secrets/$name"
done
openssl rand -base64 32 > "$fixture_root/secrets/namenssperre_salz"
openssl rand -hex 16 > "$fixture_root/secrets/s3_probe_zugang_id"
openssl rand -hex 32 > "$fixture_root/secrets/s3_probe_zugang_geheimnis"

python3 - "$fixture_root/secrets" <<'PY'
import base64
import hashlib
import hmac
import os
import pathlib
import sys

secrets = pathlib.Path(sys.argv[1])
for name in ("archiv_db_owner", "archiv_db_app", "keycloak_db"):
    password = (secrets / name).read_bytes().strip()
    salt = os.urandom(16)
    salted = hashlib.pbkdf2_hmac("sha256", password, salt, 4096)
    client_key = hmac.new(salted, b"Client Key", hashlib.sha256).digest()
    stored_key = hashlib.sha256(client_key).digest()
    server_key = hmac.new(salted, b"Server Key", hashlib.sha256).digest()
    verifier = "SCRAM-SHA-256$4096:{}${}:{}".format(
        base64.b64encode(salt).decode(),
        base64.b64encode(stored_key).decode(),
        base64.b64encode(server_key).decode(),
    )
    (secrets / (name + "_scram")).write_text(verifier + "\n", encoding="ascii")
PY
chmod 444 "$fixture_root/secrets/"*

printf 'Baue das PostgreSQL-Image mit pgvector für die Restore-Probe.\n'
docker build --quiet --tag "$ARCHIV_PROBE_DB_IMAGE" --file "$repo_root/deploy/infomaniak/db/Dockerfile" \
  "$repo_root/deploy/infomaniak/db" >/dev/null

printf 'Erzeuge synthetische Dumps, Realm, Inventare und Bucket-Teile über den bestehenden Sicherungslauf.\n'
if ARCHIV_RESTORE_PROBE_EXPORT_DIR="$fixture_root" \
  bash "$repo_root/deploy/backup/restore-uebung-lokal.sh" >"$temp/logs/fixture.log" 2>&1; then
  bericht OK "Synthetische Restore-Sammlung bereit" 0
else
  code=$?
  printf 'Synthetische Restore-Sammlung konnte nicht erzeugt werden (Exit %s).\n' "$code" >&2
  grep -E '^(FEHLER|BUILD FAILURE|\[ERROR\])' "$temp/logs/fixture.log" | tail -n 8 >&2 || true
  exit 3
fi
runtime_admin="$temp/runtime-admin"
openssl rand -hex 32 > "$runtime_admin"
while cmp -s "$runtime_admin" "$fixture_root/secrets/keycloak_admin"; do
  openssl rand -hex 32 > "$runtime_admin"
done
mv "$runtime_admin" "$fixture_root/secrets/keycloak_admin"
chmod 444 "$fixture_root/secrets/keycloak_admin"

if ! awk -F '\t' '
  NF != 4 || $4 !~ /^[0-9a-f]{64}$/ { exit 1 }
  END { if (NR < 8) exit 1 }
' "$fixture_root/sammlung/index"; then
  printf 'Restore-Index ist unvollständig oder ungültig.\n' >&2
  exit 3
fi
manifest_hash=
while IFS=$'\t' read -r art mandant position hash; do
  [[ -s $fixture_root/sammlung/$hash ]] || {
    printf 'Restore-Artefakt fehlt: %s\n' "$art" >&2
    exit 3
  }
  if [[ $art == schluessel ]]; then
    if [[ -n $manifest_hash || $mandant != - || $position != - ]]; then
      printf 'Restore-Index enthält einen ungültigen oder mehrfachen Manifest-Schlüssel.\n' >&2
      exit 3
    fi
    manifest_hash=$hash
  fi
done < "$fixture_root/sammlung/index"
[[ -n $manifest_hash ]] || {
  printf 'Manifest-Schlüssel fehlt im Restore-Index.\n' >&2
  exit 3
}
openssl pkey -in "$fixture_root/sammlung/$manifest_hash" -pubout \
  -out "$fixture_root/manifest-probe.pub.pem" || {
  printf 'Öffentlicher Schlüssel der synthetischen Sammlung konnte nicht erzeugt werden.\n' >&2
  exit 3
}
chmod 444 "$fixture_root/manifest-probe.pub.pem"

preflight_project_resources() {
  local project=$1 volume network container
  container=$(docker ps --all --quiet --filter "label=com.docker.compose.project=$project") || {
    printf 'Compose-Projekt konnte nicht geprüft werden: %s\n' "$project" >&2
    return 2
  }
  if [[ -n $container ]]; then
    printf 'Compose-Projekt ist bereits belegt: %s\n' "$project" >&2
    return 2
  fi
  for volume in "$project-daten" "$project-arbeit" "$project-restore-sammlung"; do
    if docker volume inspect "$volume" >/dev/null 2>&1; then
      printf 'Wegwerf-Volume besteht bereits und wird nicht angerührt: %s\n' "$volume" >&2
      return 2
    fi
  done
  for network in "$project-intern" "$project-ausgang" "${project}_intern" "${project}_ausgang"; do
    if docker network inspect "$network" >/dev/null 2>&1; then
      printf 'Probe-Netzwerk ist bereits belegt: %s\n' "$network" >&2
      return 2
    fi
  done
  if docker container inspect "$project-minio" >/dev/null 2>&1; then
    printf 'Der eigene MinIO-Containername ist bereits belegt: %s\n' "$project-minio" >&2
    return 2
  fi
}

start_minio() {
  local project=$1 network=$2 health_file=$3 port versuch
  local minio_id minio_secret curl_config http
  minio_id=$(< "$fixture_root/secrets/s3_probe_zugang_id")
  minio_secret=$(< "$fixture_root/secrets/s3_probe_zugang_geheimnis")
  docker run --detach --name "$project-minio" --network "$network" --network-alias minio \
    --label "com.docker.compose.project=$project" --label com.docker.compose.service=minio \
    --memory 128m --cpus 0.1 --tmpfs /tmp/daten \
    --publish 127.0.0.1::9000 \
    --env "MINIO_ROOT_USER=$minio_id" --env "MINIO_ROOT_PASSWORD=$minio_secret" \
    cgr.dev/chainguard/minio:latest@sha256:f6ecf956e424c4c2e1fc441a1066a49bf6fc941712572799185bc9670a595990 \
    server /tmp/daten >/dev/null
  port=$(docker port "$project-minio" 9000/tcp)
  port=${port##*:}
  [[ $port =~ ^[0-9]+$ ]] || return 3
  for ((versuch = 0; versuch < 60; versuch++)); do
    if curl --fail --silent --max-time 2 "http://127.0.0.1:$port/minio/health/ready" >/dev/null; then
      break
    fi
    sleep 1
  done
  (( versuch < 60 )) || return 3
  printf 'minio|%s\n' "$(date +%s)" >> "$health_file"
  curl_config="$temp/minio-curl.conf"
  printf 'aws-sigv4 = "aws:amz:us-east-1:s3"\nuser = "%s:%s"\n' \
    "$minio_id" "$minio_secret" > "$curl_config"
  chmod 600 "$curl_config"
  # Ziel-Buckets aus dem Sicherungsindex ableiten, damit ein neuer Mandant hier nicht vergessen geht.
  while IFS= read -r bucket; do
    if ! http=$(curl --config "$curl_config" --silent --output /dev/null --write-out '%{http_code}' \
      --max-time 10 --request PUT --header 'x-amz-bucket-object-lock-enabled: true' \
      "http://127.0.0.1:$port/$bucket"); then
      printf 'MinIO-Bucket konnte nicht vorbereitet werden (keine HTTP-Antwort).\n' >&2
      return 3
    fi
    if [[ $http != 200 ]]; then
      printf 'MinIO-Bucket konnte nicht vorbereitet werden (HTTP %s).\n' "$http" >&2
      return 3
    fi
  done < <(awk -F '\t' '$2 != "-" { print "urinet-archiv-p-" $2 }' "$fixture_root/sammlung/index" | sort -u)
}

sample_stats() {
  local project=$1 stats_file=$2 id
  local -a ids=()
  while IFS= read -r id; do
    [[ -n $id ]] && ids+=("$id")
  done < <(docker ps --quiet --filter "label=com.docker.compose.project=$project")
  if ((${#ids[@]})); then
    if ! docker stats --no-stream --format '{{.Name}}|{{.MemUsage}}' "${ids[@]}" \
      >> "$stats_file" 2>/dev/null; then
      printf 'Warnung: Eine docker-stats-Stichprobe für das Projekt %s ist fehlgeschlagen.\n' "$project" >&2
    fi
  fi
}

sample_health() {
  local project=$1 health_file=$2 id fields name service health now
  while IFS= read -r id; do
    [[ -n $id ]] || continue
    fields=$(docker inspect --format \
      '{{.Name}}|{{index .Config.Labels "com.docker.compose.service"}}|{{.State.Status}}|{{if .State.Health}}{{.State.Health.Status}}{{else}}-{{end}}' \
      "$id" 2>/dev/null) || continue
    IFS='|' read -r name service _ health <<< "$fields"
    if [[ $health == healthy ]] && ! grep -q "^$service|" "$health_file" 2>/dev/null; then
      now=$(date +%s)
      printf '%s|%s\n' "$service" "$now" >> "$health_file"
    fi
  done < <(docker ps --quiet --filter "label=com.docker.compose.project=$project")
}

collect_states() {
  local project=$1 output=$2 id
  : > "$output"
  while IFS= read -r id; do
    [[ -n $id ]] || continue
    docker inspect --format \
      '{{.Name}}|{{index .Config.Labels "com.docker.compose.service"}}|{{.State.Status}}|{{.State.ExitCode}}|{{.State.OOMKilled}}|{{.State.StartedAt}}|{{.State.FinishedAt}}|{{if .State.Health}}{{.State.Health.Status}}{{else}}-{{end}}' \
      "$id" >> "$output"
  done < <(docker ps --all --quiet --filter "label=com.docker.compose.project=$project")
}

collect_safe_logs() {
  local project=$1 output=$2 id service
  while IFS= read -r id; do
    [[ -n $id ]] || continue
    service=$(docker inspect --format \
      '{{index .Config.Labels "com.docker.compose.service"}}' "$id" 2>/dev/null) || continue
    case "$service" in
      api|kc|realm-import|restore-auth|restore-db|restore-vorbereitung)
        docker logs "$id" 2>&1 \
          | grep -Ei 'invalid_grant|Restore-Anmeldung fehlgeschlagen|Restore-(Vorbereitung|Probe) fehlgeschlagen|Restore fehlgeschlagen: Phase|OutOfMemoryError: Direct buffer memory' \
          >> "$output" || true
        ;;
    esac
  done < <(docker ps --all --quiet --filter "label=com.docker.compose.project=$project")
}

show_diagnostics() {
  local log=$1
  [[ -f $log ]] || return 0
  grep -Ei 'invalid_grant|Restore-(Vorbereitung|Probe) fehlgeschlagen|Restore-Anmeldung fehlgeschlagen|dependency failed|OOMKilled|OutOfMemoryError' \
    "$log" \
    | sed -E 's#https?://[^[:space:]]+#<Endpunkt>#g; s/([0-9]{1,3}\.){3}[0-9]{1,3}/<Adresse>/g; s/[[:alnum:].-]+:[0-9]{2,5}/<Dienst>/g' \
    | head -n 8 || true
}

run_probe() {
  local label=$1 project=$2 base_compose=$3 log="$temp/logs/$1.log" stats="$temp/metrics/$1-stats.tsv"
  local events="$temp/metrics/$1-events.jsonl" health="$temp/metrics/$1-health.tsv"
  local states="$temp/metrics/$1-states.tsv"
  local start=$SECONDS run_status
  : > "$stats" "$health"
  preflight_project_resources "$project" || return $?
  aktuelles_projekt=$project
  aktuelles_compose_file=$base_compose
  export COMPOSE_PROJECT_NAME=$project
  export ARCHIV_PROBE_S3_ENDPOINT=http://minio:9000
  export ARCHIV_PROBE_S3_REGION=us-east-1
  compose config --quiet || return $?
  compose up --detach db >/dev/null || return $?
  compose create restore >/dev/null || return $?
  local network_id network
  network_id=$(docker network ls --quiet \
    --filter "label=com.docker.compose.project=$project" \
    --filter label=com.docker.compose.network=ausgang)
  [[ -n $network_id ]] || {
    printf 'Das eigene ausgehende Probe-Netz wurde nicht angelegt.\n' >&2
    return 3
  }
  network=$(docker network inspect --format '{{.Name}}' "$network_id")
  docker network inspect "$network" >/dev/null
  if ! start_minio "$project" "$network" "$health"; then
    raeume_projekt_auf "$project"
    aktuelles_projekt=
    aktuelles_compose_file=
    return 3
  fi

  docker events --filter type=container \
    --filter "label=com.docker.compose.project=$project" --format '{{json .}}' > "$events" &
  events_pid=$!
  start=$SECONDS
  compose run --rm --no-TTY restore > "$log" 2>&1 &
  run_pid=$!
  while kill -0 "$run_pid" 2>/dev/null; do
    sample_stats "$project" "$stats"
    sample_health "$project" "$health"
    sleep 1
  done
  if wait "$run_pid"; then
    run_status=0
  else
    run_status=$?
  fi
  run_pid=
  sample_stats "$project" "$stats"
  sample_health "$project" "$health"
  collect_safe_logs "$project" "$log"
  stoppe_pid "$events_pid"
  events_pid=
  collect_states "$project" "$states"
  bericht "$([[ $run_status == 0 ]] && printf OK || printf FEHLER)" \
    "Probe-Lauf $label (Exit $run_status)" "$((SECONDS - start))"
  python3 - "$project" "$stats" "$health" "$states" "$events" "$run_status" <<'PY'
import datetime
import json
import pathlib
import re
import sys

project, stats_path, health_path, states_path, events_path, restore_exit = sys.argv[1:]
services = ("db", "restore-db", "realm-import", "minio", "kc", "api", "restore-auth",
            "restore-vorbereitung", "restore")
peaks = {}

def mib(value):
    match = re.match(r"\s*([0-9.]+)\s*(B|KiB|MiB|GiB|kB|MB|GB)", value)
    if not match:
        return None
    scales = {
        "B": 1 / 1048576,
        "KiB": 1 / 1024,
        "MiB": 1,
        "GiB": 1024,
        "kB": 1000 / 1048576,
        "MB": 1000000 / 1048576,
        "GB": 1000000000 / 1048576,
    }
    return float(match.group(1)) * scales[match.group(2)]

def service_for(name, label):
    if label in services:
        return label
    clean = name.lstrip("/")
    if clean.startswith(project + "-"):
        clean = clean[len(project) + 1:]
    elif clean.startswith(project + "_"):
        clean = clean[len(project) + 1:]
    for service in sorted(services, key=len, reverse=True):
        if clean == service or clean.startswith(service + "-") or clean.startswith(service + "_"):
            return service
    return None

for line in pathlib.Path(stats_path).read_text(encoding="utf-8").splitlines():
    if "|" not in line:
        continue
    name, usage = line.split("|", 1)
    service = service_for(name, "")
    value = mib(usage.split("/", 1)[0])
    if service and value is not None:
        peaks[service] = max(peaks.get(service, 0), value)

health = {}
for line in pathlib.Path(health_path).read_text(encoding="utf-8").splitlines():
    if "|" in line:
        service, epoch = line.split("|", 1)
        health.setdefault(service, int(epoch))

states = {}
for line in pathlib.Path(states_path).read_text(encoding="utf-8").splitlines():
    fields = line.split("|")
    if len(fields) != 8:
        continue
    name, service, container_status, exit_code, oom, started, finished, health_status = fields
    service = service_for(name, service)
    if service:
        states[service] = {
            "status": container_status,
            "exit": exit_code,
            "oom": oom,
            "started": started,
            "finished": finished,
            "health": health_status,
        }

events = {}
for line in pathlib.Path(events_path).read_text(encoding="utf-8").splitlines():
    try:
        event = json.loads(line)
    except json.JSONDecodeError:
        continue
    attrs = event.get("Actor", {}).get("Attributes", {})
    service = service_for(attrs.get("name", ""), attrs.get("com.docker.compose.service", ""))
    if not service:
        continue
    action = event.get("Action", "")
    timestamp = event.get("timeNano", 0) / 1_000_000_000
    item = events.setdefault(service, {"oom": False, "start": None, "die": None})
    if action == "oom":
        item["oom"] = True
    elif action == "start":
        item["start"] = timestamp
    elif action == "die":
        item["die"] = timestamp

def seconds_between(first, second):
    try:
        left = datetime.datetime.fromisoformat(first.replace("Z", "+00:00"))
        right = datetime.datetime.fromisoformat(second.replace("Z", "+00:00"))
        return max(0, round((right - left).total_seconds()))
    except (ValueError, TypeError):
        return None

print("Dienst        Exit  OOMKilled  Start/Laufdauer  RAM-Spitze (docker stats)")
for service in services:
    state = states.get(service, {})
    event = events.get(service, {})
    if service == "restore":
        exit_value = restore_exit
    elif state.get("status") == "running":
        exit_value = "läuft"
    else:
        exit_value = state.get("exit", "-")
    oom = "ja" if state.get("oom") == "true" or event.get("oom") else "nein"
    duration = None
    if service in health and state.get("started"):
        duration = seconds_between(state["started"], datetime.datetime.fromtimestamp(
            health[service], datetime.timezone.utc
        ).isoformat())
    elif state.get("started") and state.get("finished") and not state["finished"].startswith("0001-"):
        duration = seconds_between(state["started"], state["finished"])
    elif event.get("start") is not None and event.get("die") is not None:
        duration = round(event["die"] - event["start"])
    duration_text = "{} s".format(duration) if duration is not None else "—"
    memory = "{:.1f} MiB".format(peaks[service]) if service in peaks else "nicht erfasst"
    print("{:<13} {:<5} {:<10} {:<15} {}".format(service, exit_value, oom, duration_text, memory))
PY
  if grep -qi 'Direct buffer memory' "$log"; then
    printf 'API: OutOfMemoryError Direct buffer memory unter MaxDirectMemorySize=16m beobachtet.\n'
  else
    printf 'API: kein Direct-buffer-OOM unter MaxDirectMemorySize=16m beobachtet.\n'
  fi
  raeume_projekt_auf "$project"
  aktuelles_projekt=
  aktuelles_compose_file=
  return "$run_status"
}

printf 'Erzeuge SCRAM-Verifier und Wegwerf-Secrets ausschliesslich im temporären Verzeichnis.\n'
printf 'Führe die Probe mit dem Image des aktuellen Worktrees aus und vergleiche danach den Nur-Lese-Ref pr-897.\n'

if run_probe aktuell "archiv-probe-lokal-$lauf-main" "$main_compose_file"; then
  main_status=0
else
  main_status=$?
fi
if [[ ! -f $temp/logs/aktuell.log ]]; then
  printf 'Hauptlauf wurde vor dem Start von compose run abgebrochen.\n' >&2
  exit 3
fi
printf 'Ergebnis aktueller Worktree: Exit %s; sichere Diagnose:\n' "$main_status"
show_diagnostics "$temp/logs/aktuell.log"
if (( main_status != 0 )); then
  exit 3
fi

printf 'Baue die API aus pr-897 (%s).\n' "$pr_ref"
mvn -ntp -f "$archive_source/backend/pom.xml" \
  "-Dquarkus.smallrye-openapi.store-schema-directory=$temp/openapi-pr" -DskipTests package \
  > "$temp/logs/pr-897-build.log" 2>&1 || {
    grep -E 'BUILD FAILURE|\[ERROR\]' "$temp/logs/pr-897-build.log" | tail -n 12 >&2 || true
    exit 3
  }
docker build --quiet --target archiv --tag "$alt_image" \
  --file "$archive_source/backend/src/main/docker/Dockerfile.jvm" \
  "$archive_source/backend" >/dev/null
docker build --quiet --tag "$alt_kc_image" --file "$archive_source/deploy/infomaniak/keycloak/Dockerfile" \
  "$archive_source/deploy" >/dev/null
export ARCHIV_PROBE_API_IMAGE=$alt_image
export ARCHIV_PROBE_KEYCLOAK_IMAGE=$alt_kc_image

if run_probe pr-897 "archiv-probe-lokal-$lauf-pr897" "$archive_source/deploy/probe/compose.yml"; then
  pr_status=0
else
  pr_status=$?
fi
if (( pr_status == 0 )); then
  printf 'Ergebnis #897: Restore-Probe einschliesslich Anmeldung und Prüflauf abgeschlossen.\n'
else
  printf 'Ergebnis #897: Exit %s; sichere Phasen-Diagnose:\n' "$pr_status"
  show_diagnostics "$temp/logs/pr-897.log" >&2
  exit 3
fi

printf 'Aktueller Worktree und Vergleichs-Ref wurden mit denselben synthetischen Restore-Artefakten geprüft.\n'

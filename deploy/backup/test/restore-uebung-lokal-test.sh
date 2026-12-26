#!/usr/bin/env bash
set -Eeuo pipefail

repo_root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../../.." && pwd -P)
source "$repo_root/deploy/backup/test/shelltest-diagnose.sh"
script="$repo_root/deploy/backup/restore-uebung-lokal.sh"
port_script="$repo_root/deploy/backup/test/freier-testport.py"
compose_file="$repo_root/deploy/backup/test/restore-compose.yml"
production_compose_file="$repo_root/deploy/infomaniak/compose.yml"
properties_file="$repo_root/backend/src/main/resources/application.properties"
runbook="$repo_root/docs/betrieb/restore-probe-diagnose.md"
temp=$(mktemp -d)
shelltest_start "$temp"

test_port=$(python3 "$port_script")
assert grep -Eq '^[0-9]+$' <<<"$test_port"
assert test "$test_port" -gt 0
assert test "$test_port" -le 65535
python3 - "$test_port" <<'PY'
import socket
import sys

with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
    sock.bind(("", int(sys.argv[1])))
PY
# shellcheck disable=SC2016 # Die gesuchten Ausdrücke sind wörtliche Skripttexte.
assert grep -Fq 'python3 "$repo_root/deploy/backup/test/freier-testport.py"' "$script"
# shellcheck disable=SC2016
assert grep -Fq '"-Dquarkus.http.test-port=$test_port"' "$script"
assert grep -Fq 'cp -R "$temp/entschluesselt-probe/." "$ziel/sammlung/"' "$script"
assert grep -Fq 'mkdir -p "$ziel/lauf" "$ziel/klartext" "$ziel/sammlung" "$ziel/secrets"' "$script"
assert test -z "$(grep -n '19004' "$script" "$repo_root/tools/probe-lokal.sh" || true)"
assert grep -Fq 'Wiederhergestellter Schalter «nur Tailnet»: [tf]$' "$script"
assert grep -Fq 'echo "Schalter «nur Tailnet» zurückgesetzt: $$zugang_aus"' "$compose_file"
assert test -z "$(grep -n "Wiederhergestellter Schalter «nur Tailnet»: .*zugang_aus" "$compose_file" || true)"
assert grep -Fq 'archiv_probe_restore_sammlung' "$runbook"
assert grep -Fq 'com.docker.compose.project' "$runbook"
assert grep -Fq 'archiv_probe_restore_sammlung archiv-probe restore_sammlung' "$runbook"
assert grep -Fq 'docker volume rm archiv_probe_restore_sammlung' "$runbook"

bin="$temp/bin"
mkdir -p "$bin"
export MOCK_LOG="$temp/commands.log"
export MOCK_BACKUP_TEST="$repo_root/deploy/backup/test/taeglich-test.sh"
export MOCK_TAEGLICH_SCRIPT="$repo_root/deploy/backup/taeglich.sh"
export MOCK_IMAGES="$temp/images"
: > "$MOCK_LOG"

compose_images() {
  awk '$1 == "image:" { print $2 }' "$compose_file"
}

from_images() {
  awk 'toupper($1) == "FROM" && $2 ~ /[:@]/ { print $2 }' "$@"
}

keycloak_sicherheitsvorgaben() {
  awk '
    $0 == "  kc:" { dienst = 1; next }
    dienst && /^  [A-Za-z0-9_-]+:$/ { exit }
    dienst && /^    (user|read_only|tmpfs):/ { print; next }
    dienst && /^      - \/(tmp|opt\/keycloak\/data\/tmp):/ { print }
  ' "$1"
}

service_hat_arbeit_tmpfs() {
  awk -v ziel="$1" '
    /^  [A-Za-z0-9_-]+:$/ { dienst = ($1 == ziel ":"); next }
    dienst && /^      - \/var\/lib\/archiv\/arbeit:size=16m,uid=10001,gid=10001,mode=0700$/ { gefunden = 1 }
    END { exit !gefunden }
  ' "$2"
}

service_hat_restore_speicher() {
  awk -v ziel="$1" -v limit="$3" '
    /^  [A-Za-z0-9_-]+:$/ { dienst = ($1 == ziel ":"); next }
    dienst && index($0, "-XX:MaxMetaspaceSize=" limit) { gefunden = 1 }
    END { exit !gefunden }
  ' "$2"
}

service_hat_mem_limit() {
  awk -v ziel="$1" -v limit="$3" '
    /^  [A-Za-z0-9_-]+:$/ { dienst = ($1 == ziel ":"); next }
    dienst && $1 == "mem_limit:" && $2 == limit { gefunden = 1 }
    END { exit !gefunden }
  ' "$2"
}

keycloak_sicherheitsvorgaben "$compose_file" > "$temp/kc-test-sicherheit"
keycloak_sicherheitsvorgaben "$production_compose_file" > "$temp/kc-produktion-sicherheit"
if ! cmp -s "$temp/kc-test-sicherheit" "$temp/kc-produktion-sicherheit"; then
  printf 'Keycloak-Sicherheitsvorgaben im Restore-Test weichen von der Produktion ab.\n' >&2
  diff -u "$temp/kc-produktion-sicherheit" "$temp/kc-test-sicherheit" >&2 || true
  exit 1
fi

# Statische Prüfungen der Quellen: keine eigene Digest-Liste im Skript, gleiche Images wie Dev Services und Deploy.
if grep -Eq 'sha256:[0-9a-f]{64}' "$script"; then
  printf 'Das Übungsskript darf keine eigenen Image-Digests führen.\n' >&2
  exit 1
fi
# shellcheck disable=SC2016 # Der Ausdruck wird als Quelltext gesucht.
assert grep -q 'entschluesselt-vergleich/${dateiname%.age}' "$script"
assert grep -q 'archiv_manifest_public_key' "$compose_file"
assert grep -q 'openssl pkey -in .*archiv_manifest_key.*-pubout' "$script"
assert grep -q 'archiv_manifest_public_key.*>/dev/null 2>&1' "$script"
minio_restore=$(compose_images | grep '/minio:')
minio_dev=$(awk '$1 == "image:" && $2 ~ /\/minio:/ { print $2 }' "$repo_root/backend/compose-devservices.yml")
assert test -n "$minio_restore"
assert test "$minio_restore" = "$minio_dev"
db_restore=$(compose_images | grep '^pgvector/' | head -n 1)
db_deploy=$(from_images "$repo_root/deploy/infomaniak/db/Dockerfile")
assert test -n "$db_restore"
assert test "$db_restore" = "$db_deploy"
assert grep -q -- '--username=archiv_owner --role=archiv_owner --host=db --dbname=archiv_restore' "$compose_file"
assert grep -q 'archiv_db_owner)' "$compose_file"
assert grep -q 'quarkus.datasource.username=archiv_app' "$properties_file"
assert grep -q 'quarkus.liquibase.username=archiv_owner' "$properties_file"
assert grep -q 'databasechangeloglock.*RETURNING id' "$compose_file"
# shellcheck disable=SC2016 # Die Feldreferenzen gehören zum awk-Programm.
assert awk '
  /^  [A-Za-z0-9_-]+:$/ { dienst = $1 }
  dienst == "api:" && $1 == "ARCHIV_STUFE:" && $2 == "A" { quelle = 1 }
  dienst == "restore:" && $1 == "ARCHIV_RESTORE_QUELLSTUFE:" && $2 == "A" { ziel = 1 }
  END { exit !(quelle && ziel) }
' "$compose_file"
service_hat_arbeit_tmpfs api_restore "$compose_file"
service_hat_arbeit_tmpfs restore_auth "$compose_file"
service_hat_arbeit_tmpfs restore "$compose_file"
service_hat_arbeit_tmpfs api "$repo_root/deploy/probe/compose.yml"
service_hat_arbeit_tmpfs restore-auth "$repo_root/deploy/probe/compose.yml"
service_hat_arbeit_tmpfs restore "$repo_root/deploy/probe/compose.yml"
service_hat_restore_speicher restore "$compose_file" 192m
service_hat_restore_speicher restore "$repo_root/deploy/probe/compose.yml" 192m
service_hat_mem_limit restore "$compose_file" 1024m
assert grep -q -- '-Xmx384m' "$compose_file"
assert grep -q -- '-XX:MaxMetaspaceSize=160m' "$compose_file"
assert grep -q 'postgres_daten:/var/lib/postgresql/data' "$compose_file"
assert grep -q 'minio_daten:/tmp/daten' "$compose_file"
assert grep -q 'minio_daten_vorbereiten:' "$compose_file"
assert grep -q 'chown 65532:65532 /daten' "$compose_file"
assert grep -q 'QUARKUS_S3_AWS_CREDENTIALS_TYPE: anonymous' "$compose_file"
assert grep -q 'QUARKUS_S3_AWS_CREDENTIALS_TYPE: anonymous' "$repo_root/deploy/probe/compose.yml"
if grep -Eq 'grant (connect, )?create on (database|schema) archiv_restore to archiv_app|grant create on (database|schema) archiv to archiv_app' \
  "$repo_root/deploy/backup/test/restore-db-init.sh" "$repo_root/deploy/infomaniak/db/10-archiv-rollen.sh"; then
  printf 'Restore-Initialisierung darf archiv_app keine zusätzlichen CREATE-Rechte geben.\n' >&2
  exit 1
fi
for image in $(compose_images | grep -v '^archiv:'); do
  [[ $image =~ @sha256:[0-9a-f]{64}$ ]] || { printf 'Image ohne Digest: %s\n' "$image" >&2; exit 1; }
done

# Jeder Dienst mit veröffentlichtem Port hängt an einem Netz ohne «internal: true»; alle anderen nur an internen.
netzpruefung=$(awk '
  /^[^ #]/ { bereich = $1; dienst = ""; netz = "" }
  bereich == "services:" && /^  [a-z_]+:$/ { dienst = $1; sub(/:$/, "", dienst); dienste[dienst] = 1 }
  bereich == "services:" && dienst != "" && /^    ports:/ { ports[dienst] = 1 }
  bereich == "services:" && dienst != "" && /^    networks:$/ { erweitert[dienst] = 1 }
  bereich == "services:" && erweitert[dienst] && /^      [A-Za-z0-9_-]+:$/ {
    netze[dienst] = $1; sub(/:$/, "", netze[dienst])
    erweitert[dienst] = 0
  }
  bereich == "services:" && dienst != "" && /^    networks: \[/ {
    liste = $0; sub(/^.*\[/, "", liste); sub(/\].*$/, "", liste); gsub(/ /, "", liste); netze[dienst] = liste
  }
  bereich == "networks:" && /^  [a-z_-]+:/ { netz = $1; sub(/:.*$/, "", netz); bekannt[netz] = 1 }
  bereich == "networks:" && netz != "" && /^    internal: true$/ { intern[netz] = 1 }
  END {
    for (d in dienste) {
      if (netze[d] == "") { print "ohne Netz: " d; continue }
      n = split(netze[d], teile, ",")
      offen = 0
      for (i = 1; i <= n; i++) {
        if (!(teile[i] in bekannt)) print "unbekanntes Netz: " d
        if (!(teile[i] in intern)) offen = 1
      }
      if (ports[d] && !offen) print "Port ohne Hostnetz: " d
      if (!ports[d] && offen) print "Hostnetz ohne Port: " d
    }
  }' "$compose_file")
if [[ -n $netzpruefung ]]; then
  printf 'Netze der Restore-Compose-Datei falsch:\n%s\n' "$netzpruefung" >&2
  exit 1
fi
assert grep -Eq '^  intern:$' "$compose_file"
{ compose_images | grep -v '^archiv:'; from_images "$repo_root/deploy/infomaniak/keycloak/Dockerfile" \
  "$repo_root/backend/src/main/docker/Dockerfile.jvm"; } | LC_ALL=C sort -u > "$MOCK_IMAGES"
assert test "$(wc -l < "$MOCK_IMAGES")" -ge 4

cat > "$bin/bash" <<'MOCK'
#!/bin/bash
if [[ ${1:-} == "$MOCK_BACKUP_TEST" ]]; then
  printf 'shelltest %s\n' "$*" >> "$MOCK_LOG"
  exit 0
fi
if [[ ${1:-} == "$MOCK_TAEGLICH_SCRIPT" ]]; then
  printf 'taeglich %s\n' "$*" >> "$MOCK_LOG"
  printf 'ARCHIV_MANDANTEN=%s\n' "$ARCHIV_MANDANTEN" >> "$MOCK_LOG"
  zustand="$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand"
  mkdir -p "$zustand"
  nummer=1
  [[ ! -f $zustand/aktuell ]] || nummer=2
  lauf="$ARCHIV_SICHERUNGSVERZEICHNIS/laeufe/lauf-20260101T000000Z-$nummer"
  realm="$ARCHIV_RESTORE_TMP/fake-realm/realm"
  mkdir -p "$lauf"
  for datei in archiv.dump keycloak.dump; do
    printf 'synthetisch:%s:%s\n' "$nummer" "$datei" > "$lauf/$datei.age"
  done
  read -r -a mock_mandanten <<< "$ARCHIV_MANDANTEN"
  for mandant in "${mock_mandanten[@]}"; do
    for art in inventar bucket; do
      if [[ ${MOCK_FEHLENDER_BUCKET:-} == "$mandant" && $art == bucket ]]; then
        continue
      fi
      endung=jsonl
      [[ $art != bucket ]] || endung=bin
      datei="$art-$mandant.$endung"
      printf 'synthetisch:%s:%s\n' "$nummer" "$datei" > "$lauf/$datei.age"
    done
  done
  mkdir -p "$realm"
  printf 'synthetischer Realm\n' > "$realm/urinet-archiv-realm.json"
  tar -cf "$lauf/keycloak-realm.tar.age" -C "$ARCHIV_RESTORE_TMP/fake-realm" realm
  openssl genpkey -algorithm Ed25519 -out "$ARCHIV_RESTORE_TMP/fake-manifest.key" >/dev/null 2>&1
  cp "$ARCHIV_RESTORE_TMP/fake-manifest.key" "$lauf/manifest.key.age"
  # Format wie taeglich.sh: «<hash>  <datei>.age», ohne «./».
  for artefakt in "$lauf"/*.age; do
    summe=$(openssl dgst -sha256 -r "$artefakt" | awk '{ print $1 }')
    printf '%s  %s\n' "$summe" "${artefakt##*/}" >> "$lauf/SHA256SUMS"
    case "${artefakt##*/}" in
      archiv.dump.age) art=db; mandant=-; position=- ;;
      keycloak.dump.age) art=keycloak; mandant=-; position=- ;;
      keycloak-realm.tar.age) art=realm; mandant=-; position=- ;;
      manifest.key.age) art=schluessel; mandant=-; position=- ;;
      inventar-*.jsonl.age) art=inventar; mandant=${artefakt##*/inventar-}; mandant=${mandant%.jsonl.age}; position=- ;;
      bucket-*.bin.age) art=bucket; mandant=${artefakt##*/bucket-}; mandant=${mandant%.bin.age}; position=0 ;;
    esac
    if [[ ! -s $lauf/LAUF-MANIFEST ]]; then
      printf 'urinet-probe-lauf-v1\t%s\n' "${lauf##*/}" > "$lauf/LAUF-MANIFEST"
    fi
    if [[ $art == bucket && $nummer == 2 ]]; then
      vorher="$ARCHIV_SICHERUNGSVERZEICHNIS/laeufe/$(cat "$zustand/aktuell")"
      alt=$(awk -v datei="${artefakt##*/}" '$2 == datei {print $1}' "$vorher/SHA256SUMS")
      printf 'bucket\t%s\t0\t%s\n' "$mandant" "$alt" >> "$lauf/LAUF-MANIFEST"
      position=1
    fi
    printf '%s\t%s\t%s\t%s\n' "$art" "$mandant" "$position" "$summe" >> "$lauf/LAUF-MANIFEST"
  done
  if [[ ${MOCK_SUMS_LUECKE:-0} == "$nummer" ]]; then
    sed -i.alt '$d' "$lauf/SHA256SUMS" && rm -f "$lauf/SHA256SUMS.alt"
  fi
  printf 'vollständig\n' > "$lauf/FERTIG"
  printf '%s\n' "${lauf##*/}" > "$zustand/aktuell"
  exit 0
fi
exec /bin/bash "$@"
MOCK

cat > "$bin/docker" <<'MOCK'
#!/bin/bash
printf 'docker %s\n' "$*" >> "$MOCK_LOG"
if [[ ${1:-} == info || ${1:-} == build ]]; then
  exit 0
fi
if [[ ${1:-} == image && ${2:-} == inspect ]]; then
  [[ ${3:-} != "${MOCK_FEHLENDES_IMAGE:-}" ]] || exit 1
  grep -Fxq -- "${3:-}" "$MOCK_IMAGES"
  exit
fi
if [[ ${1:-} == image && ${2:-} == inspect ]]; then
  image=${3:-}
  case "$image" in
    archiv:restore-roundtrip|archiv:restore-roundtrip-kc) exit 1 ;;
  esac
  if awk '$1 == "image:" { print $2 }' "$MOCK_COMPOSE_FILE" | grep -Fxq "$image"; then
    exit 0
  fi
  if awk '
    $1 == "FROM" {
      pos = 2
      if ($pos ~ /^--/) pos++
      image = $pos
      if (image != "scratch" && !(image in stages)) print image
      if ($(pos + 1) == "AS") stages[$(pos + 2)] = 1
    }
  ' "$MOCK_API_DOCKERFILE" "$MOCK_KEYCLOAK_DOCKERFILE" | grep -Fxq "$image"; then
    exit 0
  fi
  exit 1
fi
if [[ ${1:-} == inspect ]]; then
  printf 'healthy\n'
  exit 0
fi
if [[ ${1:-} == compose ]]; then
  datei=
  argumente=("$@")
  for ((i = 0; i < ${#argumente[@]}; i++)); do
    [[ ${argumente[i]} != --file ]] || datei=${argumente[i + 1]}
  done
  case " $* " in
    *" config --images "*) awk '$1 == "image:" { print $2 }' "$datei" ;;
    *" logs --no-color --no-log-prefix restore_db "*)
      if [[ -n ${MOCK_RESTORE_SCHALTER-t} ]]; then
        printf 'Wiederhergestellter Schalter «nur Tailnet»: %s\n' "${MOCK_RESTORE_SCHALTER-t}"
        printf 'Schalter «nur Tailnet» zurückgesetzt: f\n'
      fi
      ;;
    *" run --rm restore "*)
      read -r -a mock_mandanten <<< "${ARCHIV_RESTORE_MANDANTEN:-urinet fabian-aschwanden vhf-gsk}"
      while IFS= read -r mandant; do
        geloescht=0
        [[ $mandant != urinet ]] || geloescht=2
        printf '{"versionen":2,"abweichend":0,"ueberzaehlig":0,"fehlendInKette":0,"seitherGeloescht":%s}\n' "$geloescht"
      done < <(printf '%s\n' "${mock_mandanten[@]}" | LC_ALL=C sort)
      for mandant in "${mock_mandanten[@]}"; do
        printf '{"zaehler":{"SPERRE_FEHLT":0},"dokumentIds":[],"manifestIds":[]}\n'
      done
      for mandant in "${mock_mandanten[@]}"; do
        printf '{"laufId":"synthetisch","zaehler":{"abweichungen":0}}\n'
      done
      ;;
    *" ps --quiet db "*) printf 'mock-container\n' ;;
    *" exec -T db psql "*)
      if [[ $* == *"to_regclass('m_fabian_aschwanden.dokument')"* && ${MOCK_FEHLENDES_SCHEMA:-} == fabian-aschwanden ]]; then
        exit 0
      fi
      if [[ $* == *"to_regclass('m_urinet.dokument')"* ]]; then
        printf 'm_urinet.dokument\n'
      elif [[ $* == *"to_regclass('m_fabian_aschwanden.dokument')"* ]]; then
        printf 'm_fabian_aschwanden.dokument\n'
      elif [[ $* == *"to_regclass('m_vhf_gsk.dokument')"* ]]; then
        printf 'm_vhf_gsk.dokument\n'
      else
        exit 1
      fi
      ;;
    *" exec -T kc timeout "*" bash -c "*|*" exec -T api timeout "*" bash -c "*)
      printf 'HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n'
      ;;
    *" exec -T kc "*)
      if [[ $* == *" get clients/"*"/service-account-user "* ]]; then
        printf '{"id":"synthetic-service-account-id","username":"service-account-%s"}\n' "$ARCHIV_RESTORE_OIDC_CLIENT"
      elif [[ $* == *" get clients "* ]]; then
        printf '[{"id":"synthetic-client-id","clientId":"%s"}]\n' "$ARCHIV_RESTORE_OIDC_CLIENT"
      fi
      ;;
    # Wie Docker bei Diensten ohne veröffentlichten Port: Exit 0 mit Port 0.
    *" port db 5432 "*) printf '127.0.0.1:25432\n' ;;
    *" port minio 9000 "*) [[ ${MOCK_PORT_NULL:-0} == 1 ]] && printf ':0\n' || printf '127.0.0.1:29000\n' ;;
    *" port "*) printf ':0\n' ;;
    *" exec -T db timeout "*" bash -c "*)
      dienst=${*: -3:1}
      pfad=${*: -1}
      case $dienst in
        kc|api|kc_restore) ;;
        *) exit 1 ;;
      esac
      printf 'HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n'
      if [[ $pfad == */.well-known/openid-configuration ]]; then
        printf '{"issuer":"%s/realms/urinet-archiv"}\n' "$ARCHIV_RESTORE_KC_BASE_URL"
      fi
      ;;
  esac
  exit 0
fi
exit 0
MOCK

cat > "$bin/mvn" <<'MOCK'
#!/bin/bash
printf 'mvn cwd=%s %s\n' "$PWD" "$*" >> "$MOCK_LOG"
if [[ ${MOCK_FAIL_MVN:-0} == 1 && " $* " == *" -Darchiv.restore.phase=probe-ohne-oidc "* ]]; then
  printf '[ERROR] Restore-Zählvergleich je Mandant fehlgeschlagen: urinet.quellen erwartet 2, gefunden 1\n' >&2
  exit 1
fi
MOCK

cat > "$bin/age-keygen" <<'MOCK'
#!/bin/bash
if [[ ${1:-} == -o && $# -eq 2 ]]; then
  printf 'synthetic identity\n' > "$2"
elif [[ ${1:-} == -y && $# -eq 2 && -f ${2:-} ]]; then
  printf 'age1synthetic\n'
else
  printf 'flag provided but not defined\n' >&2
  exit 2
fi
MOCK

cat > "$bin/age" <<'MOCK'
#!/bin/bash
identity=
output=
input=
while (($#)); do
  case "$1" in
    --decrypt) shift ;;
    --identity) identity=$2; shift 2 ;;
    --output) output=$2; shift 2 ;;
    *) input=$1; shift ;;
  esac
done
[[ $identity != *falsch.agekey ]] || exit 1
case ${input##*/} in
  archiv.dump.age) printf 'archiv-dump\n' > "$output" ;;
  keycloak-realm.tar.age|manifest.key.age) cp "$input" "$output" ;;
  *) printf 'synthetisch\n' > "$output" ;;
esac
MOCK

cat > "$bin/curl" <<'MOCK'
#!/bin/bash
if [[ "$*" == *'.well-known/openid-configuration'* ]]; then
  printf '{"issuer":"%s/realms/urinet-archiv"}\n' "$ARCHIV_RESTORE_KC_BASE_URL"
fi
exit 0
MOCK

chmod +x "$bin"/*
export PATH="$bin:$PATH"
export ARCHIV_RESTORE_TEST_PORT="$test_port"

SHELLTEST_RELEVANT_STDOUT="$temp/erfolg.stdout"
SHELLTEST_RELEVANT_STDERR="$temp/erfolg.stderr"
if ! ARCHIV_RESTORE_MANDANTEN='urinet vhf-gsk' "$script" >"$temp/erfolg.stdout" 2>"$temp/erfolg.stderr"; then
  shelltest_abbruch 'Restore-Übung mit synthetischer Sicherung' \
    'Vollständiger lokaler Restore-Roundtrip mit Exit-Code 0' \
    "$temp/erfolg.stdout" "$temp/erfolg.stderr"
fi
SHELLTEST_RELEVANT_STDOUT=
SHELLTEST_RELEVANT_STDERR=
assert grep -q '^OK      Shelltests des täglichen Exports' "$temp/erfolg.stdout"
assert grep -q '^OK      Echter Sicherungs-Roundtrip: Phase quelle' "$temp/erfolg.stdout"
assert grep -q '^OK      Echter täglicher Export' "$temp/erfolg.stdout"
assert grep -q '^OK      Lauf-Manifest prüfen, synthetische Artefakte sammeln und Restore-Index schreiben' "$temp/erfolg.stdout"
assert grep -q '^OK      Fehlendes Artefakt vor API-Stopp zurückweisen' "$temp/erfolg.stdout"
assert grep -q '^OK      compose run --rm restore, Anmeldung je Mandant und Prüflauf' "$temp/erfolg.stdout"
assert grep -Fxq 'Wiederhergestellter Schalter «nur Tailnet»: t' "$temp/erfolg.stdout"
assert test -z "$(grep -n 'Wiederhergestellter Schalter «nur Tailnet»: f' "$temp/erfolg.stdout" || true)"
cp "$MOCK_LOG" "$temp/mock-erfolg.log"
if ! MOCK_RESTORE_SCHALTER= ARCHIV_RESTORE_MANDANTEN='urinet vhf-gsk' "$script" >"$temp/ohne-schalter.stdout" 2>"$temp/ohne-schalter.stderr"; then
  shelltest_abbruch 'Restore-Übung ohne Schalterzeile' \
    'Restore ohne Tabelle zugang_einstellung bleibt erfolgreich und meldet die fehlende Zeile' \
    "$temp/ohne-schalter.stdout" "$temp/ohne-schalter.stderr"
fi
assert grep -Fxq 'HINWEIS Wiederhergestellter Schalter «nur Tailnet» fehlt im Restore-Protokoll.' "$temp/ohne-schalter.stdout"
cp "$temp/mock-erfolg.log" "$MOCK_LOG"
assert grep -q '^OK      Echter Sicherungs-Roundtrip: Phase probe-buckets' "$temp/erfolg.stdout"
assert grep -q '^OK      Restore-Zählvergleich je Mandant: Wissensseiten, Versionen, Quellen, Dokumente, Webfreigaben, öffentliche Fragen, Benutzereinladungen' "$temp/erfolg.stdout"
assert grep -q '^OK      Vollständiger lokaler Sicherungs-Roundtrip abgeschlossen' "$temp/erfolg.stdout"
assert grep -Fq -- "-Dquarkus.http.test-port=$test_port" "$MOCK_LOG"
for ungueltiger_port in 0 08 65536; do
  if ARCHIV_RESTORE_TEST_PORT="$ungueltiger_port" "$script" >"$temp/port.stdout" 2>"$temp/port.stderr"; then
    printf 'Ungültiger Testport wurde angenommen.\n' >&2
    exit 1
  fi
  assert grep -q 'Ermittelter Testport ist ungültig' "$temp/port.stderr"
done
gate_pruefung=$(grep -nF 'probe-fehlt.log' "$script" | cut -d: -f1)
api_stopp=$(grep -nF 'compose stop api kc >/dev/null' "$script" | cut -d: -f1)
assert test -n "$gate_pruefung"
assert test -n "$api_stopp"
assert test "$gate_pruefung" -lt "$api_stopp"
assert grep -q "shelltest $MOCK_BACKUP_TEST" "$MOCK_LOG"
assert grep -q "taeglich $MOCK_TAEGLICH_SCRIPT" "$MOCK_LOG"
assert grep -Eq 'mvn cwd=.* -ntp -Dquarkus.quinoa=false -Dquarkus.http.test-port=[1-9][0-9]{0,4} -Dquarkus.smallrye-openapi.store-schema-directory=[^ ]+/openapi -DskipTests package' "$MOCK_LOG"
for phase in quelle zuwachs probe-buckets probe-ohne-oidc; do
  assert grep -Eq "mvn cwd=.* -Dtest=SicherungPaketRoundtripTest -Dquarkus.http.test-port=[1-9][0-9]{0,4} .* -Darchiv.restore.phase=$phase" "$MOCK_LOG"
done
assert grep -Eq 'mvn cwd=.* -Dquarkus.smallrye-openapi.store-schema-directory=[^ ]+/openapi .* -Darchiv.restore.phase=quelle' "$MOCK_LOG"
assert grep -Eq 'mvn cwd=.* -Dquarkus.smallrye-openapi.store-schema-directory=[^ ]+/openapi .* -Darchiv.restore.phase=probe-ohne-oidc' "$MOCK_LOG"
assert grep -q 'mvn cwd=.*-Darchiv.restore.phase=quelle' "$MOCK_LOG"
assert grep -q 'mvn cwd=.*-Darchiv.restore.phase=probe-buckets' "$MOCK_LOG"
assert grep -q 'mvn cwd=.*-Darchiv.restore.phase=probe-ohne-oidc' "$MOCK_LOG"
assert grep -q -- '-Darchiv.restore.quellstufe=A' "$MOCK_LOG"
assert grep -q -- '-Darchiv.restore.mandanten=urinet,vhf-gsk' "$MOCK_LOG"
assert grep -q -- '-Darchiv.restore.verzeichnis=' "$MOCK_LOG"
assert grep -q 'restore anmeldung' "$compose_file"
assert grep -q 'restore anmeldung' "$repo_root/backend/src/main/java/ch/urinet/archiv/sicherung/adapter/in/kommando/RestoreAnmeldungKommando.java"
for datei in "$compose_file" "$repo_root/deploy/probe/compose.yml"; do
  assert grep -q 'kc.sh import --optimized ' "$datei"
  assert grep -Fq 'Phase «Realm-Import», Exit-Code %s.' "$datei"
done
# deploy/infomaniak/keycloak/start.sh bricht ohne HTTPS-ARCHIV_BASIS_URL ab; beide Keycloak-Dienste brauchen sie.
for dienst in kc kc_restore; do
  basis_url=$(awk -v dienst="$dienst" '
    /^  [A-Za-z0-9_-]+:$/ { im_dienst = ($1 == dienst ":") }
    /^[^ ]/ { im_dienst = 0 }
    im_dienst && $1 == "ARCHIV_BASIS_URL:" { print $2 }
  ' "$compose_file")
  if [[ ! "$basis_url" =~ ^https://[a-zA-Z0-9.-]+(:[0-9]{1,5})?$ ]]; then
    printf 'restore-compose.yml: Dienst %s braucht ARCHIV_BASIS_URL mit HTTPS-Adresse, sonst startet Keycloak nicht.\n' \
      "$dienst" >&2
    exit 1
  fi
done
assert grep -q '^ARCHIV_MANDANTEN=urinet vhf-gsk$' "$MOCK_LOG"
assert grep -q 'docker compose --project-name archiv-restore-' "$MOCK_LOG"
assert grep -q 'run --rm restore' "$MOCK_LOG"
assert test "$(grep -c 'run --rm restore' "$MOCK_LOG")" -eq 1
assert grep -q 'down --remove-orphans --volumes' "$MOCK_LOG"
assert grep -q 'docker build --target archiv --tag archiv:restore-roundtrip-archiv-restore-' "$MOCK_LOG"
assert grep -q 'docker build --tag archiv:restore-roundtrip-kc-archiv-restore-' "$MOCK_LOG"
assert grep -q 'docker image rm archiv:restore-roundtrip-archiv-restore-' "$MOCK_LOG"
assert grep -q 'docker image rm archiv:restore-roundtrip-kc-archiv-restore-' "$MOCK_LOG"
assert grep -q '^OK      SHA256SUMS des Sicherungspakets prüfen' "$temp/erfolg.stdout"
assert grep -q '^OK      Falschen age-Schlüssel zurückweisen' "$temp/erfolg.stdout"
assert grep -q '^OK      Manipulierte SHA256SUMS zurückweisen' "$temp/erfolg.stdout"
assert grep -q '^OK      Restore-, Sperren- und Prüflaufzähler geprüft' "$temp/erfolg.stdout"
for dienst in kc api; do
  if [[ $dienst == kc ]]; then pfad=/health/ready; else pfad=/q/health/ready; fi
  assert grep -q "exec -T $dienst timeout 3 bash -c .* _ 127.0.0.1 9000 $pfad\$" "$MOCK_LOG"
done
if grep -Eq ' port (kc|api) ' "$MOCK_LOG"; then
  printf 'Quell-Keycloak und API dürfen keinen Host-Port brauchen.\n' >&2
  exit 1
fi
if grep -Eq 'docker (system )?prune|compose down -v' "$script"; then
  printf 'Der Restore-Lauf darf keine Ressourcen global oder ohne eigenes Compose-Projekt entfernen.\n' >&2
  exit 1
fi

: > "$MOCK_LOG"
ARCHIV_RESTORE_UEBUNG_QUELLSTUFE=B "$script" >"$temp/stufe-b.stdout" 2>"$temp/stufe-b.stderr"
assert grep -q -- '-Darchiv.restore.quellstufe=B' "$MOCK_LOG"
assert grep -q '^OK      Vollständiger lokaler Sicherungs-Roundtrip abgeschlossen' "$temp/stufe-b.stdout"

: > "$MOCK_LOG"
if ARCHIV_RESTORE_UEBUNG_QUELLSTUFE=ungueltig "$script" >"$temp/stufe-ungueltig.stdout" \
  2>"$temp/stufe-ungueltig.stderr"; then
  printf 'Ungültige Quellstufe hätte abgelehnt werden müssen.\n' >&2
  exit 1
else
  status=$?
  assert test "$status" -eq 2
fi
assert test ! -s "$MOCK_LOG"

: > "$MOCK_LOG"
if MOCK_FAIL_MVN=1 "$script" >"$temp/fehler.stdout" 2>"$temp/fehler.stderr"; then
  printf 'Der Maven-Fehler hätte den Übungslauf abbrechen müssen.\n' >&2
  exit 1
else
  status=$?
  assert test "$status" -eq 3
fi
assert grep -q '^OK      Echter Sicherungs-Roundtrip: Phase quelle' "$temp/fehler.stdout"
assert grep -q '^FEHLER  Sicherungs-Roundtrip Phase probe-ohne-oidc (Exit 1)' "$temp/fehler.stdout"
assert grep -q 'Restore-Zählvergleich je Mandant fehlgeschlagen: urinet.quellen erwartet 2, gefunden 1' \
  "$temp/fehler.stderr"
assert grep -q 'down --remove-orphans' "$MOCK_LOG"
if grep -q '^OK      Vollständiger lokaler Sicherungs-Roundtrip abgeschlossen' "$temp/fehler.stdout"; then
  printf 'Der Übungslauf wurde trotz Testfehler als abgeschlossen gemeldet.\n' >&2
  exit 1
fi

erwarte_abbruch() {
  local erwarteter_status=$1 meldung=$2
  shift 2
  : > "$MOCK_LOG"
  if env "$@" "$script" >"$temp/abbruch.stdout" 2>"$temp/abbruch.stderr"; then
    printf 'Der Übungslauf hätte abbrechen müssen: %s\n' "$*" >&2
    exit 1
  else
    local status=$?
    assert test "$status" -eq "$erwarteter_status"
  fi
  assert grep -Fq -- "$meldung" "$temp/abbruch.stderr"
  if grep -q 'abgeschlossen' "$temp/abbruch.stdout"; then
    printf 'Abgebrochener Übungslauf wurde als abgeschlossen gemeldet.\n' >&2
    exit 1
  fi
}

fehlendes=$(grep '/minio:' "$MOCK_IMAGES")
erwarte_abbruch 2 "docker pull $fehlendes" "MOCK_FEHLENDES_IMAGE=$fehlendes"
printf '%s\n' 'archiv:restore-roundtrip-reserviert' >> "$MOCK_IMAGES"
erwarte_abbruch 3 'Image-Tag ist bereits belegt' \
  "ARCHIV_RESTORE_PROBE_EXPORT_DIR=$temp/export" \
  ARCHIV_RESTORE_UEBUNG_PROJEKT=reserviert \
  ARCHIV_RESTORE_PROBE_API_IMAGE=archiv:restore-roundtrip-reserviert \
  ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE=archiv:restore-roundtrip-kc-reserviert
assert test -z "$(grep -E '^(mvn |docker build )' "$MOCK_LOG" || true)"
erwarte_abbruch 3 'Prüfsummen des Vollexports sind ungültig' MOCK_SUMS_LUECKE=1
erwarte_abbruch 3 'SHA256SUMS nennt nicht genau die verschlüsselten Dateien des Laufs' MOCK_SUMS_LUECKE=2
erwarte_abbruch 3 'Compose-Port von minio fehlt' MOCK_PORT_NULL=1
erwarte_abbruch 3 'Bucket-Kette für Mandant urinet enthält nicht Vollexport und Zuwachs' \
  MOCK_FEHLENDER_BUCKET=urinet
erwarte_abbruch 3 'Bucket-Kette für Mandant fabian-aschwanden enthält nicht Vollexport und Zuwachs' \
  MOCK_FEHLENDER_BUCKET=fabian-aschwanden
erwarte_abbruch 3 'Bucket-Kette für Mandant vhf-gsk enthält nicht Vollexport und Zuwachs' \
  MOCK_FEHLENDER_BUCKET=vhf-gsk
erwarte_abbruch 3 'Restore-Berichte entsprechen nicht den erwarteten Zählern' \
  ARCHIV_RESTORE_UEBUNG_ERWARTET_GELOESCHT=3

# Dieselbe Übung mit «shasum» statt «sha256sum» (macOS ohne coreutils): PATH ohne sha256sum nachbauen.
if command -v shasum >/dev/null 2>&1; then
  ohne_sha256sum="$temp/ohne-sha256sum"
  mkdir -p "$ohne_sha256sum"
  IFS=: read -r -a pfade <<< "${PATH#"$bin:"}"
  for pfad in "${pfade[@]}"; do
    [[ -d $pfad ]] || continue
    for programm in "$pfad"/*; do
      name=${programm##*/}
      [[ $name != sha256sum && -x $programm && ! -e $ohne_sha256sum/$name ]] || continue
      ln -s "$programm" "$ohne_sha256sum/$name"
    done
  done
  : > "$MOCK_LOG"
  if ! PATH="$bin:$ohne_sha256sum" "$script" >"$temp/shasum.stdout" 2>"$temp/shasum.stderr"; then
    cat "$temp/shasum.stderr" >&2
    exit 1
  fi
  assert grep -q '^OK      SHA256SUMS des Sicherungspakets prüfen' "$temp/shasum.stdout"
  assert grep -q '^OK      Manipulierte SHA256SUMS zurückweisen' "$temp/shasum.stdout"
fi

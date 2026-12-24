#!/usr/bin/env bash
set -Eeuo pipefail

repo_root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../../.." && pwd -P)
source "$repo_root/deploy/backup/test/shelltest-diagnose.sh"
script="$repo_root/deploy/backup/taeglich.sh"
temp=$(mktemp -d)
shelltest_start "$temp"

diagnose_helper="$repo_root/deploy/backup/test/shelltest-diagnose.sh"
if bash -c 'set -Eeuo pipefail; source "$1"; diagnose_temp=$(mktemp -d); shelltest_start "$diagnose_temp"; assert test synthetic-private-sentinel = sichtbar' \
  bash "$diagnose_helper" > "$temp/diagnose-assert.stdout" 2> "$temp/diagnose-assert.stderr"; then
  diagnose_status=0
else
  diagnose_status=$?
fi
assert test "$diagnose_status" -eq 1
assert grep -Fq 'Prüfung/Befehl: assert test [SYNTHETISCHER SCHLUESSEL REDIGIERT] = sichtbar' \
  "$temp/diagnose-assert.stderr"
assert grep -Fq 'Erwartet: Prüfung erfolgreich (Exit-Code 0)' "$temp/diagnose-assert.stderr"
assert grep -Fq 'Tatsächlich: Exit-Code 1.' "$temp/diagnose-assert.stderr"
if grep -Fq synthetic-private-sentinel "$temp/diagnose-assert.stderr"; then
  shelltest_abbruch 'Diagnoseausgabe darf keine synthetischen Schlüsselwerte zeigen' \
    'Wert redigiert' "$temp/diagnose-assert.stdout" "$temp/diagnose-assert.stderr"
fi

if bash -c 'set -Eeuo pipefail; source "$1"; diagnose_temp=$(mktemp -d); shelltest_start "$diagnose_temp"; false' \
  bash "$diagnose_helper" > "$temp/diagnose-err.stdout" 2> "$temp/diagnose-err.stderr"; then
  diagnose_status=0
else
  diagnose_status=$?
fi
assert test "$diagnose_status" -eq 1
assert grep -Fq 'Prüfung/Befehl: false' "$temp/diagnose-err.stderr"
assert grep -Fq 'Erwartet: Befehl erfolgreich (Exit-Code 0)' "$temp/diagnose-err.stderr"

# Echtes age (falls vorhanden) vor dem Voranstellen der Attrappen auflösen.
echtes_age=$(command -v age 2>/dev/null || true)
echtes_age_keygen=$(command -v age-keygen 2>/dev/null || true)

mock_bin="$temp/bin"
mkdir -p "$mock_bin" "$temp/stdin"
export MOCK_LOG="$temp/commands.log"
export MOCK_STDIN_DIR="$temp/stdin"
export MOCK_REALM_CONTAINER_DIR="$temp/realm-containers"
export MOCK_REALM_VOLUMES="$temp/realm-volumes"
export MOCK_REALM_VOLUME_IN_USE=
export MOCK_FAIL_ZUWACHS=0
export MOCK_FAIL_FESTHALTEN=0
export MOCK_FAIL_REALM=0
export MOCK_FAIL_REALM_COPY=0
export MOCK_FAIL_AGE=0
export MOCK_FAIL_SNAPSHOT=0
export MOCK_FAIL_ZUWACHS_MANDANT=
export MOCK_SCHEMAS=$'m_urinet\nm_fabian_aschwanden\nm_vhf_gsk\n'
export MOCK_EMPTY_BUCKET=0
export MOCK_HANG_ZUWACHS=0
export MOCK_STARTED="$temp/gestartet"
export MOCK_RELEASE="$temp/freigabe"
: "${MOCK_REALM_CONTAINER_DIR:?}"
mkdir -p "$MOCK_REALM_CONTAINER_DIR" "$MOCK_REALM_VOLUMES"
: > "$MOCK_LOG"

# Die Attrappe von docker bildet die echten Werkzeuge nach: «run» und «exec» lesen stdin, wie «docker compose -T»
# es weiterreicht; der Realm-Export wird aus dem beendeten Container-Dateisystem kopiert.
cat > "$mock_bin/docker" <<'MOCK'
#!/usr/bin/env bash
set -euo pipefail
printf 'docker %s\n' "$*" >> "$MOCK_LOG"

if [[ $1 == cp ]]; then
  quelle=$2
  ziel=$3
  container=${quelle%%:*}
  [[ $quelle == "$container:/opt/keycloak/data/archiv-export/." ]] || exit 1
  [[ -f $MOCK_REALM_VOLUMES/$container ]] || exit 1
  [[ ${MOCK_FAIL_REALM_COPY:-0} != 1 ]] || exit 3
  [[ -f $MOCK_REALM_CONTAINER_DIR/$container/urinet-archiv-realm.json ]] || exit 1
  mkdir -p "$ziel"
  cp -- "$MOCK_REALM_CONTAINER_DIR/$container/urinet-archiv-realm.json" "$ziel/"
  exit 0
fi
if [[ $1 == container && $2 == inspect ]]; then
  exit 1
fi
if [[ $1 == volume ]]; then
  case ${2:-} in
    ls)
      filter=
      shift 2
      while (($#)); do
        case "$1" in
          --filter)
            filter=${2#name=}
            shift 2
            ;;
          --format)
            [[ $2 == '{{.Name}}' ]] || exit 1
            shift 2
            ;;
          *)
            exit 1
            ;;
        esac
      done
      for volume in "$MOCK_REALM_VOLUMES"/*; do
        [[ -f $volume ]] || continue
        name=${volume##*/}
        [[ $name == *"$filter"* ]] && printf '%s\n' "$name"
      done
      ;;
    inspect)
      [[ -f $MOCK_REALM_VOLUMES/${3:-} ]]
      ;;
    create)
      : > "$MOCK_REALM_VOLUMES/${3:-}"
      printf '%s\n' "$3"
      ;;
    rm)
      rm -- "$MOCK_REALM_VOLUMES/${3:-}"
      ;;
    *)
      exit 1
      ;;
  esac
  exit
fi
if [[ $1 == ps && ${2:-} == -a ]]; then
  shift 2
  volume=
  while (($#)); do
    case "$1" in
      --filter)
        volume=${2#volume=}
        shift 2
        ;;
      --format)
        [[ $2 == '{{.Names}}' ]] || exit 1
        shift 2
        ;;
      *)
        exit 1
        ;;
    esac
  done
  if [[ ${MOCK_REALM_VOLUME_IN_USE:-} == "$volume" ]]; then
    printf '%s\n' "$volume"
  fi
  exit 0
fi
if [[ $1 == rm ]]; then
  for argument in "$@"; do
    case "$argument" in
      archiv-realm-export-*)
        rm -rf -- "$MOCK_REALM_CONTAINER_DIR/$argument"
        ;;
    esac
  done
  exit 0
fi
if [[ $1 != compose ]]; then
  exit 1
fi
shift
while [[ ${1:-} == --file ]]; do
  # Compose-Ergänzung der Wegwerf-Container (SR-B16-03) für die Prüfung festhalten; sie liegt im Arbeitsverzeichnis.
  if [[ $2 == */compose-run.yml && -f $2 ]]; then cp -- "$2" "$MOCK_LOG.compose-run.yml"; fi
  shift 2
done
subcommand=$1
shift

# Wie compose -T: stdin wird gelesen und gespeichert, damit Tests den Inhalt prüfen können.
lese_stdin() {
  cat > "$(mktemp "$MOCK_STDIN_DIR/$1.XXXXXX")"
}

api_befehl() {
  [[ ${1:-} == sh && ${2:-} == -c ]] || exit 1
  shift 4
  case ${1:-} in
    sicherung)
      shift
      case ${1:-} in
        inventar)
          lese_stdin inventar
          if [[ $MOCK_EMPTY_BUCKET != 1 ]]; then
            printf '{"format":"urinet-sicherungsinventar-v2","mandant":"%s","laufId":"%s"}\n' \
              "${3:-}" "${5:-}"
          fi
          ;;
        zuwachs)
          if [[ $MOCK_HANG_ZUWACHS == 1 ]]; then
            : > "$MOCK_STARTED"
            while [[ ! -e $MOCK_RELEASE ]]; do sleep 0.1; done
          fi
          if [[ $MOCK_FAIL_ZUWACHS == 1 ]]; then exit 3; fi
          if [[ -n $MOCK_FAIL_ZUWACHS_MANDANT && ${3:-} == "$MOCK_FAIL_ZUWACHS_MANDANT" ]]; then exit 3; fi
          [[ ${2:-} == --mandant ]] || exit 1
          if [[ ${4:-} == --lauf-id && ${6:-} == --inventar-vorher ]]; then
            cat > "$(mktemp "$MOCK_STDIN_DIR/vorher-${3:-}.XXXXXX")"
          else
            lese_stdin zuwachs
          fi
          if [[ $MOCK_EMPTY_BUCKET != 1 ]]; then
            printf 'URINET-BUCKET-EXPORT-V2\nsynthetic-bucket-stream\n'
          fi
          ;;
        festhalten)
          lese_stdin festhalten
          if [[ $MOCK_FAIL_FESTHALTEN == 1 ]]; then exit 3; fi
          ;;
        *)
          exit 1
          ;;
      esac
      ;;
    *)
      exit 1
      ;;
  esac
}

case "$subcommand" in
  ps)
    printf 'synthetic-container-id\n'
    ;;
  stop|start)
    ;;
  exec)
    [[ ${1:-} == -T ]] && shift
    service=$1
    shift
    if [[ $service == db && ${1:-} == pg_dump ]]; then
      printf 'synthetic-database-dump\n'
    elif [[ $service == db && ${1:-} == psql ]]; then
      if [[ " $* " == *" --command "* ]]; then
        printf '%s' "$MOCK_SCHEMAS"
      else
        [[ ${MOCK_FAIL_SNAPSHOT:-0} != 1 ]] || exit 3
        while IFS= read -r zeile; do
          case "$zeile" in
            *pg_export_snapshot*) printf 'snapshot\t00000003-00000005-1\n' ;;
            "SELECT 'schema',"*)
              while IFS= read -r schema; do
                [[ -n $schema ]] && printf 'schema\t%s\n' "$schema"
              done <<< "$MOCK_SCHEMAS"
              ;;
            "SELECT 'zaehler',"*)
              mandant=${zeile#*"SELECT 'zaehler', '"}
              mandant=${mandant%%\'*}
              printf 'zaehler\t%s\t2\t3\t5\n' "$mandant"
              ;;
            '\echo BEREIT') printf 'BEREIT\n' ;;
            '\q') break ;;
          esac
        done
      fi
    else
      exit 1
    fi
    ;;
  cp)
    printf 'synthetic-private-sentinel\n' > "$2"
    ;;
  run)
    container=
    volume=
    while [[ ${1:-} == -* ]]; do
      case "$1" in
        --name)
          container=$2
          shift 2
          ;;
        --volume)
          volume=$2
          shift 2
          ;;
        --entrypoint|-l|--label)
          shift 2
          ;;
        *)
          shift
          ;;
      esac
    done
    service=$1
    shift
    if [[ $service == kc ]]; then
      if [[ $MOCK_FAIL_REALM == 1 ]]; then exit 3; fi
      # Keycloak 26.8 bricht den Export ab, wenn der Bootstrap-Admin ohne Passwort gesetzt ist
      [[ -n $container && $volume == "$container:/opt/keycloak/data/archiv-export" \
        && ${1:-} == -c && ${2:-} == *'unset KC_BOOTSTRAP_ADMIN_USERNAME;'* \
        && ${2:-} == *'--dir /opt/keycloak/data/archiv-export'* && ${2:-} == *'kc.sh export'* ]] || exit 1
      [[ -f $MOCK_REALM_VOLUMES/$container ]] || exit 1
      mkdir -p "$MOCK_REALM_CONTAINER_DIR/$container"
      printf '{"realm":"synthetic"}\n' > "$MOCK_REALM_CONTAINER_DIR/$container/urinet-archiv-realm.json"
    elif [[ $service == api ]]; then
      api_befehl "$@"
    else
      exit 1
    fi
    ;;
  *)
    exit 1
    ;;
esac
MOCK

# Die Attrappe von age verschlüsselt nicht, prüft aber die Argumente und liest die Eingabedatei.
cat > "$mock_bin/age-mock" <<'MOCK'
#!/usr/bin/env bash
set -euo pipefail
printf 'age %s\n' "$*" >> "$MOCK_LOG"
[[ $1 == --encrypt ]] || exit 1
shift
[[ $1 == --recipient && $2 == "$MOCK_EMPFAENGER_SICHERUNG" ]] || exit 1
shift 2
[[ $1 == --recipient && $2 == "$MOCK_EMPFAENGER_PROBE" ]] || exit 1
shift 2
[[ $1 == --output ]] || exit 1
output=$2
input=$3
[[ -f $input ]] || exit 1
if [[ ${MOCK_FAIL_AGE:-0} == 1 ]]; then
  printf 'partial ciphertext\n' > "$output"
  exit 1
fi
# Je Aufruf anderer Inhalt, damit jedes Chiffrat eine eigene SHA-256 hat (Kette des Lauf-Manifests).
printf 'synthetic ciphertext %s\n' "$(wc -l < "$MOCK_LOG")" > "$output"
MOCK

chmod +x "$mock_bin/docker" "$mock_bin/age-mock"

# Gültige age-Schlüsselformate (Bech32-Alphabet, 58 Zeichen).
schluessel_a="age1$(printf 'q%.0s' {1..58})"
schluessel_b="age1$(printf 'z%.0s' {1..58})"
schluessel_c="age1$(printf 'p%.0s' {1..58})"
export MOCK_EMPFAENGER_SICHERUNG=$schluessel_a
export MOCK_EMPFAENGER_PROBE=$schluessel_b

export PATH="$mock_bin:$PATH"
export ARCHIV_COMPOSE_FILE="$temp/compose.yml"
export ARCHIV_SICHERUNGSVERZEICHNIS="$temp/backup"
export ARCHIV_MANDANTEN='urinet fabian-aschwanden vhf-gsk'
export ARCHIV_AGE_EMPFAENGER_SICHERUNG=$schluessel_a
export ARCHIV_AGE_EMPFAENGER_PROBE=$schluessel_b
export ARCHIV_DOCKER_BIN=docker
export ARCHIV_AGE_BIN=age-mock
printf 'synthetic compose\n' > "$ARCHIV_COMPOSE_FILE"

dateirechte() {
  stat -c %a "$1" 2>/dev/null || stat -f %Lp "$1"
}

# Erwartet Exit-Code 2 und eine Meldung auf stderr.
erwarte_konfigurationsfehler() {
  local meldung=$1
  shift
  if env "$@" "$script" > /dev/null 2> "$temp/konfiguration.stderr"; then
    printf 'Konfigurationsfehler hätte abgelehnt werden müssen: %s\n' "$meldung" >&2
    exit 1
  else
    local status=$?
    assert test "$status" -eq 2
  fi
  assert grep -q -- "$meldung" "$temp/konfiguration.stderr"
}

# ---- Erfolgsfall -------------------------------------------------------------------------------------------------
verwaistes_volume=archiv-realm-export-20000101T000000Z-42
fremdes_volume=archiv-realm-export-not-a-run
sonstiges_volume=anderes-volume
: > "$MOCK_REALM_VOLUMES/$verwaistes_volume"
: > "$MOCK_REALM_VOLUMES/$fremdes_volume"
: > "$MOCK_REALM_VOLUMES/$sonstiges_volume"
if ! "$script" 2> "$temp/success.stderr"; then
  cat "$temp/success.stderr" >&2
  exit 1
fi
run_dir=$(find "$ARCHIV_SICHERUNGSVERZEICHNIS/laeufe" -mindepth 1 -maxdepth 1 -type d -name 'lauf-*' -print -quit)
assert test -n "$run_dir"
assert test -s "$run_dir/SHA256SUMS"
assert test -s "$run_dir/archiv.dump.age"
assert test -s "$run_dir/keycloak.dump.age"
assert test -s "$run_dir/keycloak-realm.tar.age"
assert test -s "$run_dir/manifest.key.age"
assert test -s "$run_dir/bucket-urinet.bin.age"
assert test -s "$run_dir/inventar-urinet.jsonl.age"
assert test -s "$run_dir/bucket-fabian-aschwanden.bin.age"
assert test -s "$run_dir/inventar-fabian-aschwanden.jsonl.age"
assert test -s "$run_dir/bucket-vhf-gsk.bin.age"
assert test -s "$run_dir/inventar-vhf-gsk.jsonl.age"
assert test ! -e "$run_dir/archiv.dump"
assert test -s "$run_dir/FERTIG"
assert test -z "$(find "$run_dir" -type f ! -name '*.age' ! -name 'SHA256SUMS' ! -name 'FERTIG' ! -name 'LAUF-MANIFEST' -print -quit)"
if command -v sha256sum >/dev/null 2>&1; then
  (cd "$run_dir" && sha256sum --check SHA256SUMS >/dev/null)
else
  (cd "$run_dir" && shasum -a 256 --check SHA256SUMS >/dev/null)
fi
erster_lauf=$(< "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/aktuell")
assert test -s "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/laeufe/$erster_lauf/inventar-urinet.jsonl"
assert test -s "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/laeufe/$erster_lauf/probe-empfaenger.sha256"
assert grep -q "age --encrypt --recipient $schluessel_a --recipient $schluessel_b" "$MOCK_LOG"
assert grep -q -- 'pg_dump .*--snapshot=00000003-00000005-1' "$MOCK_LOG"

snapshot_failed_root="$temp/snapshot-failed"
if ARCHIV_SICHERUNGSVERZEICHNIS="$snapshot_failed_root" MOCK_FAIL_SNAPSHOT=1 "$script" \
  > /dev/null 2> "$temp/snapshot.stderr"; then
  printf 'Fehler beim Snapshot darf keinen Sicherungslauf veröffentlichen.\n' >&2
  exit 1
fi
assert grep -q 'Datenbank-Snapshot und Wissenszähler konnten nicht erstellt werden' "$temp/snapshot.stderr"
assert test -z "$(find "$snapshot_failed_root/laeufe" -name FERTIG -print -quit)"

# Kein Klartext ausserhalb der bekannten Inventare: weder in Argumenten noch in Dateien unter der Sicherungswurzel.
if grep -q 'synthetic-private-sentinel' "$MOCK_LOG"; then
  printf 'Geheimer Inhalt ist in den aufgerufenen Argumenten sichtbar.\n' >&2
  exit 1
fi
if grep -rlE 'synthetic-private-sentinel|synthetic-database-dump|synthetic-bucket-stream|"realm":"synthetic"' \
  "$ARCHIV_SICHERUNGSVERZEICHNIS" > "$temp/klartext.treffer"; then
  cat "$temp/klartext.treffer" >&2
  printf 'Klartext liegt unter dem Sicherungsverzeichnis.\n' >&2
  exit 1
fi
assert test -z "$(find "$ARCHIV_SICHERUNGSVERZEICHNIS" -mindepth 1 -maxdepth 1 -name '.arbeit.*' -print -quit)"

# Rechte
assert test "$(dateirechte "$run_dir")" = 700
assert test "$(dateirechte "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand")" = 700
assert test "$(dateirechte "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/laeufe/$erster_lauf/inventar-urinet.jsonl")" = 600
assert test "$(dateirechte "$run_dir/archiv.dump.age")" = 600

# Backend-Kommandos laufen im Wegwerf-Container, nie per exec im laufenden API-Container.
assert grep -q 'docker compose --file .* run --rm --no-deps -T -l traefik.enable=false api sh -c' "$MOCK_LOG"
# Ohne feste Adresse in web-archiv (SR-B16-03): Der laufende Dienst hält sie, ein Wegwerf-Container mit derselben
# Adresse scheiterte mit «Address already in use». Jeder compose run trägt die Ergänzung.
assert grep -q 'docker compose --file [^ ]* --file [^ ]*/compose-run.yml run --rm --no-deps -T -l traefik.enable=false api sh -c' "$MOCK_LOG"
if grep -E 'docker compose( --file [^ ]*)* run ' "$MOCK_LOG" | grep -vq -- '/compose-run.yml run '; then
  printf 'compose run ohne Compose-Ergänzung für Wegwerf-Container.\n' >&2
  exit 1
fi
assert test "$(cat "$MOCK_LOG.compose-run.yml")" = "$(printf '%s\n' 'services:' \
  '  api:' '    networks:' '      web-archiv:' '        ipv4_address: !reset null' \
  '  kc:' '    networks:' '      web-archiv:' '        ipv4_address: !reset null')"
if grep -q ' exec -T api' "$MOCK_LOG"; then
  printf 'Backend-Kommando lief per exec im laufenden API-Container.\n' >&2
  exit 1
fi
assert grep -q 'sicherung zuwachs --mandant urinet' "$MOCK_LOG"
assert grep -q 'sicherung inventar --mandant fabian-aschwanden' "$MOCK_LOG"
assert grep -q 'sicherung zuwachs --mandant fabian-aschwanden' "$MOCK_LOG"
assert grep -q 'sicherung inventar --mandant vhf-gsk' "$MOCK_LOG"
assert grep -q 'sicherung zuwachs --mandant vhf-gsk' "$MOCK_LOG"
assert grep -q 'sicherung inventar --mandant urinet --lauf-id lauf-' "$MOCK_LOG"
assert grep -q 'sicherung zuwachs --mandant urinet --lauf-id lauf-' "$MOCK_LOG"
inventar_zeile=$(grep -n 'sicherung inventar --mandant urinet' "$MOCK_LOG" | head -n 1 | cut -d: -f1)
zuwachs_zeile=$(grep -n 'sicherung zuwachs --mandant urinet' "$MOCK_LOG" | head -n 1 | cut -d: -f1)
assert test "$inventar_zeile" -lt "$zuwachs_zeile"
inventar_lauf=$(sed -n "${inventar_zeile}p" "$MOCK_LOG" | sed -E 's/.*--lauf-id (lauf-[0-9]{8}T[0-9]{6}Z-[0-9]+).*/\1/')
zuwachs_lauf=$(sed -n "${zuwachs_zeile}p" "$MOCK_LOG" | sed -E 's/.*--lauf-id (lauf-[0-9]{8}T[0-9]{6}Z-[0-9]+).*/\1/')
assert test "$inventar_lauf" = "$zuwachs_lauf"

# Jede .age-Datei wird festgehalten (die Registrierschleife darf nicht nach der ersten Zeile enden).
age_dateien=$(find "$run_dir" -type f -name '*.age' | wc -l | tr -d ' ')
festhalten_aufrufe=$(grep -c 'sicherung festhalten ' "$MOCK_LOG" || true)
assert test "$age_dateien" -eq 10
assert test "$festhalten_aufrufe" -eq "$age_dateien"
assert grep -q 'festhalten --art bucket --mandant urinet' "$MOCK_LOG"
assert grep -q 'festhalten --art bucket --mandant fabian-aschwanden' "$MOCK_LOG"
assert grep -q 'festhalten --art inventar --mandant fabian-aschwanden' "$MOCK_LOG"
assert grep -q 'festhalten --art bucket --mandant vhf-gsk' "$MOCK_LOG"
assert grep -q 'festhalten --art inventar --mandant vhf-gsk' "$MOCK_LOG"
assert grep -q 'festhalten --art db --sha256' "$MOCK_LOG"
while read -r summe _; do
  assert grep -q -- "--sha256 $summe" "$MOCK_LOG"
done < "$run_dir/SHA256SUMS"

# Realm-Export aus dem Wegwerf-Volume kopieren und das Volume entfernen.
assert grep -Fq 'docker cp archiv-realm-export-' "$MOCK_LOG"
assert grep -Fq '/opt/keycloak/data/archiv-export/.' "$MOCK_LOG"
assert grep -Fq '/klartext/realm/' "$MOCK_LOG"
assert grep -Eq 'docker compose --file .* run --no-deps -T --name archiv-realm-export-.* --volume archiv-realm-export-.*:/opt/keycloak/data/archiv-export' "$MOCK_LOG"
assert grep -q 'stop --timeout 60 kc' "$MOCK_LOG"
assert grep -q 'start kc' "$MOCK_LOG"
assert grep -q 'docker rm archiv-realm-export-' "$MOCK_LOG"
assert grep -q 'docker volume rm archiv-realm-export-' "$MOCK_LOG"
assert test -z "$(find "$MOCK_REALM_VOLUMES" -mindepth 1 -maxdepth 1 -type f \
  -name 'archiv-realm-export-????????T??????Z-*' -print -quit)"
assert test ! -e "$MOCK_REALM_VOLUMES/$verwaistes_volume"
assert test -e "$MOCK_REALM_VOLUMES/$fremdes_volume"
assert test -e "$MOCK_REALM_VOLUMES/$sonstiges_volume"
assert grep -q "volume rm $verwaistes_volume" "$MOCK_LOG"
assert grep -q "Verwaistes Realm-Export-Volume entfernt: $verwaistes_volume" "$temp/success.stderr"
assert grep -q 'Hinweis: Erster Export' "$temp/success.stderr"
rm -- "$MOCK_REALM_VOLUMES/$fremdes_volume" "$MOCK_REALM_VOLUMES/$sonstiges_volume"

# ---- Zweiter Lauf: Vorinventar kommt über stdin an, Aufbewahrung -------------------------------------------------
old_run="$ARCHIV_SICHERUNGSVERZEICHNIS/laeufe/lauf-20000101T000000Z-1"
unrelated="$ARCHIV_SICHERUNGSVERZEICHNIS/laeufe/not-a-backup"
recent_run="$ARCHIV_SICHERUNGSVERZEICHNIS/laeufe/lauf-29990101T000000Z-3"
mkdir -p "$old_run" "$unrelated" "$recent_run"
printf 'old\n' > "$old_run/old.age"
printf 'keep\n' > "$unrelated/keep"
printf 'recent\n' > "$recent_run/recent.age"
touch -t 200001010000 "$old_run" "$old_run/old.age" "$unrelated" "$unrelated/keep"
rm -f -- "$MOCK_STDIN_DIR"/*
if ! "$script" 2> "$temp/second.stderr"; then
  cat "$temp/second.stderr" >&2
  exit 1
fi
assert test ! -e "$old_run"
assert test -s "$unrelated/keep"
assert test -s "$recent_run/recent.age"
assert grep -q -- '--inventar-vorher -' "$MOCK_LOG"
if grep -q 'Erster Export' "$temp/second.stderr"; then
  printf 'Der zweite Lauf hätte inkrementell sein müssen.\n' >&2
  exit 1
fi
vorher_datei=$(find "$MOCK_STDIN_DIR" -type f -name 'vorher-urinet.*' -print -quit)
assert test -n "$vorher_datei"
assert cmp -s "$vorher_datei" "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/laeufe/$erster_lauf/inventar-urinet.jsonl"
assert grep -q '"mandant":"urinet"' "$vorher_datei"

# V1-Vorinventar nach dem Formatwechsel erzwingt einen neuen V2-Vollexport; danach läuft V2 wieder inkrementell.
aktueller_zustand=$(< "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/aktuell")
vorinventar="$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/laeufe/$aktueller_zustand/inventar-urinet.jsonl"
printf '{"format":"urinet-sicherungsinventar-v1","schluessel":"archiv/alt","versionId":"v1"}\n' > "$vorinventar"
: > "$MOCK_LOG"
if ! "$script" 2> "$temp/formatwechsel.stderr"; then
  cat "$temp/formatwechsel.stderr" >&2
  exit 1
fi
if ! grep -q 'Format-Wechsel (Vorinventar ohne V2-Provenienz)' "$temp/formatwechsel.stderr"; then
  cat "$temp/formatwechsel.stderr" >&2
  exit 1
fi
if grep -q 'sicherung zuwachs --mandant urinet .*--inventar-vorher' "$MOCK_LOG"; then
  printf 'Nach einem V1-Vorinventar wurde kein V2-Vollexport erstellt.\n' >&2
  exit 1
fi
neuer_zustand=$(< "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/aktuell")
kette_formatwechsel="$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/laeufe/$neuer_zustand/kette-urinet.tsv"
if ! grep -q $'^0\t' "$kette_formatwechsel"; then
  printf 'Kette nach dem Formatwechsel ist unerwartet:\n' >&2
  cat "$kette_formatwechsel" >&2
  exit 1
fi
: > "$MOCK_LOG"
if ! "$script" 2> "$temp/formatwechsel-folge.stderr"; then
  cat "$temp/formatwechsel-folge.stderr" >&2
  exit 1
fi
assert grep -q -- '--inventar-vorher -' "$MOCK_LOG"
v2_vorinventar=$(find "$MOCK_STDIN_DIR" -type f -name 'vorher-urinet.*' -print -quit)
assert test -n "$v2_vorinventar"
assert grep -q '"format":"urinet-sicherungsinventar-v2","mandant":"urinet","laufId":"lauf-' "$v2_vorinventar"

# ---- Wechsel des Probe-Schlüssels erzwingt einen Vollexport (Req 16.23) ------------------------------------------
export MOCK_EMPFAENGER_PROBE=$schluessel_c
export ARCHIV_AGE_EMPFAENGER_PROBE=$schluessel_c
: > "$MOCK_LOG"
if ! "$script" 2> "$temp/probe-wechsel.stderr"; then
  cat "$temp/probe-wechsel.stderr" >&2
  exit 1
fi
assert grep -q 'Probe-Schlüssel gewechselt' "$temp/probe-wechsel.stderr"
if grep -q -- '--inventar-vorher' "$MOCK_LOG"; then
  printf 'Nach dem Wechsel des Probe-Schlüssels wurde ein Zuwachs statt eines Vollexports erstellt.\n' >&2
  exit 1
fi
# Unveränderter Probe-Schlüssel: wieder inkrementell.
: > "$MOCK_LOG"
assert "$script" 2> "$temp/probe-gleich.stderr"
assert grep -q -- '--inventar-vorher -' "$MOCK_LOG"
# Ausdrücklicher Vollexport.
: > "$MOCK_LOG"
ARCHIV_VOLLEXPORT=1 "$script" 2> "$temp/vollexport.stderr"
assert grep -q 'Vollexport angefordert' "$temp/vollexport.stderr"
if grep -q -- '--inventar-vorher' "$MOCK_LOG"; then
  printf 'ARCHIV_VOLLEXPORT=1 hat den Vollexport nicht erzwungen.\n' >&2
  exit 1
fi
export MOCK_EMPFAENGER_PROBE=$schluessel_b
export ARCHIV_AGE_EMPFAENGER_PROBE=$schluessel_b

# Ein Volume, das noch von einem Container verwendet wird, wird weder entfernt noch übergangen.
in_use_volume=archiv-realm-export-20000102T000000Z-43
: > "$MOCK_REALM_VOLUMES/$in_use_volume"
export MOCK_REALM_VOLUME_IN_USE=$in_use_volume
in_use_root="$temp/realm-volume-in-use-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$in_use_root
if "$script" > /dev/null 2> "$temp/realm-volume-in-use.stderr"; then
  printf 'Ein noch verwendetes Realm-Export-Volume hätte den Lauf abbrechen müssen.\n' >&2
  exit 1
fi
assert grep -q "$in_use_volume ist noch an einen Container gebunden" "$temp/realm-volume-in-use.stderr"
assert test -e "$MOCK_REALM_VOLUMES/$in_use_volume"
if grep -q "volume rm $in_use_volume" "$MOCK_LOG"; then
  printf 'Ein noch verwendetes Realm-Export-Volume wurde entfernt.\n' >&2
  exit 1
fi
assert test ! -e "$in_use_root/.taeglich.lock"
export MOCK_REALM_VOLUME_IN_USE=

# ---- Fehlerfälle -------------------------------------------------------------------------------------------------
failed_root="$temp/failed-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$failed_root
export MOCK_FAIL_ZUWACHS=1
failed_old_run="$failed_root/laeufe/lauf-20000101T000000Z-2"
mkdir -p "$failed_old_run"
printf 'older completed backup\n' > "$failed_old_run/FERTIG"
touch -t 200001010000 "$failed_old_run" "$failed_old_run/FERTIG"
if "$script" > /dev/null 2> "$temp/failure.stderr"; then
  printf 'Fehlerfall hätte fehlschlagen müssen.\n' >&2
  exit 1
fi
assert test -s "$failed_old_run/FERTIG"
assert test -z "$(find "$failed_root/laeufe" -mindepth 1 -maxdepth 1 -type d \
  ! -name 'lauf-20000101T000000Z-2' -print -quit)"
assert test ! -e "$failed_root/.zustand/aktuell"
if grep -q 'Keycloak konnte nach dem Realm-Export nicht gestartet werden' "$temp/failure.stderr"; then
  printf 'Keycloak wurde nach einem Exportfehler nicht korrekt gestartet.\n' >&2
  exit 1
fi
assert grep -q 'Vollständiger Bucket-Export konnte nicht erstellt werden' "$temp/failure.stderr"
assert grep -q 'start kc' "$MOCK_LOG"
assert test -z "$(find "$failed_root" -mindepth 1 -maxdepth 1 -name '.arbeit.*' -print -quit)"
assert test ! -e "$failed_root/.taeglich.lock"

realm_failed_root="$temp/realm-failed-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$realm_failed_root
export MOCK_FAIL_ZUWACHS=0
export MOCK_FAIL_REALM=1
if "$script" > /dev/null 2> "$temp/realm-failure.stderr"; then
  printf 'Realm-Export-Fehler hätte fehlschlagen müssen.\n' >&2
  exit 1
fi
assert test -z "$(find "$realm_failed_root/laeufe" -mindepth 1 -maxdepth 1 -type d -print -quit)"
assert grep -q 'Keycloak-Realm konnte nicht exportiert werden' "$temp/realm-failure.stderr"
assert grep -q 'docker rm -f archiv-realm-export-' "$MOCK_LOG"
assert grep -q 'docker volume rm archiv-realm-export-' "$MOCK_LOG"
assert test -z "$(find "$MOCK_REALM_VOLUMES" -mindepth 1 -maxdepth 1 -type f -print -quit)"
assert grep -q 'start kc' "$MOCK_LOG"

realm_copy_failed_root="$temp/realm-copy-failed-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$realm_copy_failed_root
export MOCK_FAIL_REALM_COPY=1
export MOCK_FAIL_REALM=0
if "$script" > /dev/null 2> "$temp/realm-copy-failure.stderr"; then
  printf 'Realm-Kopierfehler hätte fehlschlagen müssen.\n' >&2
  exit 1
fi
assert grep -q 'Keycloak-Realm-Export konnte nicht aus dem Container kopiert werden' \
  "$temp/realm-copy-failure.stderr"
assert grep -q 'docker rm -f archiv-realm-export-' "$MOCK_LOG"
assert grep -q 'docker volume rm archiv-realm-export-' "$MOCK_LOG"
assert test -z "$(find "$MOCK_REALM_VOLUMES" -mindepth 1 -maxdepth 1 -type f -print -quit)"
assert grep -q 'start kc' "$MOCK_LOG"
export MOCK_FAIL_REALM_COPY=0

register_failed_root="$temp/register-failed-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$register_failed_root
export MOCK_FAIL_REALM=0
export MOCK_FAIL_FESTHALTEN=1
if "$script" > /dev/null 2> "$temp/register-failure.stderr"; then
  printf 'Register-Fehler hätte fehlschlagen müssen.\n' >&2
  exit 1
fi
assert test -z "$(find "$register_failed_root/laeufe" -mindepth 1 -maxdepth 1 -type d -name 'lauf-*' -print -quit)"
assert test -z "$(find "$register_failed_root" -type f -name LAUF-MANIFEST -print -quit)"
assert test ! -e "$register_failed_root/.zustand/aktuell"
assert grep -q 'SHA-256 konnte nicht im Sicherungsregister festgehalten werden' "$temp/register-failure.stderr"
export MOCK_FAIL_FESTHALTEN=0

# Fehlt ein Mandant in ARCHIV_MANDANTEN, obwohl sein Schema in der Datenbank liegt, bricht der Lauf vor jedem Export ab.
schema_root="$temp/schema-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$schema_root
export ARCHIV_MANDANTEN=urinet
if "$script" > /dev/null 2> "$temp/schema.stderr"; then
  printf 'Fehlender Mandant hätte abgelehnt werden müssen.\n' >&2
  exit 1
fi
assert grep -q 'Mandantenschema m_fabian_aschwanden fehlt in ARCHIV_MANDANTEN' "$temp/schema.stderr"
assert test -z "$(find "$schema_root/laeufe" -mindepth 1 -maxdepth 1 -type d -print -quit)"
export ARCHIV_MANDANTEN='urinet fabian-aschwanden vhf-gsk'

# Schlägt erst der Export von Mandant 2 fehl, gibt es keinen veröffentlichten Lauf.
m2_root="$temp/m2-failed-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$m2_root
export MOCK_FAIL_ZUWACHS_MANDANT=fabian-aschwanden
if "$script" > /dev/null 2> "$temp/m2.stderr"; then
  printf 'Fehler bei Mandant 2 hätte den Lauf abbrechen müssen.\n' >&2
  exit 1
fi
assert grep -q 'sicherung zuwachs --mandant urinet' "$MOCK_LOG"
assert grep -q 'sicherung zuwachs --mandant fabian-aschwanden' "$MOCK_LOG"
assert test ! -e "$m2_root/.zustand/aktuell"
assert test -z "$(find "$m2_root/laeufe" -mindepth 1 -maxdepth 1 -type d -exec test -e '{}/FERTIG' ';' -print -quit)"
export MOCK_FAIL_ZUWACHS_MANDANT=

# ---- Konfiguration -----------------------------------------------------------------------------------------------
duplicate_root="$temp/duplicate-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$duplicate_root
export ARCHIV_MANDANTEN='urinet urinet'
if "$script" > /dev/null 2> "$temp/duplicate.stderr"; then
  printf 'Doppelte Mandanten hätten abgelehnt werden müssen.\n' >&2
  exit 1
fi
assert grep -q 'Mandant ist mehrfach angegeben' "$temp/duplicate.stderr"
assert test -z "$(find "$duplicate_root/laeufe" -mindepth 1 -maxdepth 1 -type d -print -quit)"
export ARCHIV_MANDANTEN=urinet
export MOCK_SCHEMAS=$'m_urinet\n'

erwarte_konfigurationsfehler 'ARCHIV_MANDANTEN darf keinen Zeilenumbruch' ARCHIV_MANDANTEN=$'urinet\nfabian-aschwanden'
vorherige_befehle=$(wc -l < "$MOCK_LOG")
erwarte_konfigurationsfehler 'ARCHIV_SICHERUNGSVERZEICHNIS fehlt' 'ARCHIV_SICHERUNGSVERZEICHNIS='
assert test "$(wc -l < "$MOCK_LOG")" -eq "$vorherige_befehle"
erwarte_konfigurationsfehler 'ARCHIV_AGE_EMPFAENGER_SICHERUNG fehlt' -u ARCHIV_AGE_EMPFAENGER_SICHERUNG
erwarte_konfigurationsfehler 'ARCHIV_AGE_EMPFAENGER_PROBE fehlt' -u ARCHIV_AGE_EMPFAENGER_PROBE
erwarte_konfigurationsfehler 'müssen verschiedene Schlüssel sein' "ARCHIV_AGE_EMPFAENGER_PROBE=$schluessel_a"
erwarte_konfigurationsfehler 'Sicherungs-Empfänger muss ein öffentlicher age-Schlüssel sein' 'ARCHIV_AGE_EMPFAENGER_SICHERUNG=age1abc'
erwarte_konfigurationsfehler 'Probe-Empfänger muss ein öffentlicher age-Schlüssel sein' "ARCHIV_AGE_EMPFAENGER_PROBE=$schluessel_c --foo"
erwarte_konfigurationsfehler 'Probe-Empfänger muss ein öffentlicher age-Schlüssel sein' "ARCHIV_AGE_EMPFAENGER_PROBE=$schluessel_c"$'\n'
erwarte_konfigurationsfehler 'ARCHIV_VOLLEXPORT muss 0 oder 1 sein' ARCHIV_VOLLEXPORT=2

empty_root="$temp/empty-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$empty_root
export MOCK_EMPTY_BUCKET=1
if ! "$script" 2> "$temp/empty.stderr"; then
  cat "$temp/empty.stderr" >&2
  exit 1
fi
empty_run=$(find "$empty_root/laeufe" -mindepth 1 -maxdepth 1 -type d -name 'lauf-*' -print -quit)
assert test -n "$empty_run"
assert test -s "$empty_run/bucket-urinet.bin.age"
assert test -s "$empty_run/inventar-urinet.jsonl.age"
assert test -s "$empty_run/FERTIG"
export MOCK_EMPTY_BUCKET=0

export ARCHIV_SICHERUNGSVERZEICHNIS=/
if "$script" > /dev/null 2> "$temp/root-path.stderr"; then
  printf 'Das Stammverzeichnis hätte als Sicherungsverzeichnis abgelehnt werden müssen.\n' >&2
  exit 1
fi
assert grep -q 'Sicherungsverzeichnis darf nicht das Stammverzeichnis sein' "$temp/root-path.stderr"

# ---- Fehler zwischen Dump und Verschlüsselung (zum Beispiel volle Platte) ----------------------------------------
age_failed_root="$temp/age-failed-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$age_failed_root
export MOCK_FAIL_AGE=1
if "$script" > /dev/null 2> "$temp/age-failure.stderr"; then
  printf 'Fehler beim Verschlüsseln hätte den Lauf abbrechen müssen.\n' >&2
  exit 1
fi
assert grep -q 'Exportdatei konnte nicht verschlüsselt werden' "$temp/age-failure.stderr"
assert test ! -e "$age_failed_root/.taeglich.lock"
assert test -z "$(find "$age_failed_root" -mindepth 1 -maxdepth 1 -name '.arbeit.*' -print -quit)"
assert test -z "$(find "$age_failed_root/laeufe" -mindepth 1 -maxdepth 1 -type d -print -quit)"
if grep -rlE 'synthetic-database-dump|partial ciphertext' "$age_failed_root" > "$temp/age-klartext.treffer"; then
  cat "$temp/age-klartext.treffer" >&2
  printf 'Klartext oder unvollständiges Chiffrat blieb nach dem Fehler zurück.\n' >&2
  exit 1
fi
export MOCK_FAIL_AGE=0

# ---- Sperre ------------------------------------------------------------------------------------------------------
# Belegte Sperre eines lebenden Prozesses: Abbruch mit Exit 3, Sperre bleibt.
lock_root="$temp/lock-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$lock_root
mkdir -p "$lock_root/.taeglich.lock"
printf '%s\n' "$$" > "$lock_root/.taeglich.lock/pid"
if "$script" > /dev/null 2> "$temp/lock-belegt.stderr"; then
  printf 'Belegte Sperre hätte den Lauf verhindern müssen.\n' >&2
  exit 1
fi
assert grep -q 'Sperre ist belegt' "$temp/lock-belegt.stderr"
assert test -d "$lock_root/.taeglich.lock"

# Veraltete Sperre (Prozess existiert nicht mehr): wird übernommen, Klartext-Rest wird entfernt, Keycloak gestartet.
sh -c 'exit 0' &
toter_prozess=$!
wait "$toter_prozess" || true
printf '%s\n' "$toter_prozess" > "$lock_root/.taeglich.lock/pid"
mkdir -p "$lock_root/.arbeit.ABCD1234/klartext"
printf 'synthetic-private-sentinel\n' > "$lock_root/.arbeit.ABCD1234/klartext/manifest.key"
mkdir -p "$lock_root/laeufe/lauf-20000101T000000Z-42"
printf 'unvollständiges Manifest\n' > "$lock_root/laeufe/lauf-20000101T000000Z-42/LAUF-MANIFEST"
: > "$MOCK_LOG"
if ! "$script" 2> "$temp/lock-veraltet.stderr"; then
  cat "$temp/lock-veraltet.stderr" >&2
  exit 1
fi
assert grep -q 'Veraltete Sperre' "$temp/lock-veraltet.stderr"
assert test ! -e "$lock_root/.arbeit.ABCD1234"
assert test ! -e "$lock_root/laeufe/lauf-20000101T000000Z-42"
assert test ! -e "$lock_root/.taeglich.lock"
assert test -s "$(find "$lock_root/laeufe" -mindepth 2 -maxdepth 2 -name FERTIG -print -quit)"
start_zeile=$(grep -n 'start kc' "$MOCK_LOG" | head -n 1 | cut -d: -f1)
dump_zeile=$(grep -n 'pg_dump' "$MOCK_LOG" | head -n 1 | cut -d: -f1)
assert test "$start_zeile" -lt "$dump_zeile"

# ---- Zwei gleichzeitige Läufe und Zeitstempel-Kollisionen --------------------------------------------------------
manuell_root="$temp/manuell-entfernte-sperre"
export ARCHIV_SICHERUNGSVERZEICHNIS=$manuell_root
sh -c 'exit 0' &
abgebrochener_prozess=$!
wait "$abgebrochener_prozess" || true
mkdir -p "$manuell_root/.arbeit.ABCD1234/klartext" "$manuell_root/.arbeit.BCDE2345/klartext"
printf 'synthetic-private-sentinel\n' > "$manuell_root/.arbeit.ABCD1234/klartext/manifest.key"
printf '%s\n' "$abgebrochener_prozess" > "$manuell_root/.arbeit.ABCD1234/prozess.pid"
printf '%s\n' "$$" > "$manuell_root/.arbeit.BCDE2345/prozess.pid"
"$script" > /dev/null
assert test ! -e "$manuell_root/.arbeit.ABCD1234"
assert test -e "$manuell_root/.arbeit.BCDE2345"

gleichzeitig_root="$temp/concurrent-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$gleichzeitig_root
export MOCK_HANG_ZUWACHS=1
rm -f -- "$MOCK_STARTED" "$MOCK_RELEASE"
"$script" > /dev/null 2> "$temp/concurrent-first.stderr" &
erster_pid=$!
for _ in $(seq 1 100); do
  [[ -e $MOCK_STARTED ]] && break
  sleep 0.1
done
assert test -e "$MOCK_STARTED"
if "$script" > /dev/null 2> "$temp/concurrent-second.stderr"; then
  printf 'Ein zweiter gleichzeitiger Sicherungslauf hätte abbrechen müssen.\n' >&2
  exit 1
else
  gleichzeitig_status=$?
fi
assert test "$gleichzeitig_status" -eq 3
assert grep -q 'Ein Sicherungslauf läuft bereits' "$temp/concurrent-second.stderr"
assert test "$(< "$gleichzeitig_root/.taeglich.lock/pid")" = "$erster_pid"
: > "$MOCK_RELEASE"
wait "$erster_pid"
assert test ! -e "$gleichzeitig_root/.taeglich.lock"
assert test "$(find "$gleichzeitig_root/laeufe" -mindepth 1 -maxdepth 1 -type d -name 'lauf-*' | wc -l | tr -d ' ')" -eq 1
export MOCK_HANG_ZUWACHS=0
rm -f -- "$MOCK_STARTED" "$MOCK_RELEASE"

echtes_date=$(command -v date)
festes_datum_bin="$temp/festes-datum-bin"
mkdir -p "$festes_datum_bin"
cat > "$festes_datum_bin/date" <<'MOCK'
#!/usr/bin/env bash
if [[ $* == '-u +%Y%m%dT%H%M%SZ' ]]; then
  printf '20261116T000000Z\n'
else
  exec "$ECHTES_DATE" "$@"
fi
MOCK
chmod +x "$festes_datum_bin/date"
export ECHTES_DATE=$echtes_date
gleichzeitiges_datum_root="$temp/backup mit [Sonder] & Zeichen"
ARCHIV_COMPOSE_FILE="$temp/compose mit [Sonder] & Zeichen.yml"
export ARCHIV_COMPOSE_FILE ARCHIV_SICHERUNGSVERZEICHNIS=$gleichzeitiges_datum_root
printf 'synthetic compose\n' > "$ARCHIV_COMPOSE_FILE"
PATH="$festes_datum_bin:$PATH" "$script" 2> "$temp/fixed-date-first.stderr"
PATH="$festes_datum_bin:$PATH" "$script" 2> "$temp/fixed-date-second.stderr"
assert test "$(find "$gleichzeitiges_datum_root/laeufe" -mindepth 1 -maxdepth 1 -type d \
  -name 'lauf-20261116T000000Z-*' | wc -l | tr -d ' ')" -eq 2
compose_sonderdatei="$(cd -- "$(dirname -- "$ARCHIV_COMPOSE_FILE")" && pwd -P)/$(basename -- "$ARCHIV_COMPOSE_FILE")"
assert grep -Fq -- "docker compose --file $compose_sonderdatei" "$MOCK_LOG"

# ---- Abbruch durch SIGTERM ---------------------------------------------------------------------------------------
term_root="$temp/term-backup"
export ARCHIV_SICHERUNGSVERZEICHNIS=$term_root
export MOCK_HANG_ZUWACHS=1
rm -f -- "$MOCK_STARTED" "$MOCK_RELEASE"
: > "$MOCK_LOG"
"$script" > /dev/null 2> "$temp/term.stderr" &
lauf_pid=$!
for _ in $(seq 1 100); do
  [[ -e $MOCK_STARTED ]] && break
  sleep 0.1
done
assert test -e "$MOCK_STARTED"
kill -TERM "$lauf_pid"
: > "$MOCK_RELEASE"
term_status=0
wait "$lauf_pid" || term_status=$?
assert test "$term_status" -eq 143
assert test ! -e "$term_root/.taeglich.lock"
assert test -z "$(find "$term_root" -mindepth 1 -maxdepth 1 -name '.arbeit.*' -print -quit)"
assert test -z "$(find "$term_root/laeufe" -mindepth 1 -maxdepth 1 -type d -print -quit)"
assert grep -q 'start kc' "$MOCK_LOG"
export MOCK_HANG_ZUWACHS=0
rm -f -- "$MOCK_STARTED" "$MOCK_RELEASE"

# ---- Lauf-Manifest und Kette der Bucket-Zuwächse (Aufgabe 31.12) ----------------------------------------------------
export ARCHIV_SICHERUNGSVERZEICHNIS="$temp/kette"
export ARCHIV_MANDANTEN=urinet
export MOCK_SCHEMAS=$'m_urinet\n'
: > "$MOCK_LOG"

kill_bin="$temp/kill-bin"
mkdir -p "$kill_bin"
MOCK_REAL_MV=$(command -v mv)
MOCK_REAL_GREP=$(command -v grep)
export MOCK_REAL_MV MOCK_REAL_GREP
cat > "$kill_bin/mv" <<'MOCK'
#!/usr/bin/env bash
set -euo pipefail
quelle=${2:-}
ziel=${3:-}
fall=
case ${MOCK_KILL_AT:-} in
  manifest-published)
    [[ $quelle == */LAUF-MANIFEST.tmp && $ziel == */LAUF-MANIFEST ]] && fall=danach
    ;;
  fertig-written)
    [[ $quelle == */FERTIG.tmp && $ziel == */FERTIG ]] && fall=davor
    ;;
  fertig-published)
    [[ $quelle == */FERTIG.tmp && $ziel == */FERTIG ]] && fall=danach
    ;;
  before-publish)
    [[ $quelle == */verschluesselt && $ziel == */laeufe/lauf-* ]] && fall=davor
    ;;
  after-publish)
    [[ $quelle == */verschluesselt && $ziel == */laeufe/lauf-* ]] && fall=danach
    ;;
esac
if [[ $fall == davor ]]; then
  kill -KILL "$PPID" 2>/dev/null || true
  exit 0
fi
"$MOCK_REAL_MV" "$@"
if [[ $fall == danach ]]; then
  kill -KILL "$PPID" 2>/dev/null || true
fi
MOCK
cat > "$kill_bin/grep" <<'MOCK'
#!/usr/bin/env bash
set -euo pipefail
if [[ ${MOCK_KILL_AT:-} == manifest-written ]]; then
  for argument in "$@"; do
    if [[ $argument == */LAUF-MANIFEST.tmp ]]; then
      kill -KILL "$PPID" 2>/dev/null || true
      exit 0
    fi
  done
fi
exec "$MOCK_REAL_GREP" "$@"
MOCK
chmod +x "$kill_bin/mv" "$kill_bin/grep"

sigkill_test() {
  local punkt=$1 wurzel="$temp/sigkill-$1" pid status=0 manifest lauf
  export ARCHIV_SICHERUNGSVERZEICHNIS=$wurzel
  export MOCK_KILL_AT=$punkt
  PATH="$kill_bin:$PATH" "$script" > /dev/null 2> "$temp/$punkt.stderr" &
  pid=$!
  wait "$pid" 2>/dev/null || status=$?
  assert test "$status" -eq 137
  manifest=$(find "$wurzel/laeufe" -mindepth 1 -maxdepth 2 -type f -name LAUF-MANIFEST -print -quit)
  if [[ $punkt == after-publish ]]; then
    lauf=${manifest%/LAUF-MANIFEST}
    assert test -n "$manifest"
    assert test -s "$manifest"
    assert test -s "$lauf/FERTIG"
  else
    assert test -z "$manifest"
  fi
}

# Vor dem atomaren Rename bleibt das Manifest verborgen; danach sind Manifest und FERTIG gemeinsam sichtbar.
for punkt in manifest-written manifest-published fertig-written fertig-published before-publish after-publish; do
  sigkill_test "$punkt"
done
export MOCK_KILL_AT=

# Letzter vollständiger Lauf (mit FERTIG) im Sicherungsverzeichnis.
neuester_lauf() {
  local laeufe="$ARCHIV_SICHERUNGSVERZEICHNIS/laeufe" laufname
  # Nur Laufnamen sortieren; Verzeichnispfade können Bindestriche enthalten, die PID-Endung ist numerisch.
  laufname=$(find "$laeufe" -mindepth 1 -maxdepth 1 -type d -name 'lauf-*' -exec test -e '{}/FERTIG' ';' \
    -exec basename '{}' ';' | LC_ALL=C sort -t- -k2,2 -k3,3n | tail -n 1)
  [[ -z $laufname ]] || printf '%s/%s\n' "$laeufe" "$laufname"
}
# Summe des Chiffrats einer Datei laut SHA256SUMS.
summe_von() {
  awk -v datei="$2" '$2 == datei { print $1 }' "$1/SHA256SUMS"
}
# Summen der Kette eines Mandanten im Lauf-Manifest, nach Position geordnet, durch Leerzeichen getrennt.
kette_im_manifest() {
  awk -F'\t' -v m="$2" '$1 == "bucket" && $2 == m { print $3 ":" $4 }' "$1/LAUF-MANIFEST" | tr '\n' ' '
}
sicherung_lauf() {
  "$script" 2> "$temp/kette.stderr" || { cat "$temp/kette.stderr" >&2; exit 1; }
  sleep 1
}

gleichzeitige_laeufe="$temp/gleichzeitige-laeufe"
mkdir -p "$gleichzeitige_laeufe/laeufe/lauf-20261116T000000Z-9000" \
  "$gleichzeitige_laeufe/laeufe/lauf-20261116T000000Z-10000"
: > "$gleichzeitige_laeufe/laeufe/lauf-20261116T000000Z-9000/FERTIG"
: > "$gleichzeitige_laeufe/laeufe/lauf-20261116T000000Z-10000/FERTIG"
export ARCHIV_SICHERUNGSVERZEICHNIS=$gleichzeitige_laeufe
assert test "$(neuester_lauf)" = "$gleichzeitige_laeufe/laeufe/lauf-20261116T000000Z-10000"

export ARCHIV_SICHERUNGSVERZEICHNIS="$temp/kette"

# Lauf 1: erster Export, Kette mit Position 0.
sicherung_lauf
lauf1=$(neuester_lauf)
assert test -s "$lauf1/LAUF-MANIFEST"
assert test "$(dateirechte "$lauf1/LAUF-MANIFEST")" = 600
assert test "$(head -n 1 "$lauf1/LAUF-MANIFEST")" = "$(printf 'urinet-probe-lauf-v1\t%s' "${lauf1##*/}")"
assert test "$(wc -l < "$lauf1/LAUF-MANIFEST" | tr -d ' ')" -eq 7
assert grep -q "$(printf '^db\t-\t-\t%s$' "$(summe_von "$lauf1" archiv.dump.age)")" "$lauf1/LAUF-MANIFEST"
assert grep -q "$(printf '^keycloak\t-\t-\t%s$' "$(summe_von "$lauf1" keycloak.dump.age)")" "$lauf1/LAUF-MANIFEST"
assert grep -q "$(printf '^realm\t-\t-\t%s$' "$(summe_von "$lauf1" keycloak-realm.tar.age)")" "$lauf1/LAUF-MANIFEST"
assert grep -q "$(printf '^schluessel\t-\t-\t%s$' "$(summe_von "$lauf1" manifest.key.age)")" "$lauf1/LAUF-MANIFEST"
assert grep -q "$(printf '^inventar\turinet\t-\t%s$' "$(summe_von "$lauf1" inventar-urinet.jsonl.age)")" "$lauf1/LAUF-MANIFEST"
bucket1=$(summe_von "$lauf1" bucket-urinet.bin.age)
assert test "$(kette_im_manifest "$lauf1" urinet)" = "0:$bucket1 "
# Keine Dateinamen, Objektschlüssel oder Inhalte.
assert test -z "$(grep -E '\.age|\.dump|\.bin|synthetic' "$lauf1/LAUF-MANIFEST" || true)"
# Jede Summe des Manifests steht im Register (festhalten).
while IFS=$'\t' read -r _ _ _ summe; do
  [[ ${#summe} -eq 64 ]] || continue
  assert grep -q -- "--sha256 $summe" "$MOCK_LOG"
done < "$lauf1/LAUF-MANIFEST"

# Lauf 2 und 3: Die Kette wächst um den Zuwachs des Laufs, Inventar und Dumps sind die des jeweiligen Laufs.
sicherung_lauf
lauf2=$(neuester_lauf)
bucket2=$(summe_von "$lauf2" bucket-urinet.bin.age)
assert test "$lauf2" != "$lauf1"
assert test "$(kette_im_manifest "$lauf2" urinet)" = "0:$bucket1 1:$bucket2 "
assert grep -q "$(printf '^inventar\turinet\t-\t%s$' "$(summe_von "$lauf2" inventar-urinet.jsonl.age)")" "$lauf2/LAUF-MANIFEST"
assert test "$(wc -l < "$lauf2/LAUF-MANIFEST" | tr -d ' ')" -eq 8
sicherung_lauf
lauf3=$(neuester_lauf)
bucket3=$(summe_von "$lauf3" bucket-urinet.bin.age)
assert test "$(kette_im_manifest "$lauf3" urinet)" = "0:$bucket1 1:$bucket2 2:$bucket3 "

# Neuer Mandant: eigener Vollexport mit Kette ab 0, die Kette des bisherigen Mandanten wächst weiter.
export ARCHIV_MANDANTEN='urinet fabian-aschwanden'
export MOCK_SCHEMAS=$'m_urinet\nm_fabian_aschwanden\n'
sicherung_lauf
lauf4=$(neuester_lauf)
bucket4=$(summe_von "$lauf4" bucket-urinet.bin.age)
bucket4_privat=$(summe_von "$lauf4" bucket-fabian-aschwanden.bin.age)
assert test "$(kette_im_manifest "$lauf4" urinet)" = "0:$bucket1 1:$bucket2 2:$bucket3 3:$bucket4 "
assert test "$(kette_im_manifest "$lauf4" fabian-aschwanden)" = "0:$bucket4_privat "
assert grep -q "$(printf '^inventar\tfabian-aschwanden\t-\t' )" "$lauf4/LAUF-MANIFEST"

# Abbruch mitten im Lauf (Register schlägt fehl): kein Lauf-Manifest, der Zustand und damit die Kette bleiben unverändert.
zustand_vorher=$(< "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/aktuell")
sleep 1
MOCK_FAIL_FESTHALTEN=1 "$script" 2> "$temp/kette-abbruch.stderr" && { printf 'Abbruch erwartet.\n' >&2; exit 1; }
assert test "$(< "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/aktuell")" = "$zustand_vorher"
abgebrochen=$(find "$ARCHIV_SICHERUNGSVERZEICHNIS/laeufe" -mindepth 1 -maxdepth 1 -type d -name 'lauf-*' \
  ! -exec test -e '{}/FERTIG' ';' -print)
assert test -z "$(find "$ARCHIV_SICHERUNGSVERZEICHNIS/laeufe" -name 'LAUF-MANIFEST*' ! -path "$lauf1/*" ! -path "$lauf2/*" \
  ! -path "$lauf3/*" ! -path "$lauf4/*" -print -quit)"
for lauf in $abgebrochen; do
  assert test ! -e "$lauf/LAUF-MANIFEST"
  assert test ! -e "$lauf/FERTIG"
done
# Abbruch vor der Veröffentlichung (Export schlägt fehl): ebenfalls kein Manifest, kein Lauf.
sleep 1
MOCK_FAIL_ZUWACHS=1 "$script" 2> /dev/null && { printf 'Abbruch erwartet.\n' >&2; exit 1; }
assert test "$(< "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/aktuell")" = "$zustand_vorher"
# Der nächste Lauf setzt die Kette lückenlos fort, als hätte es den abgebrochenen Lauf nicht gegeben.
sleep 1
sicherung_lauf
lauf5=$(neuester_lauf)
bucket5=$(summe_von "$lauf5" bucket-urinet.bin.age)
assert test "$(kette_im_manifest "$lauf5" urinet)" = "0:$bucket1 1:$bucket2 2:$bucket3 3:$bucket4 4:$bucket5 "
assert test "$(kette_im_manifest "$lauf5" fabian-aschwanden)" = "0:$bucket4_privat 1:$(summe_von "$lauf5" bucket-fabian-aschwanden.bin.age) "

# Ungültige oder fehlende Kette: Vollexport statt Kette mit Lücke.
aktueller=$(< "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/aktuell")
printf '1\t%s\n' "$bucket1" > "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/laeufe/$aktueller/kette-urinet.tsv"
rm -- "$ARCHIV_SICHERUNGSVERZEICHNIS/.zustand/laeufe/$aktueller/kette-fabian-aschwanden.tsv"
sleep 1
sicherung_lauf
assert grep -q 'Kette der Bucket-Zuwächse fehlt oder ist ungültig für Mandant urinet' "$temp/kette.stderr"
assert grep -q 'Kette der Bucket-Zuwächse fehlt oder ist ungültig für Mandant fabian-aschwanden' "$temp/kette.stderr"
lauf6=$(neuester_lauf)
assert test "$(kette_im_manifest "$lauf6" urinet)" = "0:$(summe_von "$lauf6" bucket-urinet.bin.age) "
assert test "$(kette_im_manifest "$lauf6" fabian-aschwanden)" = "0:$(summe_von "$lauf6" bucket-fabian-aschwanden.bin.age) "

# Neubeginn nach Vollexport: Die Kette beginnt bei 0, danach wächst sie wieder.
ARCHIV_VOLLEXPORT=1 sicherung_lauf
lauf7=$(neuester_lauf)
bucket7=$(summe_von "$lauf7" bucket-urinet.bin.age)
assert test "$(kette_im_manifest "$lauf7" urinet)" = "0:$bucket7 "
sicherung_lauf
lauf8=$(neuester_lauf)
assert test "$(kette_im_manifest "$lauf8" urinet)" = "0:$bucket7 1:$(summe_von "$lauf8" bucket-urinet.bin.age) "
assert test "$(kette_im_manifest "$lauf8" fabian-aschwanden | wc -w | tr -d ' ')" -eq 2

# Ein Mandant wird aus der aktiven Sicherungsliste entfernt: Der verbleibende Mandant setzt seine eigene Kette fort.
export ARCHIV_MANDANTEN=urinet
export MOCK_SCHEMAS=$'m_urinet\n'
sicherung_lauf
lauf9=$(neuester_lauf)
bucket9=$(summe_von "$lauf9" bucket-urinet.bin.age)
assert test "$(kette_im_manifest "$lauf9" urinet)" = "0:$bucket7 1:$(summe_von "$lauf8" bucket-urinet.bin.age) 2:$bucket9 "
assert test -z "$(grep -E '^(bucket|inventar)\tfabian-aschwanden\t' "$lauf9/LAUF-MANIFEST" || true)"
assert test -s "$lauf8/bucket-fabian-aschwanden.bin.age"

# Wird der zweite Mandant wieder aufgenommen, beginnt nur dessen Kette mit einem Vollexport.
export ARCHIV_MANDANTEN='urinet fabian-aschwanden'
export MOCK_SCHEMAS=$'m_urinet\nm_fabian_aschwanden\n'
sicherung_lauf
lauf10=$(neuester_lauf)
bucket10=$(summe_von "$lauf10" bucket-urinet.bin.age)
bucket10_privat=$(summe_von "$lauf10" bucket-fabian-aschwanden.bin.age)
assert test "$(kette_im_manifest "$lauf10" urinet)" = "0:$bucket7 1:$(summe_von "$lauf8" bucket-urinet.bin.age) 2:$bucket9 3:$bucket10 "
assert test "$(kette_im_manifest "$lauf10" fabian-aschwanden)" = "0:$bucket10_privat "
assert grep -q "$(printf '^inventar\tfabian-aschwanden\t-\t')" "$lauf10/LAUF-MANIFEST"

# ---- Echtes age: beide Identitäten entschlüsseln ------------------------------------------------------------------
if [[ -n $echtes_age && -n $echtes_age_keygen ]]; then
  age_root="$temp/age-backup"
  "$echtes_age_keygen" -o "$temp/sicherung.key" 2> /dev/null
  "$echtes_age_keygen" -o "$temp/probe.key" 2> /dev/null
  echter_a=$("$echtes_age_keygen" -y "$temp/sicherung.key")
  echter_b=$("$echtes_age_keygen" -y "$temp/probe.key")
  export ARCHIV_SICHERUNGSVERZEICHNIS=$age_root
  export ARCHIV_AGE_BIN=$echtes_age
  export ARCHIV_AGE_EMPFAENGER_SICHERUNG=$echter_a
  export ARCHIV_AGE_EMPFAENGER_PROBE=$echter_b
  assert "$script" 2> "$temp/age.stderr"
  age_lauf=$(find "$age_root/laeufe" -mindepth 1 -maxdepth 1 -type d -name 'lauf-*' -print -quit)
  for identitaet in sicherung probe; do
    "$echtes_age" --decrypt --identity "$temp/$identitaet.key" "$age_lauf/archiv.dump.age" > "$temp/entschluesselt"
    assert test "$(< "$temp/entschluesselt")" = synthetic-database-dump
    "$echtes_age" --decrypt --identity "$temp/$identitaet.key" "$age_lauf/manifest.key.age" > "$temp/entschluesselt"
    assert test "$(< "$temp/entschluesselt")" = synthetic-private-sentinel
    "$echtes_age" --decrypt --identity "$temp/$identitaet.key" "$age_lauf/keycloak-realm.tar.age" > "$temp/entschluesselt"
    assert test "$(tar -xOf "$temp/entschluesselt" wissenszaehler.tsv)" \
      = "$(printf 'urinet-wissenszaehler-v2\nurinet\t2\t3\t5\nfabian-aschwanden\t2\t3\t5')"
  done
  # Mit einer fremden Identität lässt sich nichts entschlüsseln.
  "$echtes_age_keygen" -o "$temp/fremd.key" 2> /dev/null
  if "$echtes_age" --decrypt --identity "$temp/fremd.key" "$age_lauf/archiv.dump.age" > /dev/null 2>&1; then
    printf 'Eine fremde Identität darf das Chiffrat nicht entschlüsseln.\n' >&2
    exit 1
  fi
  if command -v sha256sum >/dev/null 2>&1; then
    checksum=(sha256sum)
  else
    checksum=(shasum -a 256)
  fi
  (cd "$age_lauf" && "${checksum[@]}" --check SHA256SUMS >/dev/null)
  null_hash=$(printf '%064d' 0)
  sed -E "1s/^[0-9a-fA-F]{64}/$null_hash/" "$age_lauf/SHA256SUMS" > "$temp/SHA256SUMS.manipuliert"
  if (cd "$age_lauf" && "${checksum[@]}" --check "$temp/SHA256SUMS.manipuliert" >/dev/null 2>&1); then
    printf 'Eine manipulierte SHA256SUMS-Datei darf die Prüfung nicht bestehen.\n' >&2
    exit 1
  fi
else
  printf 'Hinweis: age oder age-keygen fehlt, der Test mit echtem age wurde übersprungen.\n' >&2
fi

printf 'Shell-Tests erfolgreich.\n'

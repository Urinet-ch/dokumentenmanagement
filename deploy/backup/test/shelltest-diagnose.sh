#!/usr/bin/env bash

SHELLTEST_SCRIPT=${BASH_SOURCE[1]:-$0}

shelltest_redact() {
  if (($#)); then
    printf '%s\n' "$1"
  else
    cat
  fi | sed -E \
    -e 's/age1[0-9a-z]{58}/[SCHLUESSEL REDIGIERT]/g' \
    -e 's/[[:xdigit:]]{64}/[HASH REDIGIERT]/g' \
    -e 's/(token|password|passwort|secret|schluessel)([=: ]+)[^[:space:]]+/\1\2[REDACTED]/g' \
    -e 's/[Bb]earer[[:space:]]+[^[:space:]]+/Bearer [REDACTED]/g' \
    -e 's#https?://[^[:space:]]+#[URL REDIGIERT]#g' \
    -e 's/[0-9]{1,3}(\.[0-9]{1,3}){3}(:[0-9]+)?/[ADRESSE REDIGIERT]/g' \
    -e 's/synthetic-private-sentinel/[SYNTHETISCHER SCHLUESSEL REDIGIERT]/g'
}

shelltest_auszug() {
  local beschreibung=$1 datei=$2
  if [[ ! -s $datei ]]; then
    printf 'Auszug %s: (keine Ausgabe)\n' "$beschreibung" >&3
    return 0
  fi
  printf 'Auszug %s (max. 8 Zeilen):\n' "$beschreibung" >&3
  tail -n 8 "$datei" | shelltest_redact >&3
}

fehler() {
  local datei=${1##*/} zeile=$2 befehl=$3 erwartet=$4 tatsaechlich=$5 stdout_datei=${6:-} stderr_datei=${7:-}
  SHELLTEST_FEHLER_GEMELDET=1
  printf 'FEHLER: %s:%s, Exit-Code %s.\n' \
    "$(shelltest_redact "$datei")" "$zeile" "$tatsaechlich" >&3
  printf 'Prüfung/Befehl: %s\nErwartet: %s\nTatsächlich: Exit-Code %s.\n' \
    "$(shelltest_redact "$befehl")" \
    "$(shelltest_redact "$erwartet")" "$tatsaechlich" >&3
  [[ -z $stdout_datei ]] || shelltest_auszug 'stdout der fehlgeschlagenen Prüfung' "$stdout_datei"
  [[ -z $stderr_datei ]] || shelltest_auszug 'stderr der fehlgeschlagenen Prüfung' "$stderr_datei"
  [[ -z ${SHELLTEST_RELEVANT_STDOUT:-} ]] || \
    shelltest_auszug 'Ausgabe des zuletzt geprüften Programms (stdout)' "$SHELLTEST_RELEVANT_STDOUT"
  [[ -z ${SHELLTEST_RELEVANT_STDERR:-} ]] || \
    shelltest_auszug 'Ausgabe des zuletzt geprüften Programms (stderr)' "$SHELLTEST_RELEVANT_STDERR"
  [[ -z ${SHELLTEST_STDERR:-} ]] || shelltest_auszug 'letzte Testmeldungen auf stderr' "$SHELLTEST_STDERR"
}

shelltest_unerwarteter_fehler() {
  local status=$1 datei=$2 zeile=$3 befehl=$4
  (( status != 0 )) || return 0
  if [[ ${SHELLTEST_FEHLER_GEMELDET:-0} != 1 ]]; then
    fehler "$datei" "$zeile" "$befehl" \
      'Befehl erfolgreich (Exit-Code 0)' "$status"
  fi
  exit "$status"
}

shelltest_beenden() {
  local status=$1 datei=$2 zeile=$3 befehl=$4
  if (( status != 0 )) && [[ ${SHELLTEST_FEHLER_GEMELDET:-0} != 1 ]]; then
    fehler "$datei" "$zeile" "$befehl" \
      'Shelltest erfolgreich (Exit-Code 0)' "$status"
  elif (( status == 0 )) && [[ -s ${SHELLTEST_STDERR:-} ]]; then
    cat "$SHELLTEST_STDERR" >&3
  fi
  trap - EXIT
  [[ -z ${SHELLTEST_TEMP_DIR:-} || ! -d $SHELLTEST_TEMP_DIR ]] || rm -rf -- "$SHELLTEST_TEMP_DIR"
  exit "$status"
}

shelltest_start() {
  SHELLTEST_TEMP_DIR=$1
  SHELLTEST_STDERR="$SHELLTEST_TEMP_DIR/shelltest.stderr"
  SHELLTEST_FEHLER_GEMELDET=0
  SHELLTEST_ASSERT_NUMMER=0
  SHELLTEST_RELEVANT_STDOUT=
  SHELLTEST_RELEVANT_STDERR=
  : > "$SHELLTEST_STDERR"
  exec 3>&2
  exec 2>> "$SHELLTEST_STDERR"
  trap 'shelltest_beenden "$?" "$0" "$LINENO" "$BASH_COMMAND"' EXIT
}

assert() {
  local status=0 stdout_datei stderr_datei befehl
  SHELLTEST_ASSERT_NUMMER=$((SHELLTEST_ASSERT_NUMMER + 1))
  stdout_datei="$SHELLTEST_TEMP_DIR/.assert-$SHELLTEST_ASSERT_NUMMER.stdout"
  stderr_datei="$SHELLTEST_TEMP_DIR/.assert-$SHELLTEST_ASSERT_NUMMER.stderr"
  befehl="assert $*"
  if "$@" > "$stdout_datei" 2> "$stderr_datei"; then
    cat "$stdout_datei"
    cat "$stderr_datei" >&2
    rm -f -- "$stdout_datei" "$stderr_datei"
    return 0
  else
    status=$?
  fi
  fehler "$SHELLTEST_SCRIPT" "${BASH_LINENO[0]:-$LINENO}" "$befehl" \
    'Prüfung erfolgreich (Exit-Code 0)' "$status" "$stdout_datei" "$stderr_datei"
  exit 1
}

shelltest_abbruch() {
  local pruefung=$1 erwartet=$2 stdout_datei=${3:-} stderr_datei=${4:-}
  fehler "${BASH_SOURCE[1]:-$SHELLTEST_SCRIPT}" "${BASH_LINENO[0]:-$LINENO}" \
    "$pruefung" "$erwartet" 1 "$stdout_datei" "$stderr_datei"
  exit 1
}

trap 'shelltest_unerwarteter_fehler "$?" "$0" "$LINENO" "$BASH_COMMAND"' ERR

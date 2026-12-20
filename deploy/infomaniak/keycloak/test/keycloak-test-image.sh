#!/usr/bin/env bash

keycloak_test_image() {
  if [[ -n ${KEYCLOAK_TEST_IMAGE:-} ]]; then
    printf '%s\n' "$KEYCLOAK_TEST_IMAGE"
    return
  fi

  local zeile muster
  if ! zeile=$(awk '
    toupper($1) == "FROM" && ($0 ~ /quay\.io\/keycloak\/keycloak/ || tolower($NF) == "keycloak") {
      zeile = $0
      anzahl++
    }
    END { if (anzahl == 1) print zeile; else exit 1 }
  ' "$1"); then
    echo "Keycloak-Test-Image: FROM-Zeile in $1 fehlt, ist nicht lesbar oder nicht eindeutig." >&2
    return 1
  fi
  muster='^[[:space:]]*[Ff][Rr][Oo][Mm][[:space:]]+(quay\.io/keycloak/keycloak:[[:alnum:]_][[:alnum:]_.-]*@sha256:[a-f0-9]{64})[[:space:]]+[Aa][Ss][[:space:]]+[Kk][Ee][Yy][Cc][Ll][Oo][Aa][Kk][[:space:]]*$'
  if [[ ! $zeile =~ $muster ]]; then
    echo "Keycloak-Test-Image: Ungültige FROM-Zeile in $1; erwartet werden Tag und SHA-256-Digest." >&2
    return 1
  fi
  printf '%s\n' "${BASH_REMATCH[1]}"
}

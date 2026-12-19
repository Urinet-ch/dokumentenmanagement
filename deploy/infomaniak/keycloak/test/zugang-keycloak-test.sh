#!/usr/bin/env bash
set -Eeuo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
source "$root/deploy/infomaniak/keycloak/test/keycloak-test-image.sh"
image=$(keycloak_test_image "$root/deploy/infomaniak/keycloak/Dockerfile")
if ! docker run --rm --entrypoint test "$image" -f /opt/keycloak/providers/archiv-zugang.jar; then
  echo "Das Keycloak-Testimage enthält den Archiv-Provider nicht." >&2
  exit 1
fi
suffix=$(openssl rand -hex 8)
intern="v1netz-intern-$suffix"
proxy=${KEYCLOAK_ZUGANG_TEST_PROXY:-v1netz-proxy-$suffix}
server="v1netz-kc-$suffix"
mail="v1netz-mail-$suffix"
datenbank="v1netz-db-$suffix"
intern_erstellt=false
proxy_erstellt=false
server_erstellt=false
mail_erstellt=false
datenbank_erstellt=false
aufraeumen() {
  local status=$?
  if (( status != 0 )) && $server_erstellt; then
    docker logs --tail 80 "$server" >&2 || true
  fi
  if $server_erstellt; then docker rm -f "$server" >/dev/null; fi
  if $mail_erstellt; then docker rm -f "$mail" >/dev/null; fi
  if $datenbank_erstellt; then docker rm -f "$datenbank" >/dev/null; fi
  if $proxy_erstellt; then docker network rm "$proxy" >/dev/null; fi
  if $intern_erstellt; then docker network rm "$intern" >/dev/null; fi
}
trap aufraeumen EXIT

docker network create --internal "$intern" >/dev/null
intern_erstellt=true
docker run -d --name "$datenbank" --network "$intern" --network-alias db \
  -e POSTGRES_DB=keycloak -e POSTGRES_USER=synthetisch -e POSTGRES_PASSWORD=synthetischer-testwert \
  pgvector/pgvector:0.8.7-pg17-trixie@sha256:89947206f52eac3a9df9b663df7e76987cbdc623be6576b3a524953d568700d7 >/dev/null
datenbank_erstellt=true
bereit=false
for ((versuch=0; versuch<60; versuch++)); do
  if docker exec "$datenbank" pg_isready -U synthetisch -d keycloak >/dev/null 2>&1; then
    bereit=true
    break
  fi
  sleep 1
done
$bereit || { echo "Testdatenbank nicht bereit." >&2; exit 1; }
docker run -d --name "$mail" --network "$intern" --network-alias mailpit \
  axllent/mailpit:v1.35.0@sha256:e8e223dffcee725fc0e54371980e4c640a8994bcc38426a381f71988ef0749ec >/dev/null
mail_erstellt=true
if [[ -z "${KEYCLOAK_ZUGANG_TEST_PROXY:-}" ]]; then
  docker network create --internal "$proxy" >/dev/null
  proxy_erstellt=true
fi
docker run -d --name "$server" --network "$intern" --network-alias kc-intern \
  -e ARCHIV_KC_INTERN_NAME=kc-intern \
  -e KC_PROXY_HEADERS=xforwarded \
  -e KC_DB_URL=jdbc:postgresql://db:5432/keycloak \
  -e KC_DB_USERNAME=synthetisch -e KC_DB_PASSWORD=synthetischer-testwert \
  -e KC_HTTP_ENABLED=true -e KC_HOSTNAME_STRICT=false \
  -e KC_BOOTSTRAP_ADMIN_USERNAME=synthetisch \
  -e KC_BOOTSTRAP_ADMIN_PASSWORD=synthetischer-testwert \
  -v "$root/deploy/keycloak/realm-test.json:/opt/keycloak/data/import/realm-export.json:ro" \
  --entrypoint /opt/keycloak/bin/kc.sh "$image" start --optimized --import-realm >/dev/null
server_erstellt=true
docker network connect --alias kc-web "$proxy" "$server"

http_status() {
  docker run --rm --network "$1" --entrypoint bash "$image" -c '
    set -e
    exec 3<>"/dev/tcp/$1/8080"
    printf "%s %s HTTP/1.0\r\nHost: localhost\r\nX-Forwarded-Host: kc-intern\r\nX-Forwarded-For: 127.0.0.1\r\nConnection: close\r\n\r\n" "$3" "$2" >&3
    read -r proto status rest <&3
    printf "%s\n" "$status"
  ' _ "$2" "$3" "${4:-GET}"
}

http_erwarten() {
  local beschreibung=$1 netz=$2 ziel=$3 pfad=$4 methode=$5 status erwartet
  shift 5
  if ! status=$(http_status "$netz" "$ziel" "$pfad" "$methode"); then
    echo "HTTP-Prüfung fehlgeschlagen: $beschreibung" >&2
    return 1
  fi
  for erwartet in "$@"; do
    if [[ $status == "$erwartet" ]]; then
      return 0
    fi
  done
  echo "Unerwarteter Status für $beschreibung: $status" >&2
  return 1
}

bereit=false
for ((versuch=0; versuch<90; versuch++)); do
  if [[ $(http_status "$intern" kc-intern /realms/master/.well-known/openid-configuration 2>/dev/null) == 200 ]]; then
    bereit=true
    break
  fi
  sleep 2
done
if [[ $bereit != true ]]; then
  echo "Keycloak-Testserver nicht bereit." >&2
  exit 1
fi

if ! http_erwarten "Admin-Schreibaufruf" "$proxy" kc-web /admin/realms POST 403 404 405; then
  exit 1
fi
for pfad in /%61dmin/master/console/ /realms/%6daster/.well-known/openid-configuration \
  /realms/urinet-archiv/../master/.well-known/openid-configuration; do
  if ! http_erwarten "$pfad" "$proxy" kc-web "$pfad" GET 400 403 404; then
    exit 1
  fi
done
for pfad in /admin/master/console/ /admin/realms /realms/master/.well-known/openid-configuration \
  /.well-known/openid-configuration/realms/master; do
  if ! http_erwarten "$pfad" "$proxy" kc-web "$pfad" GET 403 404; then
    exit 1
  fi
done
if ! http_erwarten "Realm-Discovery" "$proxy" kc-web /realms/urinet-archiv/.well-known/openid-configuration GET 200; then
  exit 1
fi
if ! http_erwarten "interne Admin-Konsole" "$intern" kc-intern /admin/master/console/ GET 200; then
  exit 1
fi
if [[ -n "${KEYCLOAK_ZUGANG_TEST_PROXY:-}" ]]; then
  if ! http_erwarten "öffentliche Liveness" "$proxy" api /q/health/live GET 200; then
    exit 1
  fi
  for pfad in /q/health/ready /q/metrics; do
    if ! http_erwarten "$pfad" "$proxy" api "$pfad" GET 403 404; then
      exit 1
    fi
  done
  docker run --rm --network "$proxy" --entrypoint bash "$image" -c '
    if timeout 3 bash -c "exec 3<>/dev/tcp/api/9000" 2>/dev/null; then
      echo "API-Management ist erreichbar." >&2
      exit 1
    fi
  '
fi
docker run --rm --network "$intern" --entrypoint bash "$image" -c '
  set -e
  export KC_OPTS="-Duser.home=/tmp -Xmx96m"
  export KC_CLI_PASSWORD=synthetischer-testwert
  /opt/keycloak/bin/kcadm.sh config credentials --server http://kc-intern:8080 --realm master --user synthetisch >/dev/null
  /opt/keycloak/bin/kcadm.sh get realms/urinet-archiv >/dev/null
  k=/opt/keycloak/bin/kcadm.sh
  id=$($k create users -r urinet-archiv -i -s username=probe -s enabled=true \
    -s email=probe@example.invalid -s emailVerified=true -s firstName=Pro -s lastName=Be \
    -s '"'"'attributes.mandant=["urinet"]'"'"')
  $k update "users/$id/execute-actions-email" -r urinet-archiv -b '"'"'["UPDATE_PASSWORD"]'"'"'
  $k set-password -r urinet-archiv --username probe --new-password Probe-nur-test-1
  cid=$($k get clients -r urinet-archiv -q clientId=archiv-pwa --fields id --format csv --noquotes | tail -n 1)
  $k update "clients/$cid" -r urinet-archiv -s directAccessGrantsEnabled=true
  $k update realms/urinet-archiv -s '"'"'directGrantFlow=direct grant'"'"'
  $k update "users/$id" -r urinet-archiv -s '"'"'requiredActions=[]'"'"'
'
docker run --rm --network "$proxy" --entrypoint bash "$image" -c '
  set -e
  body="grant_type=password&client_id=archiv-pwa&username=probe&password=Probe-nur-test-1"
  exec 3<>/dev/tcp/kc-web/8080
  printf "POST /realms/urinet-archiv/protocol/openid-connect/token HTTP/1.0\r\nHost: localhost\r\nContent-Type: application/x-www-form-urlencoded\r\nContent-Length: %s\r\nConnection: close\r\n\r\n%s" "${#body}" "$body" >&3
  read -r proto status rest <&3
  [[ $status == 200 ]] || { echo "Anmeldung fehlgeschlagen: $status" >&2; exit 1; }
'
echo "Keycloak-Zugang geprüft."

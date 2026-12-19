#!/usr/bin/env bash
set -Eeuo pipefail

root=$(cd "$(dirname "$0")/../../../.." && pwd)
image=${KEYCLOAK_ZUGANG_TEST_IMAGE:?Testimage angeben}
suffix=$(openssl rand -hex 8)
intern="v1netz-intern-$suffix"
proxy="v1netz-proxy-$suffix"
server="v1netz-kc-$suffix"
intern_erstellt=false
proxy_erstellt=false
server_erstellt=false
aufraeumen() {
  local status=$?
  if (( status != 0 )) && $server_erstellt; then
    docker logs --tail 80 "$server" >&2 || true
  fi
  if $server_erstellt; then docker rm -f "$server" >/dev/null; fi
  if $proxy_erstellt; then docker network rm "$proxy" >/dev/null; fi
  if $intern_erstellt; then docker network rm "$intern" >/dev/null; fi
}
trap aufraeumen EXIT

docker network create --internal "$intern" >/dev/null
intern_erstellt=true
docker network create --internal "$proxy" >/dev/null
proxy_erstellt=true
docker run -d --name "$server" --network "$intern" --network-alias kc-intern \
  -e ARCHIV_KC_INTERN_NAME=kc-intern \
  -e KC_BOOTSTRAP_ADMIN_USERNAME=synthetisch \
  -e KC_BOOTSTRAP_ADMIN_PASSWORD=synthetischer-testwert \
  -v "$root/deploy/keycloak/realm-test.json:/opt/keycloak/data/import/realm-export.json:ro" \
  --entrypoint /opt/keycloak/bin/kc.sh "$image" start-dev --import-realm >/dev/null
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

bereit=false
for ((versuch=0; versuch<90; versuch++)); do
  if [[ $(http_status "$intern" kc-intern /realms/master/.well-known/openid-configuration 2>/dev/null) == 200 ]]; then
    bereit=true
    break
  fi
  sleep 2
done
for pfad in /%61dmin/master/console/ /realms/%6daster/.well-known/openid-configuration; do
  status=$(http_status "$proxy" kc-web "$pfad")
  [[ $status == 400 || $status == 403 || $status == 404 ]] || { echo "Unerwarteter Status für $pfad: $status" >&2; ergebnis=1; }
done
status=$(http_status "$proxy" kc-web /admin/realms POST)
[[ $status == 403 || $status == 404 || $status == 405 ]] || { echo "Unerwarteter Status für POST: $status" >&2; ergebnis=1; }
$bereit || { echo "Keycloak-Testserver nicht bereit." >&2; exit 1; }

ergebnis=0
for pfad in /admin/master/console/ /admin/realms /realms/master/.well-known/openid-configuration; do
  status=$(http_status "$proxy" kc-web "$pfad")
  [[ $status == 403 || $status == 404 ]] || { echo "Unerwarteter Status für $pfad: $status" >&2; ergebnis=1; }
done
if (( ergebnis != 0 )); then exit 1; fi
[[ $(http_status "$proxy" kc-web /realms/urinet-archiv/.well-known/openid-configuration) == 200 ]]
[[ $(http_status "$intern" kc-intern /admin/master/console/) == 200 ]]
docker run --rm --network "$intern" --entrypoint bash "$image" -c '
  set -e
  export KC_OPTS="-Duser.home=/tmp -Xmx96m"
  export KC_CLI_PASSWORD=synthetischer-testwert
  /opt/keycloak/bin/kcadm.sh config credentials --server http://kc-intern:8080 --realm master --user synthetisch >/dev/null
  /opt/keycloak/bin/kcadm.sh get realms/urinet-archiv >/dev/null
'
echo "Keycloak-Zugang geprüft."

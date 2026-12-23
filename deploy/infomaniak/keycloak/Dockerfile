# Keycloak für die VPS (Aufgabe 1.9). Die Distribution stammt aus demselben gepinnten Image wie die Dev Services.
# Gebaut und ausgeführt wird sie mit dem für CVE-2026-114938 behobenen Temurin 25.0.5.1+2 (Docker-Tag 25.0.5.1_2).
# Der Deploy-Workflow taggt das Image als archiv:kc-<version> (Compose-Policy der VPS). Build-Kontext: deploy/.
FROM quay.io/keycloak/keycloak:26.8.4-1@sha256:2fb894a2f22d48cecaf538fa7c552e6cbd8958dbd4f39f5c2718fbdf37778b17 AS keycloak

FROM eclipse-temurin:25.0.5.1_2-jdk-noble@sha256:e1a6ad3d4280bd8c0e501c240b51c85534caf2322a2ae9156fc64ed263f3892f AS build
ENV KC_RUN_IN_CONTAINER=true
COPY --from=keycloak --chown=1000:0 /opt/keycloak/ /opt/keycloak/
COPY --chown=1000:0 infomaniak/keycloak/zugang/ /tmp/zugang/
USER 1000:0
RUN mkdir -p /tmp/zugang/classes/META-INF \
    && javac -cp '/opt/keycloak/lib/lib/main/*' -d /tmp/zugang/classes /tmp/zugang/VerwaltungszugangFilter.java \
    && touch /tmp/zugang/classes/META-INF/beans.xml \
    && jar --create --file /opt/keycloak/providers/archiv-zugang.jar -C /tmp/zugang/classes .
RUN /opt/keycloak/bin/kc.sh build --db=postgres --health-enabled=true --cache=local

FROM eclipse-temurin:25.0.5.1_2-jre-noble@sha256:22979b66470fe2b26bfe2716793388ddcc131cc6965772f1d0383c8154138fdd
ENV KC_RUN_IN_CONTAINER=true
# Sicherheitsupdates von Ubuntu beim Bau (Spec 13, Req 4.5): Das Temurin-Image wird seltener gebaut, als Ubuntu
# Korrekturen liefert. Java stammt im Basis-Image nicht aus apt und bleibt auf der Version des Digests; Keycloak kommt
# aus dem Image oben. Der Deploy baut dieses Image bei jedem Lauf neu. Wiederholung wie im API-Image (langsamer Mirror).
RUN set -eu; \
    for versuch in 1 2 3; do \
        apt-get -o Acquire::Retries=5 update \
        && DEBIAN_FRONTEND=noninteractive apt-get -o Acquire::Retries=5 upgrade -y --no-install-recommends \
        && break; \
        [ "$versuch" -lt 3 ] || exit 1; \
        sleep 15; \
    done \
    && dpkg-query -W -f='${db:Status-Abbrev} ${binary:Package}\t${Version}\n' | awk '$1 == "ii" {print $2 "\t" $3}' >&2 \
    && apt-get clean \
    && rm -rf /var/lib/apt/lists/*
COPY --from=build --chown=1000:0 /opt/keycloak/ /opt/keycloak/
COPY --chown=1000:0 keycloak/realm-export.json /opt/keycloak/data/import/realm-export.json
COPY --chown=1000:0 infomaniak/keycloak/haeufige-passwoerter.txt /opt/keycloak/data/password-blacklists/haeufige-passwoerter.txt
COPY --chown=1000:0 infomaniak/keycloak/passwortliste-lizenz.txt /opt/keycloak/data/archiv-lizenzen/passwortliste-lizenz.txt
RUN mkdir -p /opt/keycloak/data/archiv-export \
    && chown 1000:1000 /opt/keycloak/data/archiv-export \
    && chmod 0700 /opt/keycloak/data/archiv-export
# Login-Theme des Mandanten VHF/GSK (Aufgabe 10.3); gewählt wird es am Client im Realm (Admin-Konsole, Hinweis in design.md)
COPY --chown=1000:0 infomaniak/keycloak/themes/vhf-gsk /opt/keycloak/themes/vhf-gsk
COPY --chown=1000:0 infomaniak/keycloak/themes/urinet-archiv /opt/keycloak/themes/urinet-archiv
COPY infomaniak/keycloak/start.sh /opt/keycloak/bin/archiv-start.sh
USER 1000:1000
ENTRYPOINT ["/opt/keycloak/bin/archiv-start.sh"]

# PostgreSQL 17 mit pgvector für die VPS (Aufgabe 1.9, design.md «Betrieb auf der VPS»). Der Deploy-Workflow
# taggt das Image als archiv:db-<version> (Compose-Policy der VPS: Fremd-Images unter dem App-Namen).
# Dieselbe Version wie die Dev Services (quarkus.datasource.devservices.image-name), geprüft von DeployImagesTest.
FROM pgvector/pgvector:0.8.7-pg17-trixie@sha256:89947206f52eac3a9df9b663df7e76987cbdc623be6576b3a524953d568700d7

# Sicherheits-Updates von Debian beim Bau einspielen (Spec 13, Req 4.5): pgvector baut sein Image seltener, als Debian
# Korrekturen liefert, und der Sicherheits-Lauf meldet Lücken mit Korrektur als rot. Der Deploy baut dieses Image bei
# jedem Lauf neu. PostgreSQL und pgvector (Pakete aus dem PGDG-Repo) bleiben auf der Version des Basis-Images; sie
# wechseln nur mit einem neuen Digest oben, damit Dev Services und Deploy dieselbe Version haben (DeployImagesTest).
RUN set -eux; \
    pakete="$(dpkg-query -W -f '${db:Status-Abbrev} ${Package}\n' 'postgresql*' libpq5 | awk '$1 == "ii" {print $2}')"; \
    test -n "$pakete" || { echo "Keine installierten PostgreSQL-Pakete zum Zurückhalten gefunden" >&2; exit 1; }; \
    apt-mark hold $pakete; \
    apt-get update; \
    DEBIAN_FRONTEND=noninteractive apt-get -y upgrade --no-install-recommends; \
    dpkg-query -W -f '${db:Status-Abbrev} ${binary:Package}\t${Version}\n' | awk '$1 == "ii" {print $2 "\t" $3}' >&2; \
    apt-get clean; \
    rm -rf /var/lib/apt/lists/*

COPY 10-archiv-rollen.sh /docker-entrypoint-initdb.d/10-archiv-rollen.sh

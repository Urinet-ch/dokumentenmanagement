# Dienst «sftp»: Scan-Eingang für den Netzwerkscanner (Spec 09, design.md Abschnitt 1, ADR-016). Compose und
# Deploy-Einbindung folgen getrennt mit den Aufgaben 28.3 und 28.4.
# Bauen: mvn -B -ntp -f deploy/infomaniak/sftp/pom.xml package && docker build -t archiv-sftp:lokal deploy/infomaniak/sftp
# Basis wie das Image der API (backend/src/main/docker/Dockerfile.jvm), per Digest gepinnt.
FROM eclipse-temurin:25.0.5.1_2-jre-noble@sha256:22979b66470fe2b26bfe2716793388ddcc131cc6965772f1d0383c8154138fdd

# Sicherheitsupdates von Ubuntu beim Bau, wie im Image der API (Spec 13, Req 4.5); Java bleibt auf der Version des Digests.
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

COPY target/scan-eingang-sftp.jar /opt/archiv-sftp/scan-eingang-sftp.jar
# Wurzel des Eingangs; im Betrieb das Volume archiv_eingang, lokal ein eingehängter Ordner
RUN mkdir -p /srv/eingang && chown 10001:0 /srv/eingang && chmod 0770 /srv/eingang

# Ohne Root (numerische uid wie die API); der Port liegt darum über 1024 (ARCHIV_SFTP_PORT, Standard 2222)
USER 10001
EXPOSE 2222
ENV MALLOC_ARENA_MAX=1
ENTRYPOINT ["java", "-Xmx20m", "-Xss256k", "-XX:MaxMetaspaceSize=24m", "-XX:ReservedCodeCacheSize=8m", "-XX:MaxDirectMemorySize=8m", "-XX:ActiveProcessorCount=1", "-XX:+UseSerialGC", "-XX:+ExitOnOutOfMemoryError", "-jar", "/opt/archiv-sftp/scan-eingang-sftp.jar"]

# Docker Hub: Ausfallvorsorge für CI und Deploy

Stand: 17.12.2026, Patch-Prüfbasis `b23d22936`. Am 16.12. ab etwa 21:20 Uhr
(Schweizer Zeit) scheiterten Backend-Läufe beim Image-Bezug mit
`401 Unauthorized` und `toomanyrequests`. Unsere Workflows melden sich nicht
bei Docker Hub an. Laut dem öffentlichen Issue
[actions/runner-images#15549](https://github.com/actions/runner-images/issues/15549)
wurde die auf den GitHub-Runnern vorkonfigurierte Docker-Hub-Anmeldung
abgelehnt; gleichartige Fehler wurden auch bei anderen Projekten beobachtet.
Das beschreibt den unmittelbar beobachteten Fehler, nicht dessen abschliessende
technische Ursache.

[GitHub Status](https://www.githubstatus.com/incidents/d3qyz0m9fr1n) meldete
am 16.12. um 22:41 Uhr Schweizer Zeit Erholung und um 22:48 Uhr die Auflösung;
ein detaillierter Ursachenbericht stand dort noch aus. Auch unsere Läufe
erholten sich um etwa 22:40 Uhr: Ein vollständiger
[CI-Lauf](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/49908117428)
endete um 22:38 Uhr erfolgreich, ein weiterer
[Lauf](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/49905849226)
um 22:55 Uhr. Beide enthalten erfolgreiche Backend- und Docker-Jobs. Ein neuer Deploy
kann bei einem erneuten Ausfall betroffen sein; ein bereits laufendes Archiv
ist davon nicht automatisch betroffen.

## Bezugsstellen

«CI» umfasst auch Browser- und ergänzende Testläufe. Ein Ausfall blockiert
einen aufgeführten Lauf nur, wenn er das Image tatsächlich benötigt und es
nicht bereits lokal verfügbar ist. Ein fehlgeschlagener Pflichtlauf blockiert
indirekt auch den CI-Nachweis für einen neuen Deploy.

| Stelle | Image und Pin | Wirkung bei Docker-Hub-Ausfall |
| --- | --- | --- |
| `backend/src/main/docker/Dockerfile.jvm`, CI `backend`, `gruppen`, `docker`, Werkzeug-Tests und Deploy | `eclipse-temurin:25.0.5.1_2-jre-noble`, SHA-256-Digest | CI und Deploy |
| `deploy/infomaniak/sftp/Dockerfile`, SFTP-Smoke-Test in CI `build` und Deploy | derselbe Temurin-JRE-Digest | CI und Deploy |
| `deploy/infomaniak/keycloak/Dockerfile`, CI `docker` und Deploy | `eclipse-temurin:25.0.5.1_2-jdk-noble` und JRE wie oben, je SHA-256-Digest | CI und Deploy |
| `deploy/infomaniak/db/Dockerfile`, Deploy | `pgvector/pgvector:0.8.7-pg17-trixie`, SHA-256-Digest | Deploy; zusätzlich indirekt durch die CI |
| `backend/src/main/resources/application.properties`, PostgreSQL-Dev-Service | `pgvector/pgvector:0.8.7-pg17-trixie`, nur Tag | CI: Backend, Browser und Ceph-Tests; Deploy indirekt |
| `backend/compose-devservices.yml`, Compose-Dev-Service | `axllent/mailpit:v1.35.0`, SHA-256-Digest | CI: Backend, Browser und gegebenenfalls Ceph; Deploy indirekt |
| `backend/src/test/java/ch/urinet/archiv/sicherheit/ExportKeycloak.java` | `axllent/mailpit:v1.33.1` und `curlimages/curl:8.23.0`, je SHA-256-Digest | CI bei den betreffenden Tests; Deploy indirekt |
| Testcontainers, von Quarkus-Dev-Services sowie Backend- und SFTP-Tests genutzt | Hilfsimages für Aufräumen, Startprüfung und Host-Zugriff, insbesondere `testcontainers/ryuk`, `alpine` und `alpine/socat`; Tags aus der jeweiligen Bibliotheksversion, keine Pins im Repository | CI je nach Testpfad; Deploy indirekt |
| `docker/setup-buildx-action` in CI `backend` und `gruppen` | `moby/buildkit:buildx-stable-1`, Standard des `docker-container`-Treibers; kein Digest im Workflow | CI; Deploy indirekt. Der Action-SHA pinnt nicht das BuildKit-Image |
| CI `wordpress`, wp-env 12.2.0 und `.wp-env.json` | `mariadb:lts`, `wordpress:php8.2` und `wordpress:cli-php8.2`; nur Tags, von wp-env für Entwicklungs- und Testdienste verwendet | CI `wordpress` und damit Testvollständigkeit; Deploy indirekt |
| `.github/scripts/lade-devservices-images.sh` in `backend` und `gruppen` | liest PostgreSQL, Keycloak, MinIO und Mailpit aus den genannten Konfigurationen; keine eigenen Versionen | Vorladen allein blockiert nicht: Fehler werden unterdrückt; die späteren Starts können CI blockieren |

Der BuildKit-Cache `type=gha` und der Maven-Cache ersetzen weder den
BuildKit-Start noch alle Image-Pulls. Die Dev-Service- und Testcontainers-Images
liegen im Docker-Daemon; Buildx mit `docker-container` besitzt zusätzlich eine
eigene Registry-Konfiguration. Der `docker`-Job und der Deploy nutzen
`docker build`, nicht die beiden Buildx-Actions.

Der WordPress-Job erzeugt seine Dockerfiles über wp-env und startet zusätzlich
MariaDB per Compose. Die Tags sind im npm-Paket vorgegeben und nicht durch
den npm-Lockfile als Image-Digest fixiert. phpMyAdmin ist in der aktuellen
Konfiguration nicht aktiviert und wird daher nicht bezogen.

Zur Abgrenzung: Keycloak (`quay.io/keycloak/keycloak:26.8.3-0`, Dev-Service
nur Tag, Dockerfile mit Digest), MinIO (`cgr.dev/chainguard/minio:latest`
mit Digest) und Ceph (`quay.io/ceph/ceph`, mit Digest) kommen nicht von Docker
Hub. Ihre Ausfälle bleiben unabhängig davon möglich. `deploy/backup/test/restore-compose.yml`
verweist für lokale Restore-Tests ebenfalls auf den oben genannten gepinnten
pgvector-Digest; die Shelltests im CI-Job `build` sind dagegen Mock-Tests.
Die Compose-Aliase `archiv:*` stehen für gebaute oder bereitgestellte Images
und sind keine zusätzlichen Docker-Hub-Basisimages. Die übrigen Workflows
`secret-scan.yml` und `ci-fehler.yml` deklarieren keinen Docker-Hub-Imagebezug.

## Optionen

| Option | Aufwand | Wirkung und Grenzen |
| --- | --- | --- |
| Nichts ändern, fehlgeschlagene Läufe nach Erholung wiederholen | Sehr klein | Keine neue Abhängigkeit oder Änderung; passend bei kurzer, behobener Störung. Während der Störung bleiben CI und gegebenenfalls Deploy blockiert; erneute Versuche sind nicht garantiert erfolgreich. |
| Vorkonfigurierte Docker-Hub-Anmeldung vor dem ersten Abruf entfernen | Klein bis mittel | Ein gezieltes `docker logout` auf jedem betroffenen kurzlebigen Runner kann die abgelehnte Anmeldung für Docker entfernen. Der anonyme Abruf unterliegt dem [Limit je IPv4-Adresse bzw. IPv6-/64-Netz](https://docs.docker.com/docker-hub/usage/pulls/); bei einem echten Hub-Ausfall hilft er nicht. Testcontainers und Buildx haben zusätzliche Konfigurationsquellen (unten). Ein Job-Schritt erreicht keine Job- oder Service-Container, die schon vor den Schritten starten. Kein Nachweis auf unseren Runnern erbracht. |
| `mirror.gcr.io` als Registry-Mirror für Daemon **und** BuildKit | Klein bis mittel | Kein Konto nötig; häufig angefragte Images können aus dem Cache kommen. Cache-Inhalt und Verfügbarkeit sind nicht garantiert; bei Cache-Miss wird Docker Hub benötigt. Keine vollständige Ausfallgarantie. |
| Eigene GHCR-Spiegel, unveränderte Manifest-Digests | Hoch | Nach vollständiger Vorbereitung auch bei einem Docker-Hub-Ausfall unabhängig; umfasst Basis-, Dev-Service-, Testcontainers- und BuildKit-Images samt Plattformen. Veröffentlichung, Zugriffsrechte, Speicher, Aktualisierung und Prüfung aller Digests brauchen einen eigenen Prozess. Andere Registries bleiben Abhängigkeiten. |
| Runner-/BuildKit-Cache | Mittel | Beschleunigt Treffer, aber GitHub-Runner sind kurzlebig; Cache-Miss, neue Tags und BuildKit-Bootstrap bleiben externe Abhängigkeiten. Kein Ersatz für eine Registry. |
| Docker-Hub-Anmeldung | Klein bis mittel | Kann Kontingente erhöhen, beseitigt aber keinen allgemeinen Hub-Ausfall; benötigt Konto, Zugang und Pflege. Keine Änderung oder Anlage von Secrets in diesem Vorschlag. |

Testcontainers liest gemäss [Dokumentation](https://java.testcontainers.org/supported_docker_environment/#docker-registry-authentication)
zuerst `DOCKER_AUTH_CONFIG`, sonst die Docker-Konfiguration aus `DOCKER_CONFIG`
oder dem Benutzerverzeichnis; Credential-Helper und ein Cache innerhalb des
Testprozesses sind ebenfalls zu beachten. `docker logout` allein entfernt
somit keine separat vorgegebenen Zugangsdaten. Vor dem Start der Tests muss
geprüft werden, dass keine alternative Quelle die Anmeldung erneut liefert.
[Buildx](https://docs.docker.com/build/building/registry-auth/) verwendet
die Docker-Zugangskonfiguration, kann aber auch eigene, nach Repository und
Scope ausgewählte Konfigurationen nutzen. Der Logout muss vor dem Bootstrap
und dem Build erfolgen; auch dort sind alternative Konfigurationen zu prüfen.
Keine Zugangsdaten oder Inhalte von Konfigurationsdateien protokollieren.

**Empfehlung:** Vorerst nichts ändern und bei einer vergleichbaren kurzen
Störung nach Erholung fehlgeschlagene Läufe wiederholen: Der Vorfall ist
behoben, und ein dauerhafter Logout tauscht die Runner-Anmeldung gegen ein
geteiltes anonymes Kontingent. Bei erneut abgelehnter Anmeldung den gezielten
Logout als temporäre Option auf frischen Runnern prüfen, einschliesslich
Testcontainers und Buildx; seine Wirkung ist hier noch nicht nachgewiesen.
Den Mirror-Patch nicht als unmittelbare Antwort auf diesen Anmeldefehler
übernehmen: Cache-Treffer sind ungewiss, bei Cache-Miss bleibt die Anmeldung
relevant. Für nachgewiesene Unabhängigkeit wäre ein separater
GHCR-Spiegelungsprozess nötig. Bestehende Digest-Pins bleiben unverändert.
Auch die bisher nur über Tags bestimmten Hilfsimages müssen bei einer
GHCR-Lösung inventarisiert und ihre konkreten Versionen und Digests bei
Bibliotheks- oder Action-Updates nachgeführt werden. Manifestlisten und
benötigte Plattformen sind beim Kopieren zu erhalten und die Digest-Gleichheit
ist zu prüfen; andernfalls darf der Spiegel nicht als gleichwertig gelten.
Tag-basierte Referenzen bleiben im beiliegenden Patch tag-basiert.

## Patch und Nachweis vor Anwendung

`docker-hub-ausfall-workflow.diff` ist ein Vorschlag gegen die oben genannte
Basis, keine aktive Workflow-Änderung. Er konfiguriert den Daemon auf den
kurzlebigen GitHub-Runnern vor Containerstarts, ergänzt für beide Buildx-Jobs
den BuildKit-Mirror und berücksichtigt auch den separaten Ceph-Lauf. Der
Daemon-Mirror betrifft den Bootstrap des BuildKit-Containers, die Pulls der
Dev Services, Compose und Testcontainers sowie `docker build`; der
BuildKit-Mirror betrifft die Basisimages der Buildx-Builds. Andere Registries
werden nicht umgeleitet. Der WordPress-Job erhält denselben Daemon-Mirror.
Die Einstellung ist ausschliesslich für frische,
dedizierte GitHub-Runner gedacht, nicht für gemeinsam genutzte Rechner oder
Server. Der Deploy-Workflow ist bewusst nicht enthalten: Ein zusätzlicher
Docker-Neustart dort ist nicht durch einen nachgewiesenen Nutzen gerechtfertigt;
der Deploy bleibt deshalb beim direkten Hub-Bezug.

Der getrennte Patch `golden-synth-workflow.diff` ergänzt einen eigenen CI-Job für
`tools/golden_synth/tests`: Python 3.12, die gepinnten Anforderungen aus
`requirements.txt` und `pytest`; generiert werden ausschliesslich
synthetische Daten in temporären Testverzeichnissen, kein Golden-Lauf mit
echten Belegen. Bei reinen Spec-Änderungen gilt dieselbe Auslassung wie für
andere zusätzliche Testjobs.

Vor einer Übernahme: Beide Patches einzeln und bei gemeinsamer Übernahme
zusammen gegen den dann aktuellen Workflow und andere offene Patches prüfen;
vollständige CI und den Golden-Job ausführen. Auf einem
frischen Test-Runner sowohl einen Cache-Treffer als auch einen Cache-Miss
prüfen, insbesondere BuildKit-Bootstrap, Docker-Build, Dev Services,
Testcontainers und Browser-Tests. Einen Hub-Ausfall nur in einer isolierten
Testumgebung simulieren und nachweisen, welche Images wirklich ohne Hub
verfügbar sind. Für den Logout zusätzlich Pulls per Docker, Testcontainers
und Buildx sowie die anonymen Kontingente und alternative Zugangskonfigurationen
prüfen. Ein Miss oder ein nicht verfügbarer Spiegel bleibt ein
möglicher Fehlschlag; einen erfolgreichen Test nicht als Verfügbarkeitszusage
werten. Dieser Vorschlag führt keinen Deploy aus.

## Offen für Fabian

Option wählen und über die Anwendung des Patches entscheiden.

# Bewertung Quarkus 4 und Cucumber-Hauptversionen

Stand: 01.12.2026, Basis `cae354c6`. **Empfehlung: nach dem Stichtag**, nicht jetzt.
Der Stichtag ist seit Entscheid Fabian vom 11.12.2026 der 18.12.2026 (bisher 01.01.2027).
Der gemeinsame Versuch ist nicht lauffähig; eine Migration
von Serialisierung, Schnittstellen und Tests ist grösser als eine kleine Anpassung.
Auch nach dem Stichtag erst nach vollständiger Prüfung übernehmen.

Die Steering-Datei `tech.md` nennt «Quarkus (aktuelle LTS beim Projektstart)», aber
keine feste Hauptversion. Der [Quarkus-Release-Übersicht](https://quarkus.io/releases/)
zufolge ist 3.40 die empfohlene Produktions-LTS (Community-Support bis 30.09.2027);
4.0 ist keine LTS und wird voraussichtlich bis 27.01.2027 gepflegt. Das spricht
zusätzlich gegen einen kurzfristigen Wechsel.

## Versuch und Befunde

Im eigenen Worktree wurden **gemeinsam** Quarkus Platform im Backend und die BOM
des Drive-Imports von 3.40.1.2 auf 4.0.1, quarkus-cucumber von 1.5.0 auf 2.0.0,
Cucumber messages von 30.1.0 auf 35.0.0 und query von 14.7.0 auf 16.4.0 angehoben.
Zusätzlich wurde Quinoa von 2.9.3 auf 4.0.1 angehoben, weil seine 4.x-Reihe
Quarkus 4 unterstützt. `deploy/infomaniak/sftp/pom.xml` ist ein unabhängiges
Maven-Projekt ohne Quarkus-BOM und war nicht betroffen.

| Prüfung | Ergebnis |
| --- | --- |
| Docker | `docker info` antwortete vor dem Backend-Versuch. Java: 25.0.4. |
| `mvn -f backend/pom.xml verify -Dquarkus.http.test-port=0` | Fehlgeschlagen bei der Hauptcode-Kompilierung: `ObjectMapperCustomizer` entfernt; `HttpServerResponse.close()` an zwei Stellen entfernt. Keine Tests ausgeführt. |
| Kleine API-Anpassungen im Versuch | `JsonMapperBuilderCustomizer` mit Jackson-3-Builder statt `ObjectMapperCustomizer`; für die bisherigen Verbindungsabbrüche `http.connection().close()` statt `http.response().close()`. Die Hauptcode-Kompilierung gelang danach im Spec-Testlauf. Die Auswirkungen zur Laufzeit sind damit nicht belegt. |
| Spec-Prüfungen mit `-Dquarkus.quinoa=false` | Fehlgeschlagen bei der Testkompilierung: `PublicVertrag` findet Jackson-2-`YAMLMapper` nicht mehr; `PanacheKonfigurationVersionsRepositoryTest` übergibt einen Jackson-2-Mapper an den neuen Jackson-3-Builder. Keine Spec-Tests unter Quarkus 4 ausgeführt. |
| `mvn -f tools/drive_import/pom.xml verify` | Mit BOM 4.0.1 erfolgreich: 50 Tests, SpotBugs ohne Befund. Die CLI verwendet weiterhin Jackson 2; dies belegt nicht das Backend. |
| Spec-Prüfungen auf unverändertem Basisstand | Erfolgreich: 77 Tests sowie 14 Tests der zusätzlichen Speicher-Ausführung. |

Der Backend-Code enthält Imports von Jackson-2-Core oder -Databind in 92
Hauptcode- und 100 Testdateien. Nicht alle müssen zwingend geändert werden;
insbesondere die injizierten Mapper, REST-Typen und die konsistente Serialisierung
über beide Jackson-Versionen müssen aber geprüft und migriert werden. Quarkus 4
stellt einen Jackson-3-`JsonMapper` bereit; das ist kein Jackson-2-`ObjectMapper`.
Ein rein syntaktisches Ersetzen der Imports wäre kein sicherer Nachweis für
unveränderte JSON-Verträge und gespeicherte Abbilder.

Nach dem Versuch wurden die experimentellen Versions- und Codeänderungen wieder
zurückgenommen; dieser PR enthält bewusst nur die Bewertung. Der Versuchspatch
ist nicht Teil des PR. Ein grüner Drive-Import ist keine Freigabe des Gesamtupdates.

## Betroffene Bereiche

| Bereich | Migration und Risiko |
| --- | --- |
| Java | Quarkus 4 verlangt mindestens Java 21 und empfiehlt Java 25; die Projektvorgabe Java 25 erfüllt dies. |
| Jackson und REST | Jackson-Core/Databind wechseln von `com.fasterxml.jackson` nach `tools.jackson`, Annotationen bleiben unter `com.fasterxml.jackson.annotation`. Mapper werden per Builder angepasst. Strengere Defaults für nachfolgende Tokens und `null` für primitive Typen können API-Verhalten ändern. REST 4 prüft bei Subressourcen `@Consumes` und `@Produces` strenger; `;` trennt Query-Parameter standardmässig nicht mehr. JSON- und OpenAPI-Verträge müssen getestet werden. |
| Vert.x | Version 5 entfernt `HttpServerResponse.close()`; laut Vert.x gibt es `HttpConnection.close()` bzw. `HttpServerResponse.reset()` mit unterschiedlichen Wirkungen. Der Versuch behielt den Verbindungsabbruch bei; insbesondere HTTP/2 und Stream-Abbrüche brauchen Regressionstests. |
| Hibernate/Panache | Hibernate ORM 8 und Jakarta Persistence 4 verändern APIs, Resultattyp-Prüfung und Flush-Reihenfolge. Das Backend nutzt Panache, native Abfragen, Schema-Mandanten und Sperren; Mandantentrennung, Transaktionen, `SKIP LOCKED` und Schema-Validierung sind gezielt zu prüfen. PostgreSQL 17 erfüllt den neuen Quarkus-Standard ab 16. |
| Liquibase | Das Schema bleibt ausschliesslich über bestehende Liquibase-Changesets verwaltet; keines wurde geändert. Der eigene Mandanten-Migrations- und Sperrpfad muss gegen die neuen Abhängigkeiten geprüft werden. Der Quarkus-Leitfaden ersetzt das veraltete `sql-load-script` durch getrennte Schema- und Dateninitialisierung; mögliche automatische `data.sql`-Ausführung im Testprofil prüfen. Ein konkreter Liquibase-Bruch wurde noch nicht nachgewiesen. |
| OIDC/Keycloak | `OidcTenantConfig`-Konstruktoren und Setter entfallen, stattdessen Builder; alte OIDC-TLS-Schlüssel entfallen zugunsten der TLS Registry. Der Keycloak-Admin-Client der Extension wechselt auf Jackson 3. Anmeldung, Claims, Rechte und eigener Admin-Adapter benötigen Integrationstests; ein konkreter Bruch ist noch nicht nachgewiesen. |
| Quinoa | 2.9.x zielt auf Quarkus 3, 4.x auf Quarkus 4. Im Versuch 4.0.1; Frontend-Build und SPA-Auslieferung konnten noch nicht geprüft werden. |
| Scheduler und Mailer | Scheduler-Aufträge und deren Ausführungskontext müssen nach Vert.x-/Quarkus-Wechsel getestet werden. Entfernte Mailer-Schlüssel wie `quarkus.mailer.ssl` und `quarkus.mailer.trust-all` sind durch `quarkus.mailer.tls` bzw. TLS Registry zu ersetzen; diese beiden Schlüssel stehen nicht in der geprüften `application.properties`. Mailversand und Zeitpläne sind noch nicht getestet. |
| S3 | Amazon Services 4 ist für Quarkus 4; der Dev-Services-Standard wechselt zu Floci. Das Projekt verwendet einen eigenen MinIO-Testdienst und einen synchronen S3-Client. Object Lock, Versionierung, Interceptor und Fehlerpfade müssen erneut gegen MinIO geprüft werden; der Versuch erreichte diese Tests nicht. |
| Cucumber | quarkus-cucumber 2.0.0 bringt Cucumber-JVM 8.1.0; dessen Changelog nennt messages 35.0.0 und query 16.4.0. Jackson ist für mehrere Formatter nun eine explizite Abhängigkeit. Beide Szenarien-Shards und die Berichte müssen ohne abgeschwächte Tests geprüft werden. |

Der Migrationsleitfaden entfernt auch alte Schlüssel wie
`quarkus.hibernate-orm.database.generation` (Ersatz
`quarkus.hibernate-orm.schema-management.strategy`), `quarkus.log.console.json`
(Ersatz `quarkus.log.console.json.enabled`) und `quarkus.package.type`
(Ersatz `quarkus.package.jar.type` bzw. `quarkus.native.enabled`). Die gezielte
Suche nach diesen und den oben genannten Mailer-/OIDC-TLS-Schlüsseln in
Konfigurationsdateien fand keine Verwendung. Weitere Konfigurationsquellen und
Schlüssel sind bei der eigentlichen Migration vollständig gegen den Leitfaden zu prüfen.

## Startzeit und Speicher

**Nicht gemessen:** Der Backend-Versuch scheiterte vor einem Quarkus-Start; es gibt
deshalb weder RSS noch Startzeit für Quarkus 4 und keinen belastbaren Vergleich.
Das aktuelle Plattformbudget von 3040 MiB / 1.7 CPU (API 1024 MiB, Entscheid
Fabian 12.12.2026; zuvor 2400 MiB nach #1202) ist damit nicht nachgewiesen. Die ältere
Bewertung bezog sich auf das damalige Budget von 2048 MiB.
Vor einer Übernahme sind ein vergleichbarer Start unter 3.40 und 4.x, RSS und
Container-Gesamtspeicher einschliesslich aller Dienste sowie ein Lastlauf unter
den geltenden Limits zu messen. Ein lokaler Test-RSS allein belegt das
Plattformbudget nicht.

## Quellen

- [Quarkus 4.0 Release Notes](https://quarkus.io/blog/quarkus-4-0-released/),
  [4.0.1](https://github.com/quarkusio/quarkus/releases/tag/4.0.1),
  [Migrationsleitfaden 4.0](https://github.com/quarkusio/quarkus/wiki/Migration-Guide-4.0)
  und [Release-Übersicht](https://quarkus.io/releases/).
- [Vert.x-5-Migration](https://vertx.io/docs/guides/vertx-5-migration-guide/),
  [Quinoa-Releases](https://github.com/quarkiverse/quarkus-quinoa/releases) und
  [Amazon-Services-4.0-Migration](https://docs.quarkiverse.io/quarkus-amazon-services/dev/migration-guide-3-to-4.html).
- [quarkus-cucumber 2.0.0](https://github.com/quarkiverse/quarkus-cucumber/releases/tag/2.0.0),
  [Cucumber-JVM-Changelog](https://github.com/cucumber/cucumber-jvm/blob/main/CHANGELOG.md)
  und [Cucumber-JVM-8-Migration](https://github.com/cucumber/cucumber-jvm/blob/main/release-notes/v8.0.0.md).

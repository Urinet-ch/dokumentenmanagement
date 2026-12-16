# Änderungen seit dem Deploy für den Wechsel am 17.12.2026

Vergleich: `85b8364d9` bis `fce75eba` (`origin/main`, Stand 16.12.2026). Der offene
PR #757 ist darin **nicht** enthalten.

## Betriebswirksame PRs

| PR | Änderung |
|---|---|
| #1432 | Folgekorrekturen zur Behandlung beendeter Verbindungen und zum Aufräumen der lokalen Deploy-Probe. |
| #1430 | Lokale Restore-Übung mit Quellstufe A oder B; Probe verwendet den aktuellen Stand. |
| #1429 | Jahresexport auch im Privatmandanten mit freigeschalteter Steuerfunktion. |
| #1421 | Lokale Deploy-Probe räumt ihre Ressourcen auch bei Abbruch auf. |
| #1428 | Vorzeitig beendete Verbindungen werden knapp protokolliert. |
| #1424 | Der Prüflauf prüft den Ablageort auch bei unbrauchbarem Manifest. |
| #1422 | Entfernte Werte in KI-Beispielen erscheinen als JSON-`null`. |
| #1416 | SR-B8-03, Vollständigkeitsabgleich des Bestands: mittel, nachgeprüft; Deploy ausstehend. |
| #1417 | Korrekturbeispiele für die KI werden einheitlich aufbereitet. |
| #1411 | Restore-Probe: CPU-Budget je Startphase von 0.2 auf 0.6; Speicherbudget 2048 MiB unverändert. |
| #1414 | Sicherung und Restore-Probe benennen Mandanten ungeeigneter Probe-Ziele. |
| #1408 | Eine laufende SMTP-Anmeldeprüfung wird beim Stoppen abgebrochen. |
| #1406 | Restore-Vorbereitung erhält ein Arbeitsverzeichnis; lokale Übung folgt dem zweistufigen Ablauf. |
| #1400 | MinIO und Mailpit für Entwicklung und lokale Probe aktualisiert; keine Produktions-Images. |
| #1402 | Im ausgelieferten Frontend Inter 5.3.1 → 5.3.2. |

Die übrigen **19 PRs** betreffen ausschliesslich Tests, Testabhängigkeiten, Specs oder Dokumentation;
#1431 prüft den privaten Seed, #1433 den Download im Browser-Rauchtest für beide Mandanten.
Produktions-Compose und Keycloak-Konfiguration sind auf diesem Vergleichsstand unverändert.

## Datenbank und Rückweg

- **Changeset 228** (`228-prueflauf-manifest-ablageort`, je Mandant): erweitert die zulässigen
  Prüflauf-Befundarten. Keine Public-Migration. Rollback stellt die alte Einschränkung wieder her,
  verweigert ihn aber, solange ein Befund der neuen Art existiert.
- **Lokale Probe:** PostgreSQL mit synthetischem Mandanten auf Basis-Changelog aufgebaut, zehn
  Befunde eingefügt und mit Liquibase migriert und zurückgerollt: 278 ms bzw. 234 ms.
  Nach erneuter Migration wurde ein neuer Befund eingefügt; der Rollback wurde wie vorgesehen
  verweigert, alle elf Befunde blieben erhalten. Zeiten sind Einzelmessungen auf kleinem Bestand,
  keine Zusage für den Betrieb.
- **Vorversions-Image:** Aus `85b8364d9` lokal mit
  `mvn -f backend/pom.xml package -DskipTests -Dquarkus.quinoa=false -Dquarkus.http.test-port=18925`
  und `docker build --target archiv` gebaut; das Frontend ist dabei nicht enthalten. Eine isolierte
  PostgreSQL-Testdatenbank wurde gestartet. Der Migrations- und Startversuch war durch eine in dieser
  Sitzung nicht erteilbare Werkzeugfreigabe blockiert. Das Image wurde deshalb weder gegen den aktuellen
  Datenbankstand gestartet noch mit einem gespeicherten neuen Befund geprüft.
- **Empfehlung:** Den Rückweg bis zu dieser Prüfung nicht als freigegeben behandeln. Der alte Code
  prüft vorhandene Changesets als Teilmenge. Ein früherer lokaler Test der kompilierten
  Vorversions-Befundart zeigt, dass die Vorversion einen neuen Befund nicht lesen kann. Keine Befunde
  löschen, um die Rückrollsperre zu umgehen; ein Vorgehen für vorhandene neue Befunde fehlt.

## Variablen und Secrets

Auf `main` sind keine Produktionsvariablen, Secret-Namen oder Standardwerte hinzugekommen oder
geändert. Neu für die **lokale** Restore-Übung ist `ARCHIV_RESTORE_UEBUNG_QUELLSTUFE`:
Standard `A`, alternativ `B`. Die Test-Compose für die zweistufige Übung setzt zusätzlich
`ARCHIV_RESTORE_VORBEREITETES_VERZEICHNIS` und `ARCHIV_RESTORE_QUELLSTUFE=A`.

## Zusätzlich: #757

Der offene Draft stellt die Produktions-Compose auf `ARCHIV_STUFE=B` um, verwendet den
Produktiv-Bucket-Präfix und entfernt die beiden eintägigen Sperrfrist-Obergrenzen; der
Manifest-Sperrmodus bleibt `COMPLIANCE`. Er legt getrennte Daten- und Arbeitsvolumes für den
Leerstart fest und stellt die Restore-Probe auf `ARCHIV_RESTORE_QUELLSTUFE=B`. Das Deploy-Skript
verlangt und prüft `ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE`; kein Standardwert. Keine neuen
Secret-Namen im PR-Vergleich.

## Offen für Fabian

Welches Vorgehen soll bei einem notwendigen Rückweg gelten, wenn bereits neue Prüflauf-Befunde
vorliegen und weder deren Löschung noch ein Lesen durch die Vorversion möglich ist?

Die Freigabe und Voraussetzungen von #757 bleiben vor dem Wechsel zu bestätigen. Die ausstehende
Image-Prüfung ist eine technische Voraussetzung, kein bereits erbrachter Nachweis.

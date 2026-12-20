# Änderungen seit dem Deploy für den Wechsel am 17.12.2026

Vergleich: `85b8364d9` bis `b5c866bb8` (`origin/main`, Stand 16.12.2026). Der offene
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

Die übrigen **20 PRs** betreffen ausschliesslich Tests, Testabhängigkeiten, Specs oder Dokumentation;
#1431 prüft den privaten Seed, #1435 den ganzen Ablauf im privaten Mandanten, #1433 den Download im Browser-Rauchtest für beide Mandanten.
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
- **Vorversions-Image:** Am 16.12.2026 lokal geprüft: Image aus `85b8364d9` gegen eine mit `main`
  (`b5c866bb8`) migrierte Datenbank, Produktions-Compose mit synthetischen Daten, Stufe A, ein Mandant.
  Start, Readiness, Upload, Suche, Anzeige und Download funktionieren, auch mit einem gespeicherten
  Befund der neuen Art. Zusätzliche Changesets stören die alte Version nicht.
- **Einschränkung:** Die alte Version liest Befunde nur, um am Ende eines Prüflaufs die Meldung zu
  versenden (`JdbcPrueflaufRegister`, aufgerufen aus `PrueflaufHandler`). Hat ein noch offener Lauf
  bereits einen Befund `MANIFEST_ABLAGEORT_UNGUELTIG`, entfällt diese Meldung. Der Befund bleibt
  gespeichert. Abgeschlossene Läufe sind nicht betroffen.
- **Lokale Rückwegprüfung:** Die Images zurücksetzen, die Datenbank unverändert lassen; kein
  Liquibase-Rollback von 228 und keine Befunde löschen. Die folgende Prüfung gilt nur für die
  lokale synthetische Übung. Stufe B wurde nicht geprüft; diese Beschreibung erlaubt weder das
  Anhalten noch das Starten der produktiven API. Ein Rückweg auf Stufe B bleibt offen, bis ein
  separat freigegebener Ablauf vorliegt.

  ```sql
  select l.id, l.phase, a.s3_schluessel
  from m_<mandant>.prueflauf l
  join m_<mandant>.prueflauf_abweichung a on a.lauf_id = l.id
  where a.art = 'MANIFEST_ABLAGEORT_UNGUELTIG' and l.phase <> 'ABGESCHLOSSEN';
  ```

  In der lokalen synthetischen Übung kann ohne Treffer das alte Image gestartet werden. Auf Stufe B
  keine Image- oder Dienstaktion aus diesem Abschnitt ausführen. Mit Treffern den Lauf zuerst mit
  der neuen Version beenden; geht das nicht, die Befunde notieren, von Hand melden und den
  Rückweg für Stufe B separat freigeben lassen.
- **Nicht geprüft:** Archivieren und Zeitstempel, semantische Suche, Scan-Eingang, Rollback-Skript des
  Servers, Stufe B und #757. Befunde und offene Läufe wurden per SQL erzeugt; die Abfrage oben ist
  gegen das Schema abgeglichen, aber nicht ausgeführt.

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

- Vorgehen beim Rückweg wie oben bestätigen.
- Freigabe und Voraussetzungen von #757 vor dem Wechsel bestätigen.

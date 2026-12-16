# Änderungen seit dem Deploy für den Wechsel am 17.12.2026

Vergleich: `85b8364d9` bis `2b5b4661` (`origin/main`, Stand 16.12.2026). Der offene
PR #757 ist darin **nicht** enthalten.

## Betriebswirksame PRs

| PR | Änderung |
|---|---|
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

Die übrigen **17 PRs** betreffen ausschliesslich Tests, Testabhängigkeiten, Specs oder Dokumentation.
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
- **Altes Image:** lokal nicht vorhanden und nicht gestartet; ein vollständiger Kompatibilitätsnachweis
  fehlt. Der alte Code prüft vorhandene Changesets als Teilmenge. Ein lokaler Test der kompilierten
  Vorversions-Befundart zeigt jedoch: Die Vorversion kann einen neuen Befund nicht lesen.
  Ein Rückweg darf daher nicht pauschal als kompatibel gelten.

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
Secret-Namen im PR-Vergleich. Das Deploy-Gate prüft noch das frühere Speicherbudget; der Patch
unter `docs/betrieb/speicherbudget-deploy-workflow.diff` ist separat zu übernehmen.

## Offen für Fabian

1. Rückweg entscheiden und mit dem tatsächlichen Vorversions-Image prüfen; insbesondere den
   Umgang mit neuen Prüflauf-Befunden vor einem Rückrollen festlegen. Keine Befunde löschen,
   um die Rückrollsperre zu umgehen.
2. Vor dem Wechsel die Freigabe und Voraussetzungen von #757 sowie die Übernahme des
   Speicherbudget-Patches bestätigen.

# Offene CI-Optimierungen

Stand 11.12.2026. Nachrangige Arbeit: nur angehen, wenn keine geeignete Aufgabe für die Produktivstellung offen ist.
Messbasis: Ein Lauf dauert 18–20 min; nach dem Ausgleich der Startgruppen bestimmt der Job «Backend-Tests» (`mvn verify`,
rund 15 min) die Laufzeit. Gemessen am 11.12.2026 an Läufen von `ci.yml`.

## A. `RealmExportKeycloakTest` beschleunigen
- **Stand:** #1213 ist auf `main`. Die PWA-Tests verwenden getrennte
  TOTP-Testkonten und warten dadurch nicht mehr jeweils auf einen neuen Code.
  Es wurde keine Prüfung entfernt; der Ansatz unterscheidet sich von der
  ursprünglich vorgeschlagenen Wiederverwendung des Realm-Imports.
- **Ausgangslage:** rund 290 s, die mit Abstand längste Testklasse.
- **Ursprüngliche Idee:** Keycloak-Container und Realm-Import innerhalb der Klasse wiederverwenden statt je Test neu aufzubauen.
- **Bedingung:** Keine Prüfung entfernen oder abschwächen, gleiche `@req`-Abdeckung, drei Läufe in Folge grün.
- **Fertig, wenn:** Laufzeit der Klasse vorher/nachher im PR genannt ist.

## B. Job «Backend-Tests» auf zwei Jobs teilen
- **Stand:** Noch nicht angewendet. Der Vorschlag
  [`backend-shards.diff`](ci-optimierung/backend-shards.diff) setzt die
  Aufteilung auf dem dort dokumentierten Basisstand um. Der Selektor und seine
  Tests liegen bereits unter `.github/scripts/`; sie ändern den bestehenden
  CI-Lauf nicht.
- **Ausgangslage:** rund 11 min Tests in 638 Klassen plus Build und SpotBugs in einem Job.
- **Idee:** Tests ohne Startgruppe auf zwei Matrix-Jobs verteilen; SpotBugs und ArchUnit laufen weiterhin genau einmal.
- **Bedingung:** Jede Testklasse läuft genau einmal (Job «Backend-Tests vollständig» entsprechend nachführen).
- **Freigabe:** Ändert `.github/workflows/ci.yml`. Nur als Draft-PR bzw. Diff vorbereiten; Merge erst nach Ja von Fabian.

Weitere Vorschläge und ihre Voraussetzungen stehen in
[workflow-vorschlaege.md](ci-optimierung/workflow-vorschlaege.md).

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
- **Nachweis aus #1213:** Derselbe lokale Maven-Aufruf mass vorher 244,2 s und
  nachher 136,4 s, 131,1 s und 130,5 s; drei Läufe mit jeweils 25 Tests waren
  grün. Das sind Klassenzeiten, keine CI-Jobzeiten.

Zwei vollständige erfolgreiche `main`-CI-Läufe vom 11.12.2026 zum Vergleich:

| Lauf | Stand | Gesamtlauf | Backend-Tests | Backend-Gruppe 1 |
| --- | --- | ---: | ---: | ---: |
| [48830616446](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/48830616446) | vor #1213 | 21 min 52 s | 15 min 20 s | 19 min 1 s |
| [48888951926](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/48888951926) | nach #1213 | 15 min 19 s | 14 min 54 s | 13 min 53 s |

Die CI-Gesamtzeit umfasst Wartezeiten; Jobzeiten enthalten Einrichtung und
weitere Tests. Zwischen den Ständen liegen weitere Änderungen, weshalb die
Differenzen keine isolierte Einsparung durch #1213 belegen. Der `main`-Lauf
direkt zu #1213 ([48836158047](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/48836158047))
war insgesamt fehlgeschlagen und wird nicht als grüner Lauf gezählt.

## B. Job «Backend-Tests» auf zwei Jobs teilen
- **Stand:** Angewendet am 12.12.2026 (Auftrag Fabian, Branch `ci/backend-shards-concurrency`; die Patches
  [`backend-shards.diff`](ci-optimierung/backend-shards.diff) und
  [`main-concurrency.diff`](ci-optimierung/main-concurrency.diff) bleiben als Nachweis). Laufzeit vorher/nachher nach den
  ersten Läufen auf `main` hier nachtragen. Der Selektor und seine
  Tests liegen bereits unter `.github/scripts/`; sie ändern den bestehenden
  CI-Lauf nicht.
- **Ausgangslage:** rund 11 min Tests in 638 Klassen plus Build und SpotBugs in einem Job.
- **Idee:** Tests ohne Startgruppe auf zwei Matrix-Jobs verteilen; SpotBugs und ArchUnit laufen weiterhin genau einmal.
- **Bedingung:** Jede Testklasse läuft genau einmal (Job «Backend-Tests vollständig» entsprechend nachführen).
- **Freigabe:** Ändert `.github/workflows/ci.yml`. Nur als Draft-PR bzw. Diff vorbereiten; Merge erst nach Ja von Fabian.

Weitere Vorschläge und ihre Voraussetzungen stehen in
[workflow-vorschlaege.md](ci-optimierung/workflow-vorschlaege.md).

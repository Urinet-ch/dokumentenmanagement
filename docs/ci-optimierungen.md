# Offene CI-Optimierungen

Stand 14.12.2026. Nachrangige Arbeit: nur angehen, wenn keine geeignete Aufgabe für die Produktivstellung offen ist.
Messbasis: Die Backend-Tests laufen in zwei Shards; Messwerte vom 14.12.2026 stehen unter Abschnitt B.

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
- **Stand:** Die Aufteilung wurde am 12.12.2026 angewendet (Auftrag Fabian, Branch
  `ci/backend-shards-concurrency`); Selektor und Vollständigkeitsprüfung liegen unter
  `.github/scripts/`. Die folgenden Messungen stammen aus den fünf jüngsten erfolgreichen
  `main`-Läufen von `ci.yml`, ausgewertet am 14.12.2026. Zeiten der Gesamtläufe umfassen
  Wartezeit; Jobzeiten messen `startedAt` bis `completedAt`.

| Lauf | Gesamtlauf | Backend-Shard 1 | Backend-Shard 2 | Backend-Tests vollständig |
| --- | ---: | ---: | ---: | ---: |
| [49321366976](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/49321366976) | 21 min 33 s | 13 min 50 s | 11 min 05 s | 16 s |
| [49315048847](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/49315048847) | 6 min 48 s | übersprungen | übersprungen | übersprungen |
| [49308716185](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/49308716185) | 2 min 25 s | übersprungen | übersprungen | übersprungen |
| [49293284817](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/49293284817) | 29 min 19 s | 10 min 07 s | 15 min 33 s | 10 s |
| [49285950226](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/49285950226) | 1 min 51 s | übersprungen | übersprungen | übersprungen |

Die drei übersprungenen Läufe waren reine Spec-Läufe; Backend-Shards, Gruppen und
Vollständigkeitsprüfung liefen nicht. In den zwei vollständigen Läufen waren die
Backend-Gruppen 1–4 (neuester zuerst) 12:58 / 13:54, 14:31 / 10:45,
13:55 / 15:09 und 14:32 / 12:35. Weitere Jobzeiten:

| Job | Lauf 49321366976 | Lauf 49293284817 |
| --- | ---: | ---: |
| Änderungsart | 11 s | 9 s |
| Betriebsverweise und Regressionstest-Zuordnung | 12 s | 7 s |
| Spec-Prüfungen | 8 min 24 s | 2 min 01 s |
| Build | 4 min 23 s | 3 min 50 s |
| WordPress-Plugin | 2 min 35 s | 2 min 46 s |
| Frontend | 1 min 12 s | 1 min 09 s |
| Docker-Images | 56 s | 46 s |
| Browser-Szenarien (spec-01-und-06) | 10 min 21 s | 11 min 20 s |
| Browser-Szenarien (rest) | 15 min 53 s | 10 min 29 s |

Die Maven-Logs weisen Surefire-Zeiten pro Testklasse aus. Die folgenden längsten
Klassen zeigen die Laufzeitstreuung zwischen den zwei vollständigen Läufen
(Run 49321366976 / Run 49293284817):

| Testklasse | Shard | Suite-Zeit |
| --- | ---: | ---: |
| `SteuerMarkierungenSzenarienTest` | 1 | 191.80 s / 56.20 s |
| `OcrMyPdfAdapterTest` | 1 | 81.52 s / 69.27 s |
| `SeitenbildGleichheitTest` | 2 | 60.33 s / 48.14 s |
| `VerarbeitungResilienzTest` | 2 | 58.48 s / 47.86 s |
| `KeycloakBackchannelTest` | 2 | 58.62 s / 43.80 s |
| `KeycloakCliExportTest` | 2 | 50.36 s / 37.08 s |

**Vorschlag für eine ausgeglichenere Aufteilung:** Die mittlere Jobzeit der zwei
Messläufe beträgt 11 min 58.5 s für Shard 1 und 13 min 19 s für Shard 2.
`KeycloakCliExportTest` lief in Shard 2 im Mittel 43.72 s. Der beigefügte Patch
verschiebt nur diese Klasse in Shard 1; daraus ergäben sich rechnerisch mittlere
Jobzeiten von rund 12 min 42 s und 12 min 35 s. Das ist eine Schätzung aus zwei
vollständigen Läufen, keine Nachher-Messung: Die beobachtete Reihenfolge der
Shards wechselte zwischen den Läufen, und die Klassenzeiten streuen deutlich.

- **Unverändert:** Keine Testklasse wird entfernt; die Klasse wird weiterhin genau einmal
  ausgeführt. SpotBugs, Speichertests, ArchUnit und die Prüfung «Backend-Tests vollständig»
  bleiben unverändert; die `@req`-Abdeckung ändert sich nicht.
- **Patch:** [`ci-aufteilung-backend.diff`](betrieb/ci-aufteilung-backend.diff) ist nur
  beigefügt und wurde mit `git apply --check` geprüft. Er wurde nicht angewendet;
  `.github/workflows/` bleibt unverändert.
- **Offen für Fabian:** Freigabe zur Übernahme des Patches
  `docs/betrieb/ci-aufteilung-backend.diff`; sonst nichts.

Weitere Vorschläge und ihre Voraussetzungen stehen in
[workflow-vorschlaege.md](ci-optimierung/workflow-vorschlaege.md).

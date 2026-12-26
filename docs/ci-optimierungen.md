# Offene CI-Optimierungen

Stand 25.12.2026. Nachrangige Arbeit: nur angehen, wenn keine geeignete Aufgabe für die Produktivstellung offen ist.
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

**Historische Schätzung für eine ausgeglichenere Aufteilung:** Die mittlere Jobzeit der zwei
Messläufe betrug 11 min 58.5 s für Shard 1 und 13 min 19 s für Shard 2.
`KeycloakCliExportTest` lief in Shard 2 im Mittel 43.72 s. Der beigefügte Patch
war ein Vorschlag, diese Klasse in Shard 1 zu verschieben. Daraus ergäben sich
rechnerisch mittlere Jobzeiten von rund 12 min 42 s und 12 min 35 s. Die
Schätzung beruht auf zwei vollständigen Läufen, nicht auf einer Nachher-Messung:
Die beobachtete Reihenfolge der Shards wechselte zwischen den Läufen, und die
Klassenzeiten streuen deutlich. Der Patch wurde mit #1393 übernommen und darum
entfernt; der aktuelle Patchbestand steht im [Workflow-Patchinventar](betrieb/workflow-patches.md).

- **Unverändert:** Keine Testklasse wird entfernt; die Klasse wird weiterhin genau einmal
  ausgeführt. SpotBugs, Speichertests, ArchUnit und die Prüfung «Backend-Tests vollständig»
  bleiben unverändert; die `@req`-Abdeckung ändert sich nicht.
- **Status:** Die Aufteilung wurde mit #1393 in die CI übernommen.

## C. Backend-Gruppen ausgleichen, Szenarien-Rest teilen
- **Stand:** Auftrag Fabian 25.12.2026, Branch `ci/backend-gruppen-ausgleich`. Keine Prüfung entfällt, keine
  Zeitgrenze ändert sich; jede Testklasse und jedes Szenario läuft weiter genau einmal (`StartGruppenTest`,
  `SzenarienShardTest`, Job «Backend-Tests vollständig»).
- **Ausgangslage:** Im erfolgreichen `main`-Lauf
  [51818013014](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/51818013014) bestimmten die Jobs
  «Backend-Gruppe» die Laufzeit. `SzenarienRestTest` lief allein 605 s (1557 Testfälle in einem Runner), `start-4`
  hatte 22 Klassen mit zusammen 837 s. Gesamtlauf 18 min 59 s.
- **Änderung:**
  - Die Szenarien von `SzenarienRestTest` teilen sich zwei Runner: `SzenarienRest2Test` (Tag `szenarien-3`,
    `SzenarienShards.SHARD_4`) läuft `@spec-03`, `@spec-09` und `@spec-14`, `SzenarienRestTest` den Rest, auch neue
    Spec-Tags und Szenarien ohne Spec-Tag. Gemessen je rund 282 s Szenariozeit plus rund 41 s Quarkus-Start.
  - Neue fünfte Gruppe `gruppe-5` mit `start-5,szenarien-3`.
  - Startklassen fest neu zugeordnet (Weg a, nachvollziehbar statt automatisch), erste Runde nach Lauf 51818013014:
    `RealmExportKeycloakTest` (166 s) `start-1` → `start-5`, `IntegrationKommandoStartTest` (116 s) und
    `SicherheitsHeaderTest` (39 s) `start-4` → `start-5`, `UeberwachungGrenzeStartTest` (38 s) `start-4` → `start-3`.
    Zweite Runde nach dem Mittel aus diesem und dem PR-Lauf 51829948294, weil `gruppe-3` mit 27 Klassen dort am
    stärksten unter langsameren Quarkus-Starts litt: `TokenKommandoStartTest` (47 s) `start-3` → `start-5`,
    `GoogleAnmeldungSzenarienTest` (41 s) `start-3` → `start-1`, `AblageStufeWorkerStartTest` (11 s)
    `start-4` → `start-5`.
- **Messmethode:** Summe der `time`-Attribute der `TEST-*.xml` aus den Artefakten `surefire-gruppe-N-1`
  (Klassenzeiten inklusive Quarkus-Start). Die Szenariozeit je Spec-Tag stammt aus den Testfällen von
  `SzenarienRestTest`, je Feature-Datei zusammengezählt. Jobzeiten messen `startedAt` bis `completedAt`; sie
  enthalten zusätzlich rund 2,3 bis 3,2 min für Einrichtung, Werkzeug-Image und Kompilieren.

Testzeit = Summe der Klassenzeiten; «berechnet» = Mittel der Läufe vorher und PR-Lauf 1 je Klasse, auf die
endgültige Zuordnung gerechnet. PR-Lauf 1 ist
[51829948294](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/51829948294) (erste Runde der
Zuordnung), PR-Lauf 2 ist [51834532422](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/51834532422)
(endgültige Zuordnung); beide vollständig grün.

| Gruppe | Test vorher | Job vorher | Test PR-Lauf 1 | Job PR-Lauf 1 | Test berechnet | Test PR-Lauf 2 | Job PR-Lauf 2 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| gruppe-1 | 814 s | 16 min 27 s | 570 s | 12 min 01 s | 650 s | 788 s | 16 min 28 s |
| gruppe-2 | 915 s | 18 min 12 s | 694 s | 14 min 51 s | 664 s | 670 s | 14 min 31 s |
| gruppe-3 | 606 s | 12 min 24 s | 800 s | 15 min 57 s | 649 s | 723 s | 14 min 36 s |
| gruppe-4 | 837 s | 17 min 15 s | 697 s | 15 min 13 s | 659 s | 566 s | 18 min 54 s |
| gruppe-5 | – | – | 552 s | 11 min 02 s | 656 s | 830 s | 15 min 56 s |

Befund:
- Die grösste Testzeit einer Gruppe sank von 915 s auf 800 s bzw. 830 s, der längste Gruppen-Job von 18 min 12 s
  auf 15 min 57 s (PR-Lauf 1) bzw. 16 min 28 s (PR-Lauf 2 ohne `gruppe-4`).
- `gruppe-4` verlor in PR-Lauf 2 rund 8 min, weil Maven Central mit HTTP 429 antwortete (`prefixes.txt`, Wiederholung
  im Minutentakt); die Tests selbst brauchten nur 566 s. Gesamtlauf darum 19 min 20 s (vorher 18 min 59 s).
- In PR-Lauf 1 warteten mehrere Jobs bis 15 min auf freie Runner; der Gesamtlauf von 33 min 50 s misst vor allem diese
  Wartezeit.
- Die Klassenzeiten streuen zwischen den Läufen um 20 bis 40 % (`SzenarienRest2Test` 277 s und 384 s,
  `IntegrationKommandoStartTest` 101 s und 148 s). Eine feste Zuordnung gleicht den Mittelwert aus, nicht die Streuung
  eines einzelnen Laufs.
- Das Ziel von 12 bis 13 min Gesamtlauf ist damit nicht erreicht. Bei rund 53 bis 60 min Testzeit für alle Gruppen
  bleibt jede der fünf Gruppen bei 11 bis 14 min Testzeit plus 2 bis 3 min Einrichtung. Kürzer ginge es nur mit weiteren
  Gruppen (mehr gleichzeitige Runner, mehr Wartezeit) oder mit schnelleren Klassen, etwa weniger eigenen
  Quarkus-Starts. Ein stabiler Maven-Cache würde die 429-Ausfälle vermeiden.

Offene Vorschläge stehen im [Workflow-Patchinventar](betrieb/workflow-patches.md).

## D. Weniger eigene Quarkus-Starts
- **Stand:** Auftrag Fabian 25.12.2026, Branch `claude/ci-testprofile`. Keine Prüfung entfällt, kein Test wird
  deaktiviert; jede Klasse läuft weiter genau einmal (`StartGruppenTest`, Job «Backend-Tests vollständig»).
- **Messbasis:** erfolgreicher `main`-Lauf
  [51843374228](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/51843374228), Artefakte
  `surefire-gruppe-N-1`. Gruppen-Jobs 767 s bis 861 s (`gruppe-3` am längsten), Testzeit je Gruppe
  `gruppe-1` 616 s, `gruppe-2` 598 s, `gruppe-3` 704 s, `gruppe-4` 591 s, `gruppe-5` 719 s.
- **Was ein Start kostet:** Klassenzeit minus Summe der Testfallzeiten. Bei 41 Klassen startete Quarkus dabei neue
  Postgres- und Keycloak-Container (Dev Services), Median 29,7 s. Ohne neue Container (gleiches Profil, nur die
  Testressource wechselt) waren es 3,6 s bis 4,7 s. Teuer ist also nicht der Quarkus-Start (`started in` meist 3 bis
  4 s), sondern der Neustart der Dev-Services-Container bei jedem Profilwechsel. Zusammen gut 1250 s der rund 3230 s
  Testzeit aller fünf Gruppen sind solcher Start-Aufwand.

**Inventar** (eigener Start nach der Definition von `StartGruppenTest`; ein Start = eigene Kombination aus Profil und
nicht globalen Testressourcen je Job, jede `@QuarkusMainTest`-Klasse zählt einzeln):

| Job | Klassen vorher | Starts vorher | Klassen nachher | Starts nachher |
| --- | ---: | ---: | ---: | ---: |
| `start-1` | 12 | 11 | 12 | 11 |
| `start-2` | 11 | 11 | 11 | 11 |
| `start-3` | 25 | 23 | 24 | 22 |
| `start-4` | 18 | 18 | 20 | 17 |
| `start-5` | 5 | 5 | 4 | 4 |
| `szenarien-1` bis `-3` | 3 | 3 | 3 | 3 |
| Summe Gruppen | 74 | 71 | 74 | 68 |

Dazu kommen in den Shards «Backend-Tests» der Standardstart je Shard und vier Klassen mit
`@QuarkusTestResource(restrictToAnnotatedClass = true)` ohne Profil (`VerarbeitenHandlerTest`,
`VerarbeitungResilienzTest`, `SteuerMarkierungenSzenarienTest`, `LokaleSzenarienIT`), je ein eigener Start. 25 der 71
Gruppen-Starts sind `@QuarkusMainTest`-Klassen, davon 13 Startfehler-Proben mit je eigenem Profil (ein falscher Wert,
`exitCode = 3`).

**Umgesetzt** (−3 Starts):
- `SicherheitsHeaderTest` `start-5` → `start-4`: verwendet schon `VerwaltungCacheHttpTest.Isoliert` und teilt den Start
  wieder mit `VerwaltungCacheHttpTest` (vor der Umverteilung in Abschnitt C lief das so). Ersparnis rund 30 s.
- `MigrationBeimStartTest` `start-2` → `start-4` und auf `MandantEigentuemerTest.ProdRollen`: Die beiden Profile waren
  gleich bis auf den Start-Mandanten der Testkonfiguration. `ProdRollen` setzt den Wert jetzt mit; `MandantEigentuemerTest` arbeitet
  nur mit eigenen Mandanten-Codes und Schemas (`probe-*`, `m_probe_*` ausser `m_probe_start`). Ersparnis rund 30 s.
- `AuftragSchemaNachFehlerTest` erhält die Testressource `WerkzeugImageTestRessource` (`MATCHING_RESOURCES`) wie
  `DateiMandantenwechselTest` mit demselben Profil; beide teilen den Start. Die Tests der Klasse verwenden den
  Werkzeug-Dienst nicht (`TestHandler`, Embedding-Aufträge); `archiv.worker.parallel=1` setzen Profil und Ressource
  gleich. Ersparnis rund 5 s (der Neustart dort war schon ohne neue Container).
- Ausgleich: `GeschaeftsjahrStartfehlerTest` (37 s) `start-3` → `start-2`.

Rechnerische Testzeit nachher (Lauf 51843374228 auf die neue Zuordnung umgelegt, ohne Streuung): `gruppe-1` 616 s,
`gruppe-2` rund 601 s, `gruppe-3` rund 667 s, `gruppe-4` rund 589 s, `gruppe-5` rund 686 s. Die längste Gruppe sinkt
damit um rund 35 s; die Streuung zwischen Läufen (20 bis 40 %, Abschnitt C) ist grösser als dieser Effekt.

**Startfehler-Proben ohne Dev Services (PR #1745):** Von neun Profilen, die vorher PostgreSQL und Keycloak starteten,
schalten acht Datenbank-, Keycloak- und Compose-Dev-Services ab. ORM und Liquibase bleiben aus; eine nicht erreichbare
Platzhalter-URL verhindert versehentliche Datenbankverbindungen. Die Assertions prüfen die konkrete Ursache des
Startfehlers, nicht nur Exit-Code 3. `MandantKommandoStartfehlerTest` behält PostgreSQL, weil der falsche
Eigentümer-Zugang die Datenbankauthentisierung prüft; Keycloak und Compose sind dort abgeschaltet, und die Prüfung des
Authentisierungsfehlers bleibt grün. Damit startet keine der neun Proben mehr Keycloak. `SecretEigentuemerFehltTest`
behält PostgreSQL, weil es nachweist, dass Liquibase vor der Prüfung keine Tabellen angelegt hat. Drei weitere Proben
verwenden bereits `prod` ohne Dev Services. Die Startgruppen-Tags bleiben unverändert; `StartGruppenTest` ist grün.

Im erfolgreichen `main`-Lauf
[51843374228](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/51843374228) brauchten die neun
geänderten Klassen zusammen 331,527 s CI-Testzeit. Im grünen PR-Lauf
[51863210088](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/51863210088) waren es 94,794 s:
236,733 s bzw. 71,4 % weniger. Die Zeit je Klasse stammt aus dem `time`-Attribut der Surefire-Berichte.

| Testklasse | Vorher | Nachher |
| --- | ---: | ---: |
| `SicherungFristNegativStartTest` | 38,318 s | 10,706 s |
| `SicherungFristNullStartTest` | 33,415 s | 10,570 s |
| `UeberwachungGrenzeStartTest` | 38,639 s | 9,687 s |
| `WartezeitNegativStartTest` | 36,768 s | 9,508 s |
| `KeinPlatzStartTest` | 35,588 s | 10,133 s |
| `StepUpUngueltigStartTest` | 37,438 s | 11,195 s |
| `UploadImportGrenzeNullStartTest` | 37,523 s | 10,872 s |
| `GeschaeftsjahrStartfehlerTest` | 36,734 s | 9,888 s |
| `MandantKommandoStartfehlerTest` | 37,104 s | 12,235 s |

**Offen im Auftrag ci-testprofile** (Stand 25.12.2026):
1. **Dev-Services-Container über Profilwechsel behalten (Auftrag «ci-container», 26.12.2026): nicht umgesetzt.**
   Die offizielle [Quarkus-Dokumentation zu Datenbank-Dev-Services](https://quarkus.io/guides/databases-dev-services#reuse)
   sagt: Innerhalb eines Testlaufs werden Container nur bei unveränderter Dev-Services-Konfiguration wiederverwendet;
   ändert sie sich, startet Quarkus die Datenbank-Dev-Services neu. Testcontainers-Wiederverwendung über Testläufe
   hinweg muss zusätzlich in einer Testcontainers-Konfigurationsdatei eingeschaltet werden und übernimmt ausdrücklich
   den internen Datenbankzustand. `quarkus.datasource.devservices.reuse` schafft keine getrennte Datenbank oder
   Schema je Profil und setzt diese Testcontainers-Freigabe nicht selbst.

   Bei Keycloak sucht Dev Services gemäss der
   [OIDC-Dev-Services-Dokumentation](https://quarkus.io/guides/security-openid-connect-dev-services#dev-services-for-keycloak)
   einen laufenden Container mit passendem `service-name`; das ist kein Zurücksetzen des Realm-Zustands bei einem
   Profilwechsel. Ein gemeinsamer Container mit mehreren unabhängigen Profilen bräuchte deshalb zusätzlich eine
   getrennte Datenbank und einen getrennten Realm je Profil sowie eine verlässliche Provisionierung und Bereinigung.
   Dafür gibt es in der bestehenden Testkonfiguration keinen solchen Lebenszyklus; eine Änderung allein an
   `application.properties` würde die vorhandene Isolation nicht belegen. Der Wechsel auf feste Datenbanknamen oder
   einen gemeinsamen Realm wäre keine verhaltensneutrale Alternative.

   **Ergebnis:** Kein Container-Reuse-Schalter wurde gesetzt und kein Test geändert, weil damit entweder keine
   Wiederverwendung über die beobachteten Profilstarts zugesichert ist oder Datenzustand zwischen Profilen geteilt
   würde. Für eine sichere Umsetzung wäre ein eigener, profilbewusster Testressourcen-Lebenszyklus mit Datenbank- und
   Realm-Provisionierung nötig; das ist ausserhalb eines nachweislich verhaltensneutralen Konfigurationswechsels.
   Daher gab es im Analyse-PR ci-testprofile keine Nachher-Startzeiten je Gruppe; die oben aufgeführte Tabelle blieb die
   gültige Messbasis. Ein Lauf dieses Analyse-PRs konnte diese Nachher-Messung nicht ersetzen, da dort keine Tests
   geändert wurden.
2. **`KeycloakVerwaltungSpikeTest.DevService` ist ein leeres Profil.** Es erzwingt nur einen eigenen Start (mit
   frischem Keycloak). Ohne Profil liefe die Klasse im Standardstart der Shards; ob sie dort mit dem geteilten Keycloak
   anderer Tests stabil bleibt, war zu diesem Stand nicht geprüft.
3. **`@QuarkusTestResource(restrictToAnnotatedClass = true)`** erzwingt je Klasse einen Neustart, auch bei gleichen
   Ressourcen. `VerarbeitenHandlerTest`, `VerarbeitungResilienzTest` und `LokaleSzenarienIT` haben dieselbe Ressource;
   mit `@WithTestResource(scope = MATCHING_RESOURCES)` teilten sie einen Start. `StartGruppenTest` erkennt die alte
   Annotation nicht als eigenen Start; nach der Umstellung bräuchten die Klassen eine Startgruppe, was die Aufteilung
   zwischen Shards und Gruppen verschiebt. Auch dieser Punkt wurde im Nachtrag umgesetzt.
4. **Weitere Profile vereinen** nur nach Lesen beider Tests: `LangChain4jKiAdapterAusgabegrenzeTest` und
   `LangChain4jKiAdapterWissenTimeoutTest` (beide `start-4`; die Zeitgrenze `PT1S` gälte dann auch für die
   Ausgabegrenze, Flake-Risiko), sowie die Profile mit nur einem zufälligen Datenbanknamen (`OkfExportDatenTest`,
   `MandantBerichtSzenarienTest`, `VerwaltungCacheHttpTest.Isoliert`), die dann eine Datenbank teilten.

**Nachtrag Auftrag ci-startgruppen (26.12.2026):** `StartGruppenTest` erkennt nun auch
`@QuarkusTestResource(restrictToAnnotatedClass = true)` als eigenen Start; ein Regressionstest stellt sicher, dass eine
klassenbeschränkte Ressource als eigener Start zählt und eine globale nicht. `VerarbeitenHandlerTest`,
`VerarbeitungResilienzTest` und `LokaleSzenarienIT` verwenden dieselbe Werkzeug-Ressource und das Standardprofil.
Ihre alte Klassenisolation wurde durch `@WithTestResource(scope = MATCHING_RESOURCES)` ersetzt; alle drei laufen in
`start-4` und teilen dort einen Start. `SteuerMarkierungenSzenarienTest` behält die Klassenisolation, da es zusätzlich
`TsaTestRessource` verwendet; es läuft neu in `start-2`. Damit fallen in den Backend-Shards die vier zusätzlichen
klassenspezifischen Starts weg; die Standardstarts je Shard bleiben unverändert. Im Job `start-2` ersetzt die
Steuer-Klasse den Start von `KeycloakVerwaltungSpikeTest`, dessen leeres Profil und Startgruppen-Tag entfallen; der
Keycloak-Test läuft im Standardstart des Shards. `MandantEigentuemerTest.ProdRollen` verwendet neu `Map.ofEntries`.

Die folgende Startbilanz zählt Klassen und Startkonfigurationen, nicht gemessene Laufzeiten:

| Job | Klassen vorher | Starts vorher | Klassen nachher | Starts nachher |
| --- | ---: | ---: | ---: | ---: |
| `start-1` | 12 | 11 | 12 | 11 |
| `start-2` | 11 | 11 | 11 | 11 |
| `start-3` | 24 | 22 | 24 | 22 |
| `start-4` | 20 | 17 | 23 | 18 |
| `start-5` | 4 | 4 | 4 | 4 |
| `szenarien-1` bis `-3` | 3 | 3 | 3 | 3 |
| Summe Gruppen | 74 | 68 | 77 | 69 |

Damit sinkt die Zahl der zusätzlichen Starts über Gruppen und Shards zusammen um drei: Die vier isolierten Shard-Starts
werden zu einem gemeinsamen Start in `start-4` und einem isolierten Start in `start-2`; zugleich entfällt der eigene
Keycloak-Profilstart.

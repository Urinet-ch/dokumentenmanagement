# Offene CI-Optimierungen

Stand 29.12.2026. Nachrangige Arbeit: nur angehen, wenn keine geeignete Aufgabe für die Produktivstellung offen ist.
Die Messwerte in den Abschnitten B bis E sind historische Momentaufnahmen; der spätere Gruppenausgleich steht in E.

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

**Damals offen im Auftrag ci-testprofile** (Stand 25.12.2026; Umsetzungen stehen im Nachtrag und in E):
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

## E. Messung nach #1819 und langsame Klassen

**Stand 27.12.2026, Abfrage rund 22:00 CET.** #1819 wurde um 20:00 CET gemergt. Bis zur Abfrage waren danach 11
vollständig grüne `ci.yml`-Läufe verfügbar, nicht 15; vier davon waren Spec-Läufe, bei denen Backend- und andere
Build-Jobs absichtlich übersprungen wurden. Gemäss Auftrag wurde nicht auf weitere Läufe anderer PRs gewartet. Die
Zeitstatistik verwendet nur erfolgreiche Jobs; `N` ist die Zahl der Läufe, in denen der Job tatsächlich lief. Der
Job-Wartewert ist `created_at` bis `started_at`, die Laufzeit `started_at` bis `completed_at`; Wartezeit umfasst auch
Voraussetzungen des Jobs und ist nicht gleich der reinen Runner-Warteschlange.

Die 11 erfolgreichen Läufe (neuester zuerst) waren: [52166726338](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52166726338),
[52164275849](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52164275849),
[52163279924](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52163279924),
[52163113739](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52163113739),
[52162184467](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52162184467),
[52160747434](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52160747434),
[52160710962](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52160710962),
[52159562659](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52159562659),
[52158928367](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52158928367),
[52158257408](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52158257408) und
[52156416607](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52156416607). Vor #1819 liegende
Läufe sind ausgeschlossen.

| Job | N | Wartezeit Median / Maximum | Laufzeit Median / Maximum |
| --- | ---: | ---: | ---: |
| Änderungsart (nur Spec?) | 10 | 10:16 / 19:47 | 0:08 / 0:12 |
| Betriebsverweise und Regressionstest-Zuordnung | 11 | 8:59 / 20:48 | 0:41 / 0:49 |
| Spec-Prüfungen (nur Spec) | 10 | 10:14 / 32:14 | 2:05 / 2:25 |
| Build (Quinoa, OpenAPI, Liquibase, Drive-Import) | 7 | 11:12 / 18:30 | 3:31 / 4:14 |
| Golden-Synthesizer (pytest) | 7 | 8:59 / 18:35 | 2:09 / 2:35 |
| Backend-Tests (Shard 1) | 7 | 7:45 / 20:03 | 12:01 / 16:39 |
| Backend-Tests (Shard 2) | 7 | 8:23 / 19:16 | 10:01 / 11:15 |
| Backend-Gruppe (gruppe-1) | 7 | 22:07 / 27:48 | 16:50 / 21:05 |
| Backend-Gruppe (gruppe-2) | 7 | 22:10 / 30:41 | 12:39 / 14:54 |
| Backend-Gruppe (gruppe-3) | 7 | 23:00 / 28:51 | 14:21 / 14:50 |
| Backend-Gruppe (gruppe-4) | 7 | 14:21 / 31:37 | 19:07 / 20:14 |
| Backend-Gruppe (gruppe-5) | 7 | 19:23 / 28:39 | 11:36 / 15:16 |
| Backend-Tests vollständig (jede Klasse genau einmal) | 7 | 2:57 / 10:27 | 0:09 / 0:15 |
| Frontend (ng test) | 7 | 7:47 / 20:32 | 1:11 / 2:12 |
| Browser-Szenarien (rest) | 7 | 14:04 / 24:48 | 11:02 / 13:10 |
| Browser-Szenarien (spec-01-und-06) | 7 | 13:54 / 20:40 | 12:06 / 13:44 |
| WordPress-Plugin (PHP 8.2) | 7 | 13:07 / 25:57 | 2:36 / 3:19 |
| Docker-Images (nur bauen) | 7 | 21:03 / 26:11 | 0:56 / 1:10 |

### Langsamste Testklassen

Quelle: Surefire-Berichte und Logs des vollständig grünen Laufs
[52163279924](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52163279924). Angegeben sind die
Klassenzeit aus `testsuite.time`, die Summe der `testcase.time` und deren Differenz. Die Differenz ist ein Näherungswert
für Quarkus-/Testressourcen-Aufbau und Klassen-Setup, nicht reine Quarkus-Laufzeit. Bei `@QuarkusMainTest` liegt der
Prozessstart innerhalb der Testfallzeit und erscheint daher nicht in der Differenz. Gruppen mit weniger als 25
ausgeführten Klassen führen alle tatsächlich ausgeführten Klassen auf; übersprungene leere Berichte sind ausgelassen.

| Job | Rang | Testklasse | Klasse | Testfälle | Aufbau/Start (Anteil) |
| --- | ---: | --- | ---: | ---: | ---: |
| gruppe-1 | 1 | `SzenarienTest` | 327.92 s | 295.69 s | 32.23 s (10%) |
| gruppe-1 | 2 | `integration.WebseitenDateiMessfallTest` | 78.39 s | 48.89 s | 29.50 s (38%) |
| gruppe-1 | 3 | `sicherheit.LeseStreamZeitlimitSzenarienTest` | 51.46 s | 21.10 s | 30.37 s (59%) |
| gruppe-1 | 4 | `GoogleAnmeldungSzenarienTest` | 42.35 s | 6.68 s | 35.67 s (84%) |
| gruppe-1 | 5 | `dokument.adapter.in.rest.UploadKontingentRouteTest` | 38.19 s | 8.48 s | 29.70 s (78%) |
| gruppe-1 | 6 | `gemeinsam.BereitschaftOhneDatenbankTest` | 33.57 s | 2.49 s | 31.08 s (93%) |
| gruppe-1 | 7 | `dokument.adapter.in.rest.UploadPlatzVerbindungTest` | 32.86 s | 3.19 s | 29.67 s (90%) |
| gruppe-1 | 8 | `mandant.MandantPraefixTest` | 32.07 s | 1.80 s | 30.28 s (94%) |
| gruppe-1 | 9 | `dokument.adapter.in.rest.WebseitenUploadKontingentTest` | 31.16 s | 2.16 s | 28.99 s (93%) |
| gruppe-1 | 10 | `dokument.adapter.in.rest.UploadPlatzHttpTest` | 30.71 s | 1.86 s | 28.85 s (94%) |
| gruppe-1 | 11 | `steuer.SteuerkategorienIntegrationTest` | 28.29 s | 0.05 s | 28.23 s (100%) |
| gruppe-1 | 12 | `gemeinsam.BereitschaftOhneDatasourceTest` | 26.36 s | 0.25 s | 26.11 s (99%) |
| gruppe-1 | 13 | `ablage.AblageStufeApiStartTest` | 10.88 s | 10.88 s | 0.00 s (0%) |
| gruppe-1 | 14 | `gemeinsam.SecretDateienTest` | 4.83 s | 0.78 s | 4.05 s (84%) |
| gruppe-1 | 15 | `verarbeitung.adapter.in.start.SmtpPasswortStartTest` | 0.01 s | 0.01 s | 0.00 s (0%) |
| gruppe-2 | 1 | `SzenarienRestTest` | 345.99 s | 304.02 s | 41.97 s (12%) |
| gruppe-2 | 2 | `protokoll.ManifestWiederherstellungTest` | 56.32 s | 21.75 s | 34.57 s (61%) |
| gruppe-2 | 3 | `steuer.SteuerMarkierungenSzenarienTest` | 55.02 s | 23.01 s | 32.01 s (58%) |
| gruppe-2 | 4 | `sicherheit.ApiTokenUeberlastTest` | 38.35 s | 3.12 s | 35.23 s (92%) |
| gruppe-2 | 5 | `sicherheit.adapter.in.rest.QuellAdresseHttpTest` | 37.67 s | 3.05 s | 34.62 s (92%) |
| gruppe-2 | 6 | `mandant.adapter.in.kommando.UrinetSeedBereitschaftTest` | 37.47 s | 2.22 s | 35.25 s (94%) |
| gruppe-2 | 7 | `gemeinsam.adapter.in.rest.AnfragelimitHttpTest` | 36.94 s | 0.42 s | 36.52 s (99%) |
| gruppe-2 | 8 | `ablage.AblageStufePAdminStartTest` | 14.79 s | 14.79 s | 0.00 s (0%) |
| gruppe-2 | 9 | `dokument.GeschaeftsjahrStartfehlerTest` | 12.93 s | 12.92 s | 0.00 s (0%) |
| gruppe-2 | 10 | `ablage.AblageStufePApiStartTest` | 12.58 s | 12.58 s | 0.00 s (0%) |
| gruppe-2 | 11 | `gemeinsam.SecretDateiFehltTest` | 12.44 s | 12.44 s | 0.00 s (0%) |
| gruppe-3 | 1 | `mandant.MandantComposeKommandoTest` | 61.88 s | 61.88 s | 0.00 s (0%) |
| gruppe-3 | 2 | `protokoll.ManifestKommandoOhneDatenbankTest` | 55.34 s | 55.33 s | 0.00 s (0%) |
| gruppe-3 | 3 | `MandantenIsolationSammelpostfachTest` | 54.42 s | 11.81 s | 42.61 s (78%) |
| gruppe-3 | 4 | `verarbeitung.VerarbeitenOhneKiHandlerTest` | 46.11 s | 9.70 s | 36.41 s (79%) |
| gruppe-3 | 5 | `mandant.MandantBerichtSzenarienTest` | 43.11 s | 5.60 s | 37.51 s (87%) |
| gruppe-3 | 6 | `sicherheit.BetreiberMandantHttpTest` | 42.25 s | 4.87 s | 37.38 s (88%) |
| gruppe-3 | 7 | `gemeinsam.adapter.in.kennzahlen.LastHistogrammeHttpTest` | 40.77 s | 3.39 s | 37.38 s (92%) |
| gruppe-3 | 8 | `gemeinsam.OidcJwksBereitschaftTest` | 38.66 s | 0.64 s | 38.03 s (98%) |
| gruppe-3 | 9 | `gemeinsam.OidcBereitschaftTest` | 38.48 s | 1.09 s | 37.38 s (97%) |
| gruppe-3 | 10 | `mandant.MigrationKommandoStartTest` | 37.78 s | 37.78 s | 0.00 s (0%) |
| gruppe-3 | 11 | `mandant.MigrationWorkerTest` | 35.02 s | 0.05 s | 34.97 s (100%) |
| gruppe-3 | 12 | `mandant.MandantKommandoStartfehlerTest` | 17.32 s | 17.32 s | 0.00 s (0%) |
| gruppe-3 | 13 | `ArchivMainSicherungsregisterAbgleichStartTest` | 15.91 s | 15.91 s | 0.00 s (0%) |
| gruppe-3 | 14 | `sicherheit.adapter.in.start.SecretEigentuemerFehltTest` | 14.70 s | 14.70 s | 0.00 s (0%) |
| gruppe-3 | 15 | `ablage.AblageStufePWorkerStartTest` | 13.83 s | 13.83 s | 0.00 s (0%) |
| gruppe-3 | 16 | `benutzer.StepUpUngueltigStartTest` | 13.74 s | 13.74 s | 0.00 s (0%) |
| gruppe-3 | 17 | `verarbeitung.SicherungFristNegativStartTest` | 13.71 s | 13.70 s | 0.00 s (0%) |
| gruppe-3 | 18 | `dokument.UploadImportGrenzeNullStartTest` | 13.43 s | 13.43 s | 0.00 s (0%) |
| gruppe-3 | 19 | `gemeinsam.PortAuswahlStartTest` | 13.28 s | 13.28 s | 0.00 s (0%) |
| gruppe-3 | 20 | `verarbeitung.UeberwachungGrenzeStartTest` | 13.11 s | 13.10 s | 0.00 s (0%) |
| gruppe-3 | 21 | `sicherheit.KeinPlatzStartTest` | 12.62 s | 12.62 s | 0.00 s (0%) |
| gruppe-3 | 22 | `sicherheit.WartezeitNegativStartTest` | 11.59 s | 11.59 s | 0.00 s (0%) |
| gruppe-4 | 1 | `verarbeitung.VerarbeitenHandlerTest` | 103.92 s | 65.03 s | 38.89 s (37%) |
| gruppe-4 | 2 | `mandant.MandantKommandoTest` | 96.73 s | 96.71 s | 0.02 s (0%) |
| gruppe-4 | 3 | `mandant.MandantEigentuemerTest` | 75.46 s | 34.58 s | 40.88 s (54%) |
| gruppe-4 | 4 | `verarbeitung.VerarbeitenZeitgrenzeTest` | 63.90 s | 24.54 s | 39.36 s (62%) |
| gruppe-4 | 5 | `ki.SteuerNachlaufIsolationTest` | 51.64 s | 12.67 s | 38.97 s (75%) |
| gruppe-4 | 6 | `gemeinsam.OidcFalschKonfiguriertTest` | 49.37 s | 0.38 s | 48.99 s (99%) |
| gruppe-4 | 7 | `benutzer.adapter.in.rest.SicherheitsHeaderTest` | 48.08 s | 6.38 s | 41.69 s (87%) |
| gruppe-4 | 8 | `wissen.adapter.out.okf.OkfExportDatenTest` | 46.45 s | 7.97 s | 38.48 s (83%) |
| gruppe-4 | 9 | `verarbeitung.SicherungUeberwachungSzenarienTest` | 45.59 s | 6.23 s | 39.36 s (86%) |
| gruppe-4 | 10 | `mandant.JobsVorMigrationTest` | 44.55 s | 1.69 s | 42.85 s (96%) |
| gruppe-4 | 11 | `verarbeitung.AuftragSchemaNachFehlerTest` | 43.67 s | 3.96 s | 39.70 s (91%) |
| gruppe-4 | 12 | `sicherheit.adapter.out.persistence.DatenschluesselWechselTest` | 42.78 s | 0.36 s | 42.43 s (99%) |
| gruppe-4 | 13 | `kontakt.SperrkonfliktAbbildungTest` | 42.72 s | 4.45 s | 38.27 s (90%) |
| gruppe-4 | 14 | `ki.adapter.out.langchain4j.LangChain4jKiAdapterWissenTimeoutTest` | 39.78 s | 2.53 s | 37.25 s (94%) |
| gruppe-4 | 15 | `ki.adapter.out.langchain4j.LangChain4jKiAdapterAusgabegrenzeTest` | 38.54 s | 0.49 s | 38.05 s (99%) |
| gruppe-4 | 16 | `gemeinsam.OidcNichtErreichbarTest` | 38.24 s | 0.56 s | 37.68 s (99%) |
| gruppe-4 | 17 | `verarbeitung.SicherungFristNullStartTest` | 16.63 s | 16.63 s | 0.00 s (0%) |
| gruppe-4 | 18 | `ablage.BypassVerbotStartTest` | 15.62 s | 15.62 s | 0.00 s (0%) |
| gruppe-4 | 19 | `verarbeitung.VerarbeitungResilienzTest` | 7.43 s | 7.41 s | 0.02 s (0%) |
| gruppe-4 | 20 | `benutzer.adapter.in.rest.VerwaltungCacheHttpTest` | 6.67 s | 6.63 s | 0.05 s (1%) |
| gruppe-4 | 21 | `verarbeitung.DateiMandantenwechselTest` | 4.95 s | 4.95 s | 0.00 s (0%) |
| gruppe-4 | 22 | `mandant.MigrationBeimStartTest` | 0.01 s | 0.00 s | 0.00 s (0%) |
| gruppe-5 | 1 | `SzenarienRest2Test` | 285.63 s | 256.10 s | 29.53 s (10%) |
| gruppe-5 | 2 | `sicherheit.RealmExportKeycloakTest` | 154.00 s | 122.01 s | 31.99 s (21%) |
| gruppe-5 | 3 | `integration.adapter.in.kommando.IntegrationKommandoStartTest` | 95.58 s | 95.58 s | 0.00 s (0%) |
| gruppe-5 | 4 | `sicherheit.TokenKommandoStartTest` | 42.67 s | 42.67 s | 0.00 s (0%) |
| gruppe-5 | 5 | `ablage.AblageStufeWorkerStartTest` | 10.33 s | 10.33 s | 0.00 s (0%) |
| Shard 1 | 1 | `verarbeitung.adapter.out.ocr.OcrMyPdfAdapterTest` | 72.43 s | 71.69 s | 0.74 s (1%) |
| Shard 1 | 2 | `sicherheit.KeycloakCliExportTest` | 36.49 s | 36.48 s | 0.00 s (0%) |
| Shard 1 | 3 | `verarbeitung.adapter.out.ocr.OcrMyPdfAdapterRenderTest` | 35.02 s | 35.02 s | 0.00 s (0%) |
| Shard 1 | 4 | `ki.application.chat.ChatBewertungAuswertungKnapperHeapTest` | 32.80 s | 32.80 s | 0.00 s (0%) |
| Shard 1 | 5 | `ablage.S3ExportTest` | 27.64 s | 0.99 s | 26.64 s (96%) |
| Shard 1 | 6 | `verarbeitung.AuftragArbeiterTest` | 24.83 s | 24.82 s | 0.02 s (0%) |
| Shard 1 | 7 | `stapel.application.StapelDokumentErzeugerTest` | 22.98 s | 22.97 s | 0.00 s (0%) |
| Shard 1 | 8 | `integration.FehlerInjektionTest` | 16.28 s | 16.20 s | 0.09 s (1%) |
| Shard 1 | 9 | `konfiguration.MandantenIsolationTest` | 15.47 s | 15.45 s | 0.02 s (0%) |
| Shard 1 | 10 | `konfiguration.adapter.out.persistence.KonfigurationMigrationTest` | 14.81 s | 14.80 s | 0.01 s (0%) |
| Shard 1 | 11 | `gemeinsam.NurSpecTest` | 8.37 s | 8.36 s | 0.01 s (0%) |
| Shard 1 | 12 | `verarbeitung.adapter.out.ocr.WerkzeugImageInitTest` | 7.42 s | 7.42 s | 0.00 s (0%) |
| Shard 1 | 13 | `benutzer.EinladungVersandpfadeTest` | 6.61 s | 6.60 s | 0.01 s (0%) |
| Shard 1 | 14 | `stapel.application.StapelTrennungTest` | 6.26 s | 6.26 s | 0.00 s (0%) |
| Shard 1 | 15 | `sicherheit.application.ApiTokenPruefungTest` | 5.36 s | 5.36 s | 0.01 s (0%) |
| Shard 1 | 16 | `stapel.adapter.out.pdf.SeitenBildAnalyseTest` | 5.29 s | 5.29 s | 0.00 s (0%) |
| Shard 1 | 17 | `StartGruppenTest` | 4.74 s | 4.74 s | 0.00 s (0%) |
| Shard 1 | 18 | `wissen.WissenSichtbarkeitSzenarienTest` | 4.34 s | 3.91 s | 0.43 s (10%) |
| Shard 1 | 19 | `ki.adapter.out.SeitenKnapperHeapTest` | 4.10 s | 4.09 s | 0.00 s (0%) |
| Shard 1 | 20 | `wissen.adapter.out.persistence.WissenPaketImportTest` | 3.90 s | 3.88 s | 0.02 s (1%) |
| Shard 1 | 21 | `mandant.MandantVollexportDbTest` | 3.89 s | 3.88 s | 0.01 s (0%) |
| Shard 1 | 22 | `dokument.adapter.out.persistence.DublettenVergleichIntegrationTest` | 3.74 s | 3.74 s | 0.00 s (0%) |
| Shard 1 | 23 | `integration.VertragPruefungTest` | 3.59 s | 3.59 s | 0.00 s (0%) |
| Shard 1 | 24 | `sicherheit.SchreibrechteA11Test` | 3.51 s | 3.50 s | 0.00 s (0%) |
| Shard 1 | 25 | `protokoll.KeinLoeschpfadTest` | 3.42 s | 3.42 s | 0.00 s (0%) |
| Shard 2 | 1 | `verarbeitung.adapter.out.ocr.SeitenbildGleichheitTest` | 51.68 s | 51.23 s | 0.45 s (1%) |
| Shard 2 | 2 | `sicherheit.KeycloakBackchannelTest` | 48.64 s | 48.63 s | 0.00 s (0%) |
| Shard 2 | 3 | `integration.adapter.out.imap.ImapPostfachTest` | 42.44 s | 42.44 s | 0.00 s (0%) |
| Shard 2 | 4 | `ablage.S3AblageTest` | 33.37 s | 1.96 s | 31.41 s (94%) |
| Shard 2 | 5 | `importe.adapter.out.csv.CsvImportSpeicherTest` | 31.36 s | 31.34 s | 0.02 s (0%) |
| Shard 2 | 6 | `sicherheit.MeldungExportWaechterTest` | 30.24 s | 30.22 s | 0.03 s (0%) |
| Shard 2 | 7 | `suche.SucheLeistungTest` | 29.77 s | 29.77 s | 0.00 s (0%) |
| Shard 2 | 8 | `benutzer.VerwaltungIsolationTest` | 17.23 s | 17.22 s | 0.01 s (0%) |
| Shard 2 | 9 | `stapel.adapter.out.pdf.PdfBoxStapelSeitenbildTest` | 11.74 s | 11.74 s | 0.00 s (0%) |
| Shard 2 | 10 | `sicherheit.EndpunktWaechterTest` | 11.59 s | 11.59 s | 0.00 s (0%) |
| Shard 2 | 11 | `stapel.adapter.out.pdf.PdfBoxSeitenAnalyseTest` | 10.53 s | 10.52 s | 0.01 s (0%) |
| Shard 2 | 12 | `ki.adapter.out.qr.ZxingQrLeserTest` | 9.02 s | 9.02 s | 0.01 s (0%) |
| Shard 2 | 13 | `benutzer.adapter.out.keycloak.KeycloakAdminAdapterTest` | 8.18 s | 8.16 s | 0.02 s (0%) |
| Shard 2 | 14 | `mandant.application.MandantVollexportHandlerTest` | 7.02 s | 7.02 s | 0.00 s (0%) |
| Shard 2 | 15 | `kontakt.PartnerAbgleichLeistungTest` | 5.52 s | 5.52 s | 0.00 s (0%) |
| Shard 2 | 16 | `sicherheit.application.WebseitenSchluesselPruefungLastTest` | 5.01 s | 5.01 s | 0.00 s (0%) |
| Shard 2 | 17 | `KurzeAbfrageJitTest` | 4.92 s | 0.09 s | 4.83 s (98%) |
| Shard 2 | 18 | `konfiguration.adapter.out.persistence.KonfigurationMigrationSeedTest` | 4.85 s | 4.84 s | 0.00 s (0%) |
| Shard 2 | 19 | `ablage.adapter.out.s3.ExportSpeicherTest` | 4.74 s | 4.74 s | 0.00 s (0%) |
| Shard 2 | 20 | `mandant.WissensquelleBestandTest` | 4.69 s | 4.69 s | 0.00 s (0%) |
| Shard 2 | 21 | `integration.RestEingabeGrenzenTest` | 4.00 s | 3.76 s | 0.24 s (6%) |
| Shard 2 | 22 | `benutzer.VerwaltungVorgangTest` | 3.51 s | 3.50 s | 0.01 s (0%) |
| Shard 2 | 23 | `protokoll.adapter.out.tsa.BcZeitstempelAdapterTest` | 3.21 s | 2.97 s | 0.24 s (8%) |
| Shard 2 | 24 | `wissen.adapter.out.persistence.JdbcWissenIngestTest` | 2.96 s | 2.92 s | 0.04 s (1%) |
| Shard 2 | 25 | `integration.application.webseite.DateiStreamTest` | 2.87 s | 2.87 s | 0.00 s (0%) |

Die `Time elapsed`-Summen der CI-Logs zeigen die Startlast auf Gruppenebene:

| Job | Quarkus-Appstarts | PostgreSQL-Starts | Keycloak-Starts |
| --- | ---: | ---: | ---: |
| gruppe-1 | 13 / 177 s | 10 / 15 s | 12 / 245 s |
| gruppe-2 | 7 / 139 s | 7 / 9 s | 7 / 175 s |
| gruppe-3 | 18 / 373 s | 12 / 17 s | 9 / 236 s |
| gruppe-4 | 18 / 352 s | 16 / 26 s | 16 / 439 s |
| gruppe-5 | 8 / 93 s | 3 / 4 s | 5 / 88 s |
| Shard 1 | 1 / 38 s | 1 / 1 s | 2 / 38 s |
| Shard 2 | 1 / 45 s | 1 / 1 s | 3 / 65 s |

### Änderung ohne Workflow-Anpassung

`LangChain4jKiAdapterAusgabegrenzeTest` und `LangChain4jKiAdapterWissenTimeoutTest` hatten dasselbe globale
`KiWireMock`, aber je ein eigenes `@TestProfile`; dadurch starteten sie im selben Job je eine Quarkus-/Dev-Services-
Kombination. Sie verwenden jetzt dasselbe Profil mit beiden Konfigurationswerten (`max-tokens=512` und `timeout=PT1S`).
Die Assertions und Testfälle blieben unverändert. Im CI-Lauf 52163279924 dauerten die Klassen 38.541 s und 39.784 s;
die Summe der Testfallzeiten war 0.495 s bzw. 2.534 s. Der übrige Klassenaufwand betrug damit 38.046 s und 37.250 s
(überwiegend Quarkus und Dev Services).

Lokale Zeiten mit Java 25 und Maven, gleicher Selektor für beide Klassen:

| Testklasse | Vorher | Nachher |
| --- | ---: | ---: |
| `LangChain4jKiAdapterAusgabegrenzeTest` | 13.39 s | 13.02 s |
| `LangChain4jKiAdapterWissenTimeoutTest` | 14.97 s | 2.13 s |
| Zusammen | 28.36 s | 15.15 s |

Die wiederholte Nachher-Messung war insgesamt 46.6 % kürzer. Ein erster Nachher-Lauf hatte für die erste Klasse
43.97 s bei einem Quarkus-Start von 48.734 s; die Wiederholung lag wieder bei 13.02 s. Das zeigt die lokale Streuung
durch den Start und ist kein eigener Leistungserfolg. `StartGruppenTest` und `ArchitekturTest` sowie beide geänderten
Klassen waren grün. Die CI-Einsparung eines Starts ist noch nicht mit einem Nachher-CI-Lauf bestätigt.

### Vorschläge mit Workflow-Bezug, nach erwartetem Gewinn

1. **Runner-Wartezeit und Abhängigkeiten prüfen:** bei den fünf Gruppen lag die mediane Wartezeit bei 14:21 bis
   23:00, bei den Shards bei 7:45 bis 8:23; Maxima reichten bis 31:37. Das ist der grösste mögliche Hebel, falls die
   Zeit tatsächlich durch verfügbare Runner und nicht durch `needs`-Abhängigkeiten entsteht. Der Gewinn kann nicht
   aus dieser Stichprobe isoliert werden; die Wartezeit ist nur eine Obergrenze.
2. **Gruppe 4 ausgleichen:** umgesetzt im Auftrag ci-gruppen durch messwertgestützte Verschiebung von Startklassen;
   die Herleitung und erwartete Laufzeit stehen unten.
3. **Build- und Image-Vorbereitung wiederverwenden:** der Build-Job selbst dauerte median 3:31 (maximal 4:14);
   Docker-Image-Bau dauerte median 0:56. Cache- oder Artefakt-Wiederverwendung kann höchstens diesen Anteil
   einsparen und ist voraussichtlich kleiner als die Runner-Wartezeit.

### Umsetzung Auftrag ci-gruppen (28.12.2026)

In den sieben erfolgreichen Läufen lag der Median von `gruppe-4` bei 19:07 und von `gruppe-5` bei 11:36. Für die
Zuordnung wurden die Klassenzeiten aus dem erfolgreichen Lauf
[52163279924](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52163279924) verwendet (Surefire-Attribut
`testsuite.time`, inklusive Start). Die folgenden vier Klassen wechseln von `start-4` nach `start-5`:

| Testklasse | Gemessene Zeit |
| --- | ---: |
| `VerarbeitenHandlerTest` | 103.92 s |
| `MandantKommandoTest` | 96.73 s |
| `SicherungFristNullStartTest` | 16.63 s |
| `VerarbeitungResilienzTest` | 7.43 s |
| **Summe** | **224.71 s** |

`VerarbeitenHandlerTest` und `VerarbeitungResilienzTest` bleiben zusammen, da sie dieselbe klassenspezifische
Testressource mit `MATCHING_RESOURCES` verwenden. Die Testfälle bleiben unverändert. Aus den Gruppenmedianen und der
gemessenen Klassensumme ergibt sich als Rechenprojektion `gruppe-4` mit etwa 15:22 und `gruppe-5` mit etwa 15:21; der
kritische Gruppenjob könnte damit rund 3:45 kürzer werden. Das ist keine Nachher-Messung: Die Klassenzeiten stammen
aus einem Lauf, die Gruppenmediane aus sieben, und die Klassensumme überträgt sich wegen Start- und Runner-Streuung
nicht exakt auf die Jobmediane. `StartGruppenTest` prüft die einmalige Startgruppenzuordnung; «Backend-Tests
vollständig» prüft weiterhin, dass jede Testklasse in genau einem Job läuft. Es wurden keine Tests entfernt oder
deaktiviert.

An `.github/workflows/` wurde nichts geändert.

## F. Messung Auftrag ci-dauer (29.12.2026)

Ausgewertet wurden die fünf jüngsten vollständig grünen Main-Läufe; der reine Spec-Lauf
`52509832180` ist ausgeschlossen. Gesamtlaufzeit reicht von Erstellung bis Abschluss und enthält Wartezeit.
Jobzeiten messen `startedAt` bis `completedAt`. Diese Erhebung verglich die Projektion aus #1892 in
Abschnitt E nicht mit Messwerten; der Vergleich folgt in Abschnitt G.

| Lauf | Gesamtlauf |
| --- | ---: |
| [52558233583](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52558233583) | 48 min 09 s |
| [52548837364](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52548837364) | 44 min 28 s |
| [52522129353](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52522129353) | 2 h 29 min 55 s |
| [52515514517](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52515514517) | 26 min 39 s |
| [52509808982](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52509808982) | 26 min 36 s |

Jobzeiten in Minuten und Sekunden, neuester Lauf zuerst; «Median» ist der Median der fünf vollständigen Läufe:

| Job | 52558233583 | 52548837364 | 52522129353 | 52515514517 | 52509808982 | Median |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Backend-Gruppe 1 | 21:19 | 15:11 | 15:11 | 13:45 | 21:16 | 15:11 |
| Backend-Gruppe 2 | 16:32 | 14:49 | 11:06 | 13:04 | 11:26 | 13:04 |
| Backend-Gruppe 3 | 11:01 | 14:23 | 9:48 | 13:30 | 14:59 | 13:30 |
| Backend-Gruppe 4 | 14:33 | 9:26 | 14:31 | 15:49 | 15:18 | 14:33 |
| Backend-Gruppe 5 | 15:33 | 16:33 | 19:08 | 18:08 | 14:10 | 16:33 |
| Backend-Tests (Shard 1) | 14:37 | 10:58 | 12:05 | 10:43 | 12:19 | 12:05 |
| Backend-Tests (Shard 2) | 10:38 | 12:15 | 11:35 | 11:37 | 11:32 | 11:35 |
| Backend-Tests vollständig | 0:10 | 0:10 | 0:14 | 0:14 | 0:09 | 0:10 |
| Betriebsverweise und Regressionstest-Zuordnung | 0:43 | 0:40 | 0:45 | 0:42 | 0:40 | 0:42 |
| Browser-Szenarien (rest) | 11:26 | 10:58 | 12:16 | 11:48 | 12:41 | 11:48 |
| Browser-Szenarien (spec-01-und-06) | 15:04 | 12:27 | 15:13 | 14:11 | 11:33 | 14:11 |
| Build | 4:32 | 4:16 | 4:17 | 3:32 | 3:56 | 4:16 |
| Docker-Images | 1:15 | 1:09 | 1:33 | 1:07 | 1:04 | 1:09 |
| Frontend | 1:05 | 1:09 | 1:03 | 0:58 | 1:10 | 1:05 |
| Golden-Synthesizer | 1:43 | 2:10 | 2:08 | 1:38 | 2:37 | 2:08 |
| Spec-Prüfungen | 1:34 | 2:01 | 1:50 | 2:16 | 2:14 | 2:01 |
| WordPress-Plugin | 2:39 | 2:49 | 2:27 | 2:56 | 2:22 | 2:39 |
| Änderungsart | 0:11 | 0:08 | 0:13 | 0:08 | 0:07 | 0:08 |

Die zehn langsamsten Testklassen nach Median des Surefire-Attributs `testsuite.time`:

| Testklasse | Median |
| --- | ---: |
| `SzenarienRest2Test` | 385.05 s |
| `SzenarienRestTest` | 339.01 s |
| `SzenarienTest` | 315.37 s |
| `RealmExportKeycloakTest` | 160.72 s |
| `IntegrationKommandoStartTest` | 116.31 s |
| `OcrMyPdfAdapterTest` | 93.07 s |
| `MandantEigentuemerTest` | 80.12 s |
| `WebseitenDateiMessfallTest` | 76.12 s |
| `MandantKommandoTest` | 75.63 s |
| `VerarbeitenZeitgrenzeTest` | 64.22 s |

Die zehn langsamsten Java-Cucumber-Szenarien nach Median ihrer Testfallzeiten:

| Szenario | Median |
| --- | ---: |
| «Die Ausstellung benötigt die Passkey-Stufe» | 17.28 s |
| «Ein beim Widerruf laufender Stream endet spätestens mit dem Gesamtlaufzeitlimit» | 12.60 s |
| «SFTP-Scan wird passend zum Profil analysiert und erfasst» | 11.92 s |
| «QR-Konto und Referenz ergeben nur innerhalb desselben Mandanten eine Dublette» | 9.91 s |
| «Ein erneuter QR-Auftrag verändert keinen bestehenden Stand» | 9.40 s |
| «Zwei Monatsrechnungen mit gleicher Referenz und gleichem Betrag sind keine Dublette» | 9.34 s |
| «Zwei Belege mit gleichem Code und gleichem Belegdatum sind eine sichere Dublette» | 9.31 s |
| «Weicht ein Mandanten-Schema vom Mapping ab, bricht MandantMigration ab (Start der API)» | 9.26 s |
| «Ein beim Ablauf laufender Stream endet spätestens mit dem Gesamtlaufzeitlimit» | 8.53 s |
| «Treuhänder ohne gültige Jahresfreigabe erhält keinen Steuerexport» | 7.84 s |

Browser-Cucumber liefert in den CI-Artefakten keine Einzelzeiten je Szenario; die obige Szenarioliste verwendet
darum die Java-Runner. Klassenzeiten summieren pro Lauf die Surefire-`testsuite.time`-Werte; Szenariozeiten summieren
Testfallzeiten je Szenarioname und Lauf, danach wurde jeweils der Median über fünf Läufe gebildet.

### Lokale Vorher-/Nachher-Messung

Surefire-Klassenzeiten, je drei grüne lokale Läufe; bei `RealmExportKeycloakTest` zusätzlich die Zeit des geänderten
Testfalls. Alle Werte sind Sekunden; verwendet wird die Surefire-Zeit statt der Maven-Startzeit.

| Auswahl | Vorher (3 Läufe; Median) | Nachher (3 Läufe; Median) |
| --- | --- | --- |
| `AuftragArbeiterTest` | 39.547, 39.535, 39.727; **39.547** | 39.741, 39.435, 39.086; **39.435** |
| `VerarbeitenHandlerTest` | 46.037, 39.662, 39.273; **39.662** | 49.441, 39.449, 39.316; **39.449** |
| `RealmExportKeycloakTest` (ganze Klasse) | 44.542, 47.552, 46.608; **46.608** | 110.659, 102.018, 105.169; **105.169** |
| `abgelaufenesTokenWirdAnDerApiAbgelehnt` (Testfall) | 28.710, 31.722, 30.714; **30.714** | 4.949, 4.922, 5.050; **4.949** |

Die beiden Verarbeitungsklassen liegen lokal im Median knapp unter dem Vorher-Wert. Beim Token-Testfall sank die
Testfallzeit um rund 84 %, während die gemessene Gesamtzeit der Realm-Testklasse deutlich streute und im Nachher-Lauf
höher lag. Der Klassensummenwert ist damit kein Nachweis einer kürzeren Realm-Suite; die tatsächliche CI-Klassenzeit
nach dieser Änderung bleibt massgeblich.

### Gegenproben am Produktivcode

- Für `AuftragArbeiterTest` wurde die Produktivmeldung des hängenden Hooks vorübergehend geändert. Der gezielte Test
  schlug an seiner Log-Assertion fehl; die Meldung wurde unmittelbar wiederhergestellt.
- Für `VerarbeitenHandlerTest` lieferte `JdbcAuftragSchlange.lebenszeichen` vorübergehend keinen erfolgreichen
  Anspruch. Der gezielte Test schlug fehl, weil das Lebenszeichen während des Object-Storage-Aufrufs nicht erneuert
  wurde; der Adapter wurde unmittelbar wiederhergestellt.
- Für `RealmExportKeycloakTest` wurde die OIDC-Audience vorübergehend verfälscht. Der gezielte Test schlug bereits
  bei der erwarteten Annahme des gültigen Tokens fehl; die produktive Audience wurde unmittelbar wiederhergestellt.

Keine Prüfung wurde entfernt, keine testrelevante Datenmenge verkleinert und keine Workflow-Datei geändert. Die
Vorschläge mit Workflow-Bezug (Runner-Wartezeit und Build-/Image-Wiederverwendung) stehen nur in der PR-Beschreibung.

## G. Nachher-Messung nach #1892 und #2136 (31.12.2026)

Ausgewertet wurden die 20 jüngsten erfolgreichen Erstläufe von `ci.yml` auf `main`, erstellt am 30. oder
31.12.2026 (Ortszeit). Wiederholungen und reine Doku-Läufe sind nicht in der Zeitstichprobe. In diesen 20 Läufen
gab es keinen reinen Doku-Lauf. Insgesamt meldete `gh run list` im Zeitraum 51 erfolgreiche Läufe, davon 5
Wiederholungsversuche (`attempt=2`), 104 abgebrochene Läufe (`cancelled`) und einen noch laufenden Lauf. Damit
blieben 46 erfolgreiche Erstläufe; für die Messung wurden die 20 jüngsten davon verwendet. Die übrigen 26 Erstläufe
wurden nicht ausgewertet.

Die ausgewerteten Läufe (neuester zuerst): [53006819253](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/53006819253),
[52996004490](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52996004490),
[52988248075](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52988248075),
[52983203427](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52983203427),
[52978129614](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52978129614),
[52968990411](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52968990411),
[52962514870](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52962514870),
[52940524439](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52940524439),
[52936714733](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52936714733),
[52932689694](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52932689694),
[52929056243](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52929056243),
[52897519694](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52897519694),
[52882709551](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52882709551),
[52874452405](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52874452405),
[52871154169](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52871154169),
[52867475081](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52867475081),
[52864115759](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52864115759),
[52860262111](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52860262111),
[52856842376](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52856842376) und
[52852861742](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/52852861742).

Die Wartezeit ist Job-`created_at` bis `started_at` und umfasst auch Abhängigkeiten (`needs`), nicht nur die
Warteschlange des Runners. Die Laufzeit ist `started_at` bis `completed_at`. Zeiten sind Minuten und Sekunden;
«Median» und «Maximum» beziehen sich je Job auf die Läufe, in denen er erfolgreich ausgeführt wurde.

| Job | N | Wartezeit Median / Maximum | Laufzeit Median / Maximum |
| --- | ---: | ---: | ---: |
| Änderungsart (nur Spec?) | 20 | 0:24 / 6:29 | 0:10 / 0:13 |
| Betriebsverweise und Regressionstest-Zuordnung | 20 | 0:28 / 18:02 | 0:51 / 1:00 |
| Spec-Prüfungen (nur Spec) | 20 | 0:32 / 16:12 | 2:30 / 3:50 |
| Build (Quinoa, OpenAPI, Liquibase, Drive-Import) | 20 | 0:46 / 31:23 | 3:55 / 4:59 |
| Golden-Synthesizer (pytest) | 20 | 1:18 / 28:56 | 2:06 / 2:41 |
| Backend-Tests (Shard 1) | 20 | 2:14 / 27:39 | 11:24 / 15:35 |
| Backend-Tests (Shard 2) | 20 | 1:34 / 25:31 | 10:48 / 12:41 |
| Backend-Gruppe (gruppe-1) | 20 | 2:10 / 28:39 | 18:50 / 21:58 |
| Backend-Gruppe (gruppe-2) | 20 | 2:17 / 31:04 | 12:25 / 17:02 |
| Backend-Gruppe (gruppe-3) | 20 | 2:32 / 18:48 | 10:34 / 15:37 |
| Backend-Gruppe (gruppe-4) | 20 | 2:21 / 28:44 | 13:18 / 15:47 |
| Backend-Gruppe (gruppe-5) | 20 | 1:48 / 30:30 | 15:05 / 18:47 |
| Backend-Tests vollständig (jede Klasse genau einmal) | 20 | 0:12 / 2:36 | 0:10 / 0:15 |
| Frontend (ng test) | 20 | 0:28 / 20:47 | 1:13 / 1:29 |
| Browser-Szenarien (rest) | 20 | 1:15 / 8:03 | 12:41 / 16:47 |
| Browser-Szenarien (spec-01-und-06) | 20 | 1:34 / 9:03 | 12:51 / 19:44 |
| WordPress-Plugin (PHP 8.2) | 20 | 1:59 / 19:41 | 2:29 / 3:00 |
| Docker-Images (nur bauen) | 20 | 1:39 / 9:46 | 0:53 / 3:46 |

### Abgleich mit Projektion und früheren Messungen

Vor dem Ausgleich aus #1892 (gemergt am 28.12.2026) lagen die Mediane bei 19:07 für `gruppe-4` und 11:36 für
`gruppe-5` (Abschnitt E). Jetzt sind es 13:18 und 15:05. Damit liegt `gruppe-4` um 2:04 unter der Projektion von
15:22 und `gruppe-5` um 0:16 unter der Projektion von 15:21. Die Richtung und die Grössenordnung der Projektion sind
bestätigt; wie viel davon allein auf die verschobenen Klassen zurückgeht, zeigt die Messung nicht, weil auch die
übrigen Jobs streuen.

Die fünf Läufe vom 29.12.2026 in Abschnitt F (`gruppe-4` 14:33, `gruppe-5` 16:33) entstanden bereits nach diesem
Merge. Der Unterschied von 1:15 beziehungsweise 1:28 zu jenen Läufen ist darum keine Wirkung von #1892. Die
`gruppe-1` ist mit 18:50 Median und 21:58 Maximum nun der langsamste Gruppenjob.

Nach dem Merge von #2136 lagen zwei erfolgreiche Main-Läufe vor, davon einer als Wiederholung; ein weiterer CI-Lauf
war bei der Abfrage noch in Arbeit. Das sind noch zu wenige Läufe, um die Wirkung des Vorladens der Images zu
beurteilen.

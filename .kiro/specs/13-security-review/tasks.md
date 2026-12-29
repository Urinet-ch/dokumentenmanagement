# Implementation Plan — 13 Security Review

## Status und Arbeitsweise
Aufgaben vom 07.12.2026. Fabian hat die Entscheide E1 bis E7 am selben Tag nach Empfehlung getroffen (42.1, design.md
«Entscheide»). Der Start einer Aufgabe richtet sich nach ihren «Abhängig von»-Angaben, nicht nach der Wellengrenze;
Wellen 42 und 43 laufen parallel.

Pro Aufgabe ein eigener Branch `feature/13-<aufgabe>-<stichwort>` und PR nach `CLAUDE.md`. Die Aufgaben der Wellen 42
bis 45 ändern nur Dokumente, Tests, das Inventar und CI-Prüfungen, kein Produktverhalten (Requirement 10.1). Jede
Review-Aufgabe der Welle 43 liefert im selben PR ihren Abschnitt im Bericht `docs/sicherheit/review-2026-12.md`:
Abdeckungsnotiz (3.16), Befunde in der Form nach 7.1, Zuordnung zu den ASVS-Kapiteln (1.2). Befunde werden nicht in der
Review-Aufgabe behoben, sondern als Aufgabe in Welle 46 angelegt. Ein Befund `kritisch`, der die laufende Stufe A
betrifft, geht sofort an Fabian. Testdaten sind synthetisch; keine Werte echter Belege, keine Angaben zum Prüfteil.

Richtwerte (vorgeschlagen 07.12.2026, entschieden mit dem Merge dieser Spec): Welle 42 bis 12.12.2026, Welle 43 bis
14.12.2026 und Welle 44 bis 15.12.2026. Die Abnahme (44.7) erfolgt bis 15.12.2026, vor dem Go/No-go nach Spec 01,
Aufgabe 31.8 am 18.12.2026. Verfehlt das Review einen Richtwert, entscheidet Fabian; das Review wird nicht gekürzt und
das Go bleibt bis zur Abnahme gesperrt.

**Entscheid Fabian 16.12.2026:** Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts
blockieren den Wechsel nicht mehr; sie bleiben vor den ersten echten Belegen und dem zugehörigen Go/No-go
nach Spec 01, 31.8 erforderlich. Das Review wird nicht gekürzt.

Rollen: **[Review]** (erste Lesung, Bericht; Claude Code), **[Zweitlesung]** (unabhängiger Claude-Agent ohne Zugriff auf
die erste Lesung; Entscheid Fabian 08.12.2026, weil der Anbieter von Copilot Security-Review-Inhalte ablehnt),
**[Backend]**, **[Infra]**, **[QA]**, **[Fabian]** (Prüfung im Betrieb, Annahme von Restrisiken, Abnahme).

## Welle 42 — Grundlagen
- [x] 42.1 Entscheide E1 bis E7 festhalten [Fabian]
  - Erledigt 07.12.2026: alle nach Empfehlung (design.md «Entscheide»).

- [x] 42.2 Bedrohungsmodell [Review]
  - `docs/sicherheit/bedrohungsmodell.md` aus design.md «Bedrohungsmodell»: Datenflüsse, je Vertrauensgrenze STRIDE,
    Missbrauchsfälle mit Verweis auf den Prüfbereich; `structure.md` um den Ordner `docs/sicherheit/` ergänzen.
  - Die Regel zur Nachführung (1.4) in `tech.md`, «Definition of Done pro Aufgabe», als Vorschlag im PR ausweisen
    (Änderung an einer Steering-Datei, Fabian merged).
  - Erledigt 07.12.2026: `docs/sicherheit/bedrohungsmodell.md` (15 Vertrauensgrenzen, 44 Missbrauchsfälle); Regel
    zur Nachführung in `tech.md` als Vorschlag im PR.
  - _Anforderungen: 1.1, 1.3, 1.4_
  - _Abhängig von: 42.1_

- [x] 42.3 Inventar der Endpunkte mit Wächter [Backend] [QA]
  - JUnit-Test nach design.md «Inventar der Endpunkte» auf Basis von `EndpunktWaechterTest`; erzeugt und vergleicht
    `docs/sicherheit/endpunkt-inventar.md`; gepflegte Zuordnung für Vertraulichkeit und Test je Endpunkt.
  - Endpunkte ohne belegenden Test nicht stillschweigend eintragen: als Lücke im PR auflisten, sie werden Befunde in
    43.3.
  - Test in die Liste von `NurSpecTest` aufnehmen; Startgruppe nach `StartGruppenTest`.
  - _Anforderungen: 2.1, 2.2_
  - _Abhängig von: 42.1_

- [x] 42.4 Gerüst des Berichts und Vorlage für Befunde [Review]
  - `docs/sicherheit/review-2026-12.md` mit den Abschnitten nach 8.1, einem Abschnitt je Prüfbereich, der Tabelle der
    Stufen (7.2), der Vorlage eines Befunds (7.1), den Leitplanken (Requirement 10) und dem bereits angenommenen
    Restrisiko vom 05.12.2026 (CSP, `'unsafe-inline'` für Styles).
  - _Anforderungen: 7.1, 7.2, 7.4, 7.7, 7.8, 7.9, 10.1, 10.2, 10.3, 10.4_
  - _Abhängig von: 42.1_

- [x] 42.5 Geplanter Workflow: Abhängigkeiten, Images, SBOM, statische Analyse [Infra] [Backend]
  - `.github/workflows/sicherheit.yml` nach design.md «Geplanter Workflow»; Wahl zwischen OSV-Scanner und Trivy nach
    einer Probe, im PR begründet; FindSecBugs und Semgrep mit eigenen Regeln im Repo und dem
    Semgrep-Regelwerk, das der Lauf auf festem Commit holt; Werkzeuge mit fester Version und Prüfsumme bzw. Digest
    (Maven-Plugins nur mit fester Version). Entscheid Fabian 20.12.2026: Angenommene Meldungen nur in der privaten
    Liste, nicht in einer Datei des öffentlichen Repos.
  - `ci-fehler.yml` um den Workflow ergänzen; `.github/dependabot.yml` um Composer und pip; `tech.md`, «Tests und
    Qualität», um einen Absatz zum geplanten Lauf (Entscheid Fabian 07.12.2026, E4).
  - Der Workflow gehört nicht zum Deploy-Nachweis (`pruefe-ci-nachweis.py` unverändert); `mvn verify` der PR-CI bleibt
    unverändert.
  - Stand 07.12.2026: Wahl OSV-Scanner mit SBOM aus Maven (CycloneDX) statt Trivy, Begründung im PR. Ausgabe nur als Zählungen, weil das Repo öffentlich ist (Entscheid Fabian 07.12.2026). Haken nach dem ersten Lauf.
  - Erster Lauf 07.12.2026 im PR #1009 durch (Lauf 47879332042): Abhängigkeiten, Regeln und statische Analyse grün,
    Images rot (Betriebssystem-Pakete); Auswertung in 42.6. Danach Images nur noch rot bei «hoch» oder «kritisch» mit
    Korrektur in derselben Version des Betriebssystems (Req 4.5, geändert 07.12.2026, Entscheid Fabian).
  - Stand 19.12.2026: Der Lauf prüft auch die Images `api` und `sftp` und das npm-Lockfile des WordPress-Plugins und nennt
    die Lücken ohne Korrektur je Image als Anzahl. Die Rot-Regel ist unverändert.
  - Der Zeitplan des Workflows gilt seit dem Merge von #1009 auf `main`.
  - _Anforderungen: 4.2, 4.3, 4.4, 4.5, 4.6_
  - _Abhängig von: 42.1_

- [x] 42.6 Erste Auswertung der automatischen Analyse [Review]
  - Jede Meldung des ersten Laufs aus 42.5 als Befund oder begründeten Fehlalarm bewerten. Entscheid Fabian
    20.12.2026: Angenommene Meldungen nur in der privaten Liste führen, je mit Datum, Begründung und Überprüfung
    spätestens am 31.03.2027, nicht in einer Datei des öffentlichen Repos. Die Annahme filtert sie nicht aus dem
    Lauf; «hoch» und «kritisch» mit verfügbarer Korrektur machen ihn weiterhin rot.
  - Auswertung am 19. und 20.12.2026 abgeschlossen; öffentliche Zusammenfassung und private Befundliste sind getrennt geführt.
  - _Anforderungen: 4.1_
  - _Abhängig von: 42.4, 42.5_

## Welle 43 — Review der Bereiche mit Priorität 1
Reihenfolge: 43.1, 43.3, 43.5, 43.8 zuerst (Kernbereiche mit Zweitlesung), danach die übrigen.

- [x] 43.1 B1 Mandantentrennung [Review]
  - Leitfragen und Einstieg nach design.md «Prüfbereiche», B1; Massstab zusätzlich ASVS Level 3 der betreffenden
    Kapitel.
  - Erledigt 07.12.2026 (erste Lesung): Abschnitt B1 im Bericht; Befunde SR-B1-01 bis SR-B1-03 (1 `tief`,
    2 `Hinweis`), keine Aufgabe in Welle 46 (kein Befund ab `mittel`); Zweitlesung folgt in 43.14.
  - _Anforderungen: 3.1, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.2 B2 Anmeldung und Sitzung [Review]
  - Erledigt 07.12.2026 (erste Lesung): Abschnitt B2 im Bericht; Befunde SR-B2-01 bis SR-B2-08 (1 `hoch`, 1 `mittel`,
    3 `tief`, 3 `Hinweis`), Aufgaben 46.60 und 46.61.
  - _Anforderungen: 3.2, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.3 B3 Berechtigung [Review]
  - Inventar Zeile für Zeile gegen die Rechtematrix; jede Abweichung und jede Lücke aus 42.3 ist ein Befund.
  - Erledigt 08.12.2026 (erste Lesung): Abschnitt B3 im Bericht; Befunde SR-B3-01 bis SR-B3-10 (1 `hoch`, 2 `mittel`,
    4 `tief`, 3 `Hinweis`), Aufgaben 46.120 bis 46.122; Zweitlesung folgt in 43.14.
  - _Anforderungen: 2.3, 3.3, 3.16_
  - _Abhängig von: 42.2, 42.3, 42.4_

- [x] 43.4 B4 API-Tokens und Webseiten-Schlüssel [Review]
  - Erledigt 07.12.2026 (erste Lesung): Abschnitt B4 im Bericht; Befunde SR-B4-01 bis SR-B4-06 (1 `mittel`, 3 `tief`,
    2 `Hinweis`), Aufgabe 46.80; keine Zweitlesung vorgesehen (3.17 nur B1, B3, B5, B8).
  - _Anforderungen: 3.4, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.5 B5 Datei-Eingang und Verarbeitung [Review]
  - Erledigt 07.12.2026 (erste Lesung): Abdeckungsnotiz, Befunde SR-B5-01 bis SR-B5-06 in Kurzform und
    ASVS-Zuordnung im Bericht, Abschnitt B5; Behebungen 46.20 bis 46.22, `tief` und Hinweis in `docs/qa-backlog.md`.
  - _Anforderungen: 3.5, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.6 B6 Eingangskanäle [Review]
  - Erledigt 08.12.2026 (erste Lesung): Abschnitt B6 im Bericht; Befunde SR-B6-01 bis SR-B6-07 (2 `hoch`, 2 `tief`,
    3 `Hinweis`), Aufgaben 46.100 und 46.101.
  - _Anforderungen: 3.6, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.7 B7 KI ohne öffentlichen Chat [Review]
  - Stand von PR #953 (Abgrenzung des Belegtexts im Erfassungsprompt) berücksichtigen; öffentlicher Chat folgt in 45.2.
  - Erledigt 12.12.2026 (erste Lesung): Abschnitt B7 im Bericht; Befunde SR-B7-01 bis SR-B7-03 und SR-B7-Z1 bis
    SR-B7-Z6, Aufgaben 46.148 und 46.149. Angaben zu Quellstand und ASVS-Zuordnung teilweise ausstehend.
  - _Anforderungen: 3.7, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.8 B8 Unveränderbarkeit und Nachweis [Review]
  - Massstab zusätzlich ASVS Level 3 der betreffenden Kapitel.
  - Erledigt 07.12.2026 (erste Lesung): Abschnitt B8 im Bericht; Befunde SR-B8-01 bis SR-B8-07 (1 `hoch`, 3 `mittel`,
    1 `tief`, 2 `Hinweis`), Aufgaben 46.40 bis 46.43; Zweitlesung folgt in 43.14.
  - _Anforderungen: 3.8, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.9 B9 Frontend und PWA [Review]
  - Erledigt 08.12.2026 (erste Lesung): Abschnitt B9 im Bericht; Befunde SR-B9-01 bis SR-B9-07 (2 `mittel`, 2 `tief`,
    3 `Hinweis`), Aufgaben 46.140 und 46.141.
  - _Anforderungen: 3.9, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.10 B11 Plattform und Deploy [Review] [Infra]
  - Erste Lesung am 12.12.2026 durchgeführt, 12 Befunde (2 `mittel`, 7 `tief`, 3 `Hinweis`), Kennungen siehe `review-2026-12.md`.
  - Was nur auf der VPS oder im Infra-Repo prüfbar ist, als Punkt für die Prüfliste Betrieb (44.3) notieren.
  - _Anforderungen: 3.11, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.11 B12 Lieferkette und CI [Review]
  - Einschliesslich Arbeitsweise der Agenten: Merge-Rechte, Tokens, Verhalten bei präpariertem Text in Repo, PR oder
    Issue.
  - Erledigt 12.12.2026 (erste Lesung): Abschnitt B12 im Bericht; Befunde SR-B12-01 bis SR-B12-12,
    Aufgaben 46.143 bis 46.146.
  - _Anforderungen: 3.12, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.12 B13 Sicherung und Wiederherstellung [Review] [Infra]
  - Erste Lesung am 12.12.2026 durchgeführt, 13 Befunde (5 `mittel`, 5 `tief`, 3 `Hinweis`), Kennungen siehe `review-2026-12.md`.
  - Punkte für die Prüfliste Betrieb (44.3) notieren.
  - _Anforderungen: 3.13, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.13 B14 Protokollierung, Fehler, Datenschutz [Review]
  - Erledigt 12.12.2026 (erste Lesung): Abschnitt B14 im Bericht; Befunde SR-B14-01 bis SR-B14-09,
    Aufgabe 46.147.
  - _Anforderungen: 3.14, 3.16_
  - _Abhängig von: 42.2, 42.4_

- [x] 43.14 Zweitlesung B1, B3, B5 und B8 [Zweitlesung]
  - Erledigt 08.12.2026: Zweitlesung B1/B8 (#1051) und B3/B5 (#1066) durch unabhängige Claude-Agenten; Abgleich der
    Lesungen je Bereich im Bericht (Abschnitte B1, B3, B5, B8).
  - Auftrag ohne die Befunde der ersten Lesung; Ergebnis als eigener Unterabschnitt je Bereich im Bericht, danach
    Abgleich beider Lesungen durch [Review].
  - _Anforderungen: 3.17_
  - _Abhängig von: 42.2, 42.3, 42.4_

## Welle 44 — Dynamische Prüfung, Betrieb, Bericht und Abnahme
- [x] 44.1 Lokale dynamische Prüfung [QA]
  - `tools/sicherheit/zap-baseline-lokal.sh` um einen angemeldeten Scan der API je Rolle erweitern; nur gegen den
    isolierten Teststack; Ergebnis im Bericht.
  - _Anforderungen: 5.1_
  - _Abhängig von: 42.4_

- [x] 44.2 Angriffs-Tests aus den Missbrauchsfällen [QA] [Backend]
  - **Entscheid Fabian 19.12.2026:** Für das Go zu echten Belegen genügt je Missbrauchsfall ein Nachweis der
    wichtigsten Abwehr. Weitere Nachweise folgen nach dem Start bis 31.03.2027 zusammen mit 45.4. Der Massstab
    ersetzt weder die übrigen Voraussetzungen für 44.7 und 31.8 noch eine vollständige Abdeckung.
  - Abgleich 20.12.2026: Für alle 46 Fälle ist die wichtigste Abwehr nachgewiesen. Der Stand je Kennung steht im
    Review-Bericht; weitere Nachweise folgen in 45.6.
  - Tests nach 5.2 in den Features bzw. JUnit-Tests der Spec, deren Anforderung sie belegen (mit deren `@spec-NN` und
    `@req-<x.y>`); KI-Fälle gegen WireMock, Läufe gegen Infomaniak nur mit synthetischen Belegen und von Hand.
  - Liste der Tests im Bericht; fehlschlagende Tests sind Befunde und werden nicht abgeschwächt.
  - Nachweise u. a. `MailTeileTest`, `mail-eingang.feature` und `quellen.feature` sowie die Liste in
    `docs/sicherheit/review-2026-12.md`, «Liste der Angriffs-Tests».
  - Vorhandene Nachweise für Import, QR, lokale Vorschläge, Webseiten-Schnittstelle, Chat und Mandantenkontext
    abgeglichen und ausgewählte Tests ergänzt.
  - Abgleich 19.12.2026: Von 46 Fällen sind 40 für automatische Tests vorgesehen und jeweils mit mindestens einem
    Teilnachweis zugeordnet; sechs sind anders nachzustellen. Eine vollständige Abdeckung ist damit nicht belegt.
  - _Anforderungen: 5.2, 5.4_
  - _Abhängig von: 42.2_

- [x] 44.3 Prüfliste Betrieb erstellen [Review] [Infra]
  - `docs/sicherheit/pruefliste-betrieb.md` aus den Punkten von 43.10 und 43.12 und aus Spec 01, 16.28 bis 16.31; ohne
    Betriebswerte.
  - _Anforderungen: 6.2_
  - _Abhängig von: 43.10, 43.12_

- [x] 44.4 Prüfliste Betrieb ausführen, ZAP-Baseline gegen Staging [Fabian]
  - Auf der VPS, im Infra-Repo und gegen Staging; passive ZAP-Baseline im Wartungsfenster nach
    `docs/betrieb/zap-baseline-staging.md`; Resultate in der Prüfliste, Abweichungen als Befunde im Bericht.
  - Ergebnisse bis 20.12.2026 in `docs/sicherheit/pruefliste-betrieb.md`; S01 und P-B11-06 bestanden, passive Baseline vom 16.12. vollständig und bewertet. Alle Punkte der Prüfliste sind belegt oder durch Entscheid gedeckt; Prüfliste von Fabian am 20.12.2026 abgenommen.
  - _Anforderungen: 5.3, 6.1_
  - _Abhängig von: 44.3_

- [x] 44.5 Bericht fertigstellen [Review]
  - Zusammenfassung, Quellstand, Befundliste mit Status, ASVS-Zuordnung, Liste der Angriffs-Tests, Restrisiken,
    Empfehlung für das Go/No-go.
  - Freigabe durch Fabian am 21.12.2026.
  - _Anforderungen: 1.2, 8.1_
  - _Abhängig von: 42.6, 43.1 bis 43.14, 44.1, 44.2, 44.4_

- [x] 44.6 Nachprüfung der Behebungen [Review] [Zweitlesung]
  - Jede Behebung ab Stufe `mittel` durch den Agenten, der sie nicht geschrieben hat; Status im Bericht.
  - Nachprüfung 20.12.2026 (Claude):

    | Kennung | Neutraler Titel | Stufe | Status |
    | --- | --- | --- | --- |
    | SR-B1-Z2 | Mandantenbezug beim Export | tief | bestanden |
    | SR-B1-Z4 | Regeln für Datenbankzugriffe | Hinweis | bestanden mit Rest |
    | SR-B3-04 | Sichtregeln im Eingangskorb | Hinweis | bestanden |
    | SR-B3-05 | Rechteprüfung der Webseitenfreigabe | tief | bestanden mit Rest |
    | SR-B3-08 | Zuordnung der Laufzeittests | tief | nachgeprüft, bestanden |
    | SR-B3-Z2 | Rechteprüfung von Importentwürfen | tief | bestanden |
    | SR-B4-02 | Quellangaben im Protokoll | tief | bestanden |
    | SR-B4-03 | Vertrauensnetz | tief | nicht bestanden; Restrisiko angenommen bis zum nächsten Infra-Wartungsfenster, Aufgabe 46.162 |
    | SR-B4-04 | Schlüsselereignisse | tief | teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen |
    | SR-B4-Z1 | Löschschutz-Prüfung beim Wechsel | mittel | nachgeprüft am 20.12.2026 (Claude), bestanden |
    | SR-B5-05 | Grenzen der Stapelvorschau | tief | nachgeprüft, bestanden |
    | SR-B5-Z3 | Ressourcen bei Uploads | tief | teilweise nachgeprüft, bestanden mit Rest |
    | SR-B6-03 | Zuordnung der Mail-Kanäle | tief | bestanden mit Rest |
    | SR-B6-04 | Mengen und Vorrang der Eingangskanäle | tief | nachgeprüft 26.12.2026, bestanden mit Rest: Platzsperre greift bei der Übernahme, nicht schon bei der SFTP-Annahme. Rest angenommen (Fabian, 26.12.2026). |
    | SR-B7-03 | Erfassung: Ausgabegrenzen | tief | bestanden mit Rest |
    | SR-B8-Z5 | Tabellenregeln und Tests | tief | bestanden |
    | SR-B9-03 | Zuordnung von Aufnahmen | tief | bestanden |
    | SR-B9-04 | Browser-Richtlinie | tief | bestanden |
    | SR-B12-06 | Fehlermeldungs-Workflow: Herkunft der Läufe | tief | bestanden |
    | SR-B14-02 | Protokoll fehlgeschlagener Schlüsselprüfungen | tief | bestanden |
    | SR-B14-03 | Protokoll der Anfragegrenzen | tief | teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen (46.164) |
    | SR-B14-04 | Protokoll bei Schreibfehler der Verweigerung | tief | teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen (46.165) |

  - Nachprüfung 19.12.2026: SR-B12-03 bestanden, SR-B14-01 mit Betriebsnachweis belegt.
    SR-B13-04 | Konfiguration der Sicherungsüberwachung | mittel | behoben; Restrisiko des nicht ausgelösten Alarms angenommen (Fabian, 19.12.2026).
    SR-B11-01: Beobachtung seit 19.12.2026 aktiv;
    Durchsetzung frühestens nach 14 Tagen. Echte Belege dürfen während der Beobachtung beginnen (Entscheid Fabian
    19.12.2026); die übrigen Voraussetzungen bleiben bestehen. SR-B11-02: umgesetzt und ausgeliefert (19.12.2026),
    betriebliche Nachprüfung erfolgt.
  - SR-A426-03: Nachprüfung bestanden; unabhängig gemäss Entscheid Fabian vom 20.12.2026 (Behebung und Nachprüfung in getrennten Sessions, Merge durch Fabian).
  - _Anforderungen: 7.3, 7.5_
  - _Abhängig von: den Aufgaben der Welle 46 zu Befunden `kritisch`, `hoch` und `mittel`_

- [x] 44.7 Abnahme Priorität 1 und Eintrag im Go/No-go [Fabian]
  - **Entscheid Fabian 16.12.2026:** Die Bedingungen Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts sind vor den ersten echten Belegen (Spec 01, 31.8) zu erfüllen, nicht vor dem Wechsel.
  - Das Go vom 18.12.2026 gilt ohne echte Belege; das gesonderte Go 31.8 bleibt offen. Das Review wird nicht gekürzt.
  - Freigabe durch Fabian am 21.12.2026; Security-Abnahme erteilt.
  - Restrisiken mit Datum und Begründung annehmen oder Behebung verlangen; Bericht freigeben; Punkt «Security Review» in
    `docs/betrieb/start-echtbelege.md` mit Verweis auf den Bericht abhaken.
  - _Anforderungen: 7.6, 8.2, 8.3_
  - _Abhängig von: 44.5, 44.6_

- [x] 44.8 MF-38 Umgebungsnachprüfung (Stufe nicht festgelegt) [Fabian] [Review]
  - Lesend nachgeprüft am 20.12.2026 (Claude), bestanden: Umgebung `produktion` nur für Branch `main`,
    keine Tags; alle Deploy-Secrets des Archivs in der Umgebung, keine auf Repo-Ebene. Der Deploy lief damit.
  - _Anforderungen: 5.2_
  - _Abhängig von: 43.11_

## Welle 45 — Priorität 2 und 3, externer Test
- [ ] 45.1 B10 Webseiten-Schnittstelle und WordPress-Plugin [Review]
  - `docs/abnahme/owasp-api-top10.md` auf den Stand von `main` bringen; Plugin nach design.md «Prüfbereiche», B10.
  - Erste Lesung 27.12.2026 (Claude), Quellstand `73dac18df`: SR-B10-01, SR-B10-02 (`tief`), SR-B10-Z1 bis -Z5;
    `owasp-api-top10.md` nachgeführt. Zweitlesung und Entscheide offen.
  - _Anforderungen: 3.10, 3.16_
  - _Abhängig von: 44.7_

- [ ] 45.2 B7 öffentlicher Chat [Review]
  - Erste Lesung 27.12.2026 (Claude); Zweitlesung 27.12.2026 (Claude, unabhängig); Abgleich erfolgt (27.12.2026).
    Neu SR-B7-12, SR-B7-13 (`mittel`, Behebung beauftragt), SR-B7-14, SR-B7-Z10; SR-B7-10 auf `mittel`
    (Behebung #1806). Entscheide teilweise offen.
  - _Anforderungen: 3.7, 3.16_
  - _Abhängig von: 43.7_

- [ ] 45.3 Abnahme Priorität 2 [Fabian]
  - Vor dem Gate Phase 3 (Spec 03).
  - _Anforderungen: 8.4_
  - _Abhängig von: 45.1, 45.2_

- [ ] 45.4 Externer Penetrationstest [Fabian]
  - Anbieter, Umfang, Zielumgebung und Kosten wählen (`[offen: …]` in 9.1 ersetzen); Befunde nach Requirement 7 in den
    Bericht.
  - Entscheid Fabian 19.12.2026: nach dem Start, bis Ende März 2027, auf getrennter Testinstanz mit externem Prüfer.
  - Voraussetzung «Hoch-Befunde behoben» erfüllt (15.12.2026).
  - _Anforderungen: 9.1, 9.2_
  - _Abhängig von: 44.7_

- [ ] 45.5 B15 Lokale Werkzeuge [Review]
  - _Anforderungen: 3.15, 3.16_
  - _Abhängig von: 45.3_

- [ ] 45.6 Weitere Nachweise zu den Missbrauchsfällen [QA] [Backend]
  - Nach dem Start bis 31.03.2027, zusammen mit 45.4: weitere Nachweise über den in 44.2 erfüllten Go-Massstab hinaus.
  - Weitere Teilnachweise sind mit #1618, #1619, #1620 und #1621 auf `main`; die vollständigen weiteren Nachweise
    bleiben offen.
  - Teilstand 25.12.2026: `features/chat/agent.feature` ergänzt einen WireMock-gestützten Szenariogrundriss für MF-02,
    MF-08 und MF-26 (`@req-5.2` sowie Fall-Tags).
  - Teilstand 25.12.2026 (weitere Nachweise): Die Übersicht im Review-Bericht führt alle 46 Fälle; zusätzliche
    automatisierte Nachweise sind für MF-03, MF-09 und MF-17 markiert. Der Chat-Agent hat zudem einen Positivfall für
    sichtbare Dokumente. Die Aufgabe bleibt offen.
  - Teilstand 25.12.2026 (Teil 3): zusätzliche automatisierte Nachweise für MF-11, MF-12, MF-18 und MF-19 sind im
    Review-Bericht markiert. Die Aufgabe bleibt offen.
  - Teilstand 25.12.2026 (SR-B6-05): weitere automatisierte Teilnachweise für MF-24 sind im Review-Bericht markiert;
    der QA-Backlog nennt den aktuellen Status. Die Aufgabe bleibt offen.
  - Teilstand 26.12.2026 (Teil 4): weitere automatisierte Teilnachweise für MF-05, MF-07, MF-10, MF-13 bis MF-16,
    MF-20, MF-27, MF-28, MF-34, MF-36, MF-38 und MF-41 sind im Review-Bericht markiert; der Push-Hook ist zusätzlich
    als Laufzeittest abgedeckt. Alle Zuordnungen bleiben Teilnachweise; die Aufgabe bleibt offen.
  - Teilstand 26.12.2026 (Teil 5): gezielte Backend-Tests mit `@req-5.2` und Fall-Tags ergänzen Teilnachweise zu
    festgelegten Basis-Images (MF-39) sowie Workflow-Rechten und Secret-Verwendung (MF-40). Die Zuordnungen bleiben
    Teilnachweise; die Aufgabe bleibt offen.
  - Teilstand 26.12.2026 (MF-39/MF-40): Digest- und Workflow-Tests sind den Fällen zugeordnet; externe
    Workflow-Referenzen werden auf vollständige Commit-SHAs geprüft. Grenzen des Nachweises stehen im Review-Bericht.
    Die Aufgabe bleibt offen.
  - Teilstand 26.12.2026 (Teil 6): Die Plugin-Ansicht (MF-16), Dateitypen (MF-21), Trennblatt-Codes (MF-23) und
    Fehlerantworten (MF-43) haben zugeordnete automatisierte Teilnachweise; MF-27 und die Grenzen von MF-39 sind
    präzisiert. Der Hook-Test hat eine Zeitgrenze. Die Aufgabe bleibt offen.
  - Teilstand 26.12.2026 (Teil 7): Zusätzliche zugeordnete Tests prüfen den Mail-Eingang mit Anhang (MF-22) und die
    Nachbearbeitung eines ungültigen QR-Codes (MF-45), jeweils mit Positivfall. Weitere Nachweise bleiben offen.
  - Teilstand 26.12.2026 (Teil 8): Getaggte JUnit-Tests ergänzen Teilnachweise zu MF-01, MF-04, MF-06, MF-25,
    MF-29 bis MF-31, MF-33, MF-37, MF-42 bis MF-44 und MF-46. Die Übersicht nennt Tests und Grenzen; die Aufgabe
    bleibt offen, da keine Zuordnung einen Fall vollständig belegt.
  - Teilstand 27.12.2026 (Teil 9): REST-Tests mit Rollen beider Mandanten ergänzen Nachweise zu MF-02, MF-09 und MF-13;
    ein Cucumber-Szenario prüft Klassifizierungstoken bei MF-47. Die Übersicht markiert MF-13 und MF-47 als vollständig,
    nennt für MF-02 und MF-09 die verbleibenden Grenzen. 45.6 bleibt offen, bis alle Missbrauchsfälle belegt sind.
  - Teilstand 28.12.2026 (Teil 10): weitere getaggte JUnit-Regressionstests ergänzen Teilnachweise zu MF-19, MF-25,
    MF-30, MF-37, MF-43 und MF-46. Grenzen stehen in `docs/sicherheit/review-2026-12.md`; Aufgabe 45.6 bleibt offen.
  - Teilstand 28.12.2026 (Manifest-Restore): Integrationstest für die Folge «neue Tabellenschlüssel, Altformat
    ohne diese Schlüssel, neue Tabellenschlüssel» mit Wiederherstellung gegen PostgreSQL; stellt sicher, dass keine
    Protokollblattzeilen fehlen oder doppelt vorliegen. Der Test ist kein vollständiger Nachweis eines Missbrauchsfalls;
    Aufgabe 45.6 bleibt offen.
  - Teilstand 28.12.2026 (Teil 11): weitere Regressionstests mit `@req-5.2` und Fall-Tags ergänzen Teilnachweise
    für MF-09, MF-30, MF-39 und MF-42. Gegenproben mit vorübergehend gelockerten Schutzprüfungen liefen rot;
    die Schutzprüfungen wurden wiederhergestellt. Die Grenzen stehen im Review-Bericht; 45.6 bleibt offen.
  - Teilstand 29.12.2026 (Teil 12): Chat-Werkzeug vergleicht fremde und unbekannte Dokument-IDs in beiden
    Mandanten (MF-02); eine Gegenprobe mit falscher Mandantenbindung lief rot. Die Aufgabe bleibt offen.
  - Teilstand 29.12.2026 (Teil 13): Für MF-43 kam eine neue Prüfung ohne erlaubten Fall dazu; bei MF-44
    und MF-46 wurden bestehende Tests mit erlaubten Fällen und Negativfällen markiert. Grenzen der
    Teilnachweise stehen im Review-Bericht. 45.6 bleibt offen.
  - _Anforderungen: 5.2_
  - _Abhängig von: 44.2_

## Welle 46 — Behebung der Befunde
Je Befund ab Stufe `mittel` eine Aufgabe `46.<n>` mit Kennung `SR-<Bereich>-<Nr.>`, Stufe, betroffener Spec und
Anforderung, Titel ohne Angriffsweg (Entscheid Fabian 07.12.2026, E8); angelegt im PR der Review-Aufgabe, die den
Befund meldet. Ablauf nach design.md «Weg eines Befunds»: Test,
der den Befund nachstellt, Behebung, Nachprüfung durch den anderen Agenten (44.6). Aufgaben zu Befunden `kritisch` und
`hoch` gehen allen anderen Aufgaben vor.

- [x] 46.20 SR-B5-01 Abschottung der Datei-Werkzeuge (Stufe `hoch`) [Backend] [Infra]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1111, einschliesslich SR-B5-Z1.
  - Betroffen: Spec 01, Requirement 5.1 (Verarbeitung); Klartext in der privaten Befundliste (E8). Ändert die
    Behebung Betrieb oder Speicherbudget, steht das im PR unter «Offen für Fabian» (7.7).
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.5_

- [x] 46.21 SR-B5-02 Ressourcengrenzen der Verarbeitung (Stufe `mittel`) [Backend]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1041 und Ergänzungen #1092.
  - Historie: Nachprüfung vom 08.12.2026 bestanden.
  - Betroffen: Spec 01, Requirement 5.1 und 5.6; Klartext in der privaten Befundliste (E8).
  - Abgleich der Lesungen (43.14): `SR-B5-Z5` und `SR-B5-Z6` ergänzen diesen Befund (Rückfallpfad der OCR,
    Wiederholung nach Ressourcengrenzen); mit der Behebung bzw. der Nachprüfung erledigen.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.5_

- [x] 46.22 SR-B5-03 Grenzen beim Zerlegen eingehender Mails (Stufe `mittel`) [Backend]
  - Erledigt 08.12.2026: PR #1042; Nachprüfung (7.5) bestanden.
  - Betroffen: Spec 02, Requirement 1.2 und 1.3; Klartext in der privaten Befundliste (E8).
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.5_

- [x] 46.23 SR-B5-Z2 Grenzen des Anfragekörpers (`mittel`) [Backend]
  - Umgesetzt in PR #1219, nachgeprüft am 15.12.2026.
  - Betroffen: Spec 01, Req 3.6. Prüfbereich B5, ASVS V15, V5. Aus der Zweitlesung, im Abgleich der Lesungen (43.14)
    als neu eingestuft; Klartext privat (E8).
  - Ändert die Behebung den Betrieb (Eingang), steht das im PR unter «Offen für Fabian» (7.7).
  - _Anforderungen: 7.3, 7.4, 7.5, 7.7_
  - _Abhängig von: 43.14_

- [x] 46.40 SR-B8-04 Aufbewahrung des Zugriffsprotokolls beim Mandantenabbau (`hoch`) [Backend]
  - Nachprüfung (7.5) bestanden am 10.12.2026, PR #1140; Nachweis: `MandantVollexportDbTest#protokollDatenWerdenMandantengetrenntGelesenUndVerhindernVeraltetenExport`
    und `MandantAbbauTest#nichtManifestierteProtokollzeilenBlockierenDeaktivierung`.
  - Betroffen: Spec 01, Req 10.9, 10.10; Spec 03, Req 8.2, 8.3; `tech.md`, Regel 4. Prüfbereich B8, ASVS V16.
  - Ändert voraussichtlich Spec 03, Req 8.2 → im PR unter «Offen für Fabian» (7.7).
  - _Anforderungen: 7.3, 7.4, 7.5, 7.7_
  - _Abhängig von: 43.8_

- [x] 46.41 SR-B8-01 Rechte der Datenbank-Eigentümerrolle im Laufzeitbetrieb (`hoch`) [Backend] [Infra]
  - Nachprüfung 10.12.2026 (7.5): bestanden, Stand `75cf0a3a4`; Sichtkontrolle durch Fabian am selben Tag.
  - Stufe im Abgleich der Lesungen (43.14) von `mittel` auf `hoch` angehoben; senken kann nur Fabian.
  - Betroffen: Spec 01, Req 1.7, 10.3. Prüfbereich B8, ASVS V13, V16.
  - _Anforderungen: 7.3, 7.4, 7.5, 7.7_
  - _Abhängig von: 43.8_

- [x] 46.42 SR-B8-02 Prüfung der Protokoll-Hashes aus den Manifesten (`mittel`) [Backend]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1034 und Ergänzung #1095.
  - Betroffen: Spec 01, Req 10.3, 15.1, 15.5. Prüfbereich B8, ASVS V16.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.8_

- [x] 46.43 SR-B8-03 Vollständigkeitsabgleich zwischen Manifesten und Bestand (`mittel`) [Backend]
  - Behoben durch PR #1115, #1162, #1218 und #1416; Nachprüfung durch Claude am 15.12.2026 bestanden (Autor: Copilot).
  - Betroffen: Spec 01, Req 15.5. Prüfbereich B8, ASVS V14, V16.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.8_

- [x] 46.44 SR-B8-05 Schlüsselwechsel des Datenschlüssels (`tief`) [Backend]
  - Entscheid Fabian 13.12.2026: Umsetzung vor dem Go.
  - Umsetzung in PR #1346 und #1585. SR-B8-05, Schlüsselwechsel des Datenschlüssels, Stufe `tief`:
    nachgeprüft am 19.12.2026 (Claude), bestanden.
  - Betroffen: Spec 02, design.md «Verschluesselung».
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.8_

- [x] 46.60 SR-B2-01 Laufzeit und Widerruf von Tokens des PWA-Clients (`hoch`) [Backend] [Infra]
  - Nachprüfung 10.12.2026 (7.5): bestanden, Stand `75cf0a3a4`; Registerabgleich am 20.12.2026 erfolgt.
  - Betroffen: Spec 06, Req 4.9; Spec 01, Req 2.1. Prüfbereich B2, ASVS V7, V10.
  - Realm-Export und Nachrüstung für Stufe A; Nachweis gegen echtes Keycloak (`ExportKeycloak`).
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.2_

- [x] 46.61 SR-B2-02 Zugangsdaten beim Zurücksetzen und Reaktivieren (`mittel`) [Backend]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1120.
  - Betroffen: Spec 06, Req 3.10, 3.13; Spec 01, Req 2.1. Prüfbereich B2, ASVS V6.
  - _Anforderungen: 7.3, 7.4, 7.5, 7.7_
  - _Abhängig von: 43.2_

- [x] 46.80 SR-B4-01 Verfügbarkeit der Schlüsselprüfung unter Last (`mittel`) [Backend]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1070.
  - Betroffen: Spec 01, Req 2.5; Spec 03, Req 12.8, 15.1. Prüfbereich B4, ASVS V2, V6.
  - _Anforderungen: 7.3, 7.4, 7.5, 7.7_
  - _Abhängig von: 43.4_

- [x] 46.100 SR-B6-01 Absenderprüfung des E-Mail-Eingangs (`hoch`) [Backend]
  - Nachprüfung 09.12.2026 (7.5): PR #1057 bestanden. Herkunftsnachweis (PR #1112) ausgeliefert; Prüfschritte E01 bis E04 der Prüfliste Betrieb am 20.12.2026 ausgeführt, ohne Abweichung (E03 durch Tests und Testmails).
  - Code-/Testnachweis auf `main`: `MailTeileTest#absenderbestaetigungVerlangtErgebnisDesKonfiguriertenEmpfangsservers`
    und die Szenarien in `mail-eingang.feature`.
  - Betroffen: Spec 02, Req 1.2, 1.4. Prüfbereich B6, ASVS V2, V16.
  - Ändert voraussichtlich Spec 02, Req 1.4 → im PR unter «Offen für Fabian» (7.7).
  - _Anforderungen: 7.3, 7.4, 7.5, 7.7_
  - _Abhängig von: 43.6_

- [x] 46.101 SR-B6-02 Schutz des gespeicherten Zugangs der Gmail-Quelle (`hoch`) [Backend]
  - Nachprüfung (7.5) bestanden am 12.12.2026, PR #1052, #1131, #1277; Nachweis:
    `JdbcQuellenRegisterTest#gmailGeheimnisIstAnServerangabenGebundenUndAenderungenVerwerfenEs` und Szenario
    «Geänderte Serverangaben verwerfen den gespeicherten Zugang» in `quellen.feature`.
  - Betroffen: Spec 09, Req 7.1. Prüfbereich B6, ASVS V13.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.6_

- [x] 46.120 SR-B3-01 Spur der Seitenvorschau von Stapeln im Zugriffsprotokoll (`hoch`) [Backend]
  - Erledigt 08.12.2026: PR #1053; Nachprüfung (7.5) bestanden.
  - Betroffen: Spec 01, Req 10.2, 10.8; Spec 09, Req 15.1. Prüfbereich B3, ASVS V16, V8.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.3_

- [x] 46.121 SR-B3-02 Sichtregeln beim Download der Steuermappe (`mittel`) [Backend]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1116.
  - Betroffen: Spec 11, Req 6.5, 8.3; Spec 01, Req 2.32. Prüfbereich B3, ASVS V8.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.3_

- [x] 46.122 SR-B3-03 Chat-Verlauf und Sichtänderungen (`mittel`) [Backend]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1103.
  - Betroffen: Spec 02, Req 3, 5.2; Spec 01, Req 2.32. Prüfbereich B3, ASVS V8, V14.
  - _Anforderungen: 7.3, 7.4, 7.5, 7.7_
  - _Abhängig von: 43.3_

- [x] 46.123 SR-B3-Z1 Sichtumfang des Webseiten-Erfassungsschlüssels (`mittel`) [Backend]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1105.
  - Betroffen: Spec 03, Req 10.8, 10.14; Spec 01, Req 2.6. Prüfbereich B3, ASVS V8. Aus der Zweitlesung, im Abgleich
    der Lesungen (43.14) als neu eingestuft; Klartext privat (E8). Zusammenhang SR-B4-05.
  - _Anforderungen: 7.3, 7.4, 7.5, 7.7_
  - _Abhängig von: 43.14_

- [x] 46.124 SR-B3-06 Einheitliche Antworten bei ID-Abfragen (`tief`) [Backend]
  - Status: nachgeprüft am 19.12.2026 (Claude), bestanden.
  - Betroffen: Spec 11, Req 6.5; Spec 02, Req 7.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.3_

- [x] 46.140 SR-B9-01 Zwischenspeicherung von API-Antworten im Browser (`mittel`) [Backend]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1136.
  - Betroffen: Spec 01, Req 2.1, 14.6; Spec 06, Req 7.7 (Muster). Prüfbereich B9, ASVS V14.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.9_

- [x] 46.141 SR-B9-02 Aufnahmen der Offline-Warteschlange nach dem Abmelden (`mittel`) [Frontend]
  - Nachprüfung 11.12.2026 (7.5): bestanden; PR #1102.
  - Betroffen: Spec 01, Req 4.4, 4.10, 4.11. Prüfbereich B9, ASVS V14.
  - _Anforderungen: 7.3, 7.4, 7.5, 7.7_
  - _Abhängig von: 43.9_

- [x] 46.142 SR-B9-03 Zuordnung von Aufnahmen ohne Anmeldung (`tief`) [Frontend]
  - Umgesetzt in PR #1113; Nachprüfung am 20.12.2026 (Claude) bestanden.
  - Betroffen: Spec 01, Req 4.10. Prüfbereich B9, ASVS V2, V16.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.9_

- [x] 46.143 SR-B12-01 Merge-Gate: Prüfung der Kommentarurheber (`mittel`) [Infra]
  - Umgesetzt im Werkzeug-Repo, nachgeprüft am 12.12.2026.
  - Betroffen: Spec 13, Req 3.12. Prüfbereich B12, ASVS V15.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.11_

- [x] 46.144 SR-B12-02 Merge-Gate: Umfang der Schutzliste (`mittel`) [Infra]
  - Restrisiko angenommen (Fabian, 15.12.2026); keine Behebung behauptet.
  - Betroffen: Spec 13, Req 3.12. Prüfbereich B12, ASVS V15.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.11_

- [x] 46.145 SR-B12-03 Deploy: Umfang der Geheimnisse je Umgebung (`mittel`) [Infra]
  - Auflagen vom 15.12.2026 erfüllt: Umgebungsregel `main` und `v*`, keine doppelten Secrets, SHA-Pinning aktiv; Nachprüfung am 19.12.2026 bestanden.
  - Betroffen: Spec 13, Req 3.12. Prüfbereich B12, ASVS V13.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.11_

- [x] 46.146 SR-B12-04 Scan-Eingang: CI-Test und Abhängigkeitsüberwachung (`mittel`) [Infra]
  - Umgesetzt in PR #1305, nachgeprüft am 15.12.2026.
  - Betroffen: Spec 13, Req 3.12. Prüfbereich B12, ASVS V15.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.11_

- [x] 46.147 SR-B14-01 Keycloak-Ereignisse für Zugangsdaten-Änderungen (`mittel`) [Infra]
  - Umgesetzt in PR #1260; im Code nachgeprüft, Betriebsnachweis am 19.12.2026 erbracht.
  - Betroffen: Spec 13, Req 3.14. Prüfbereich B14, ASVS V16.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.13_

- [x] 46.148 SR-B7-01 Erfassung: Abgrenzung aller Belegdaten im Prompt (`mittel`) [Backend]
  - Umgesetzt in PR #1261; nachgeprüft am 15.12.2026.
  - Betroffen: Spec 01, Req 7.1; Spec 13, Req 3.7. Prüfbereich B7, ASVS V1.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.7_

- [x] 46.149 SR-B7-02 Chat: Abgrenzung gespeicherter Metadaten (`mittel`) [Backend]
  - Umgesetzt in PR #1259 und #1269; nachgeprüft im Dezember 2026.
  - Betroffen: Spec 02, Req 5.3; Spec 13, Req 3.7. Prüfbereich B7, ASVS V1.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.7_

- [ ] 46.150 SR-B11-01 Netzwerkzugriff und Dienstgrenzen (Stufe `mittel`)
  - Entscheid Fabian 19.12.2026: Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen.
    Echte Belege dürfen während der Beobachtung beginnen; die übrigen Voraussetzungen bleiben bestehen. Restrisiko bis zur Durchsetzung angenommen.
- [x] 46.151 SR-B11-02 Zugangskontrollen für Verwaltungsfunktionen (Stufe `mittel`)
  - Umgesetzt in #1551 und ausgeliefert (19.12.2026), betriebliche Nachprüfung erfolgt.
- [x] 46.152 SR-B13-01 Rollen im Wiederherstellungsverfahren (Stufe `mittel`)
  - Umgesetzt in PR #1286, nachgeprüft am 15.12.2026.
- [x] 46.153 SR-B13-02 Prüfumfang der Restore-Probe (Stufe `mittel`)
  - Umgesetzt in PR #1352 und #1406, nachgeprüft am 15.12.2026.
  - Repo-Umsetzung und Tests: unabhängiger Zählvergleich, Inhaltsprüfsummen, Manifest-Schlüssel und -Prüfung,
    Keycloak-Realm-Import sowie Bereinigung von Probe-Buckets und projektbezogenen Volumes.
  - Testnachweise und Status des lokalen Laufs: `docs/betrieb/restore-probe-lauf-2026-12.md`. Der vollständige
    Systemlauf bleibt ein separates Gate aus Spec 01, Aufgabe 31.4.
- [ ] 46.154 SR-B13-03 Löschfolgen in Sicherungskopien (Stufe `mittel`)
  - Entscheid Fabian 19.12.2026: angenommen bis zur ersten Löschung echter Daten. Bis das Verfahren steht, keine Löschung von Dokumenten oder Mandanten.
- [x] 46.155 SR-B13-04 Konfiguration der Sicherungsüberwachung (Stufe `mittel`)
  - Nachprüfung 20.12.2026 (Claude): bestanden mit Rest; Rest (Alarm nicht eigens ausgelöst) angenommen (Fabian, 19.12.2026).
- [x] 46.156 SR-B13-05 Zuordnung von Sicherungsdaten (Stufe `mittel`)
  - Umgesetzt in PR #1293, nachgeprüft am 15.12.2026.
- [ ] 46.160 SR-B7-03 Ausgabegrenze der Erfassung (`tief`) [Backend]
  - Umgesetzt; Nachprüfung am 20.12.2026 (Claude) teilweise bestanden. Rest der Stufe `tief` in
    `docs/qa-backlog.md`, nach dem Start; kein Gate für das Go.
  - _Anforderungen: 7.3, 7.4, 7.5_

- [x] 46.161 SR-B3-08 Zuordnung der Laufzeittests (`tief`) [QA]
  - Entscheid Fabian 20.12.2026: weitere Nachweise bis 31.03.2027.
  - Nach #1751: 51 von 211 Endpunkten waren konkreten Laufzeitnachweisen zugeordnet (160 Lücken). Vor Teil 2 auf
    `origin/main` waren 52 zugeordnet (159 Lücken). Teil 2 ergänzt 54 Zuordnungen; neu sind 106 von 211 zugeordnet
    (105 Lücken). Nur konkrete Laufzeitnachweise zählen; der allgemeine
    Authentifizierungslauf und Browser-Attrappen belegen keine einzelne Operation. Die Prüfung kontrolliert
    Referenzen und Anforderungstags. Weitere Nachweise bleiben bis 31.03.2027 offen.
  - Teil 3 ergänzt 16 Zuordnungen zu tatsächlich aufrufenden Laufzeittests, darunter ein neues Szenario zum
    Anlegen eines Klassifikationswerts. Neu sind 122 von 211 Endpunkten zugeordnet (89 Lücken).
  - Vor Teil 4 waren auf `origin/main` 123 von 211 Endpunkten zugeordnet (88 Lücken). Teil 4 ergänzt
    32 Zuordnungen und ein Szenario zum berechtigten und verweigerten Entfernen eines Alias;
    neu sind 155 von 211 Endpunkten zugeordnet (56 Lücken). Die Zuordnungen sind Teilnachweise.
  - Vor Teil 5 waren 155 von 211 Endpunkten zugeordnet (56 Lücken). Teil 5 ergänzt 50 Zuordnungen
    und ein Szenario zum berechtigten und verweigerten Konfigurationsvergleich; neu sind 205 von
    211 Endpunkten zugeordnet (6 Lücken). Die Zuordnungen sind Teilnachweise.
  - Teil 6 ergänzt die sechs verbleibenden Zuordnungen, darunter einen Rollenfall zur Steuerverfügbarkeit.
    Damit sind 211 von 211 Endpunkten konkrete Laufzeitnachweise zugeordnet; dies ist kein vollständiger
    Nachweis aller Rechte und Vertraulichkeitsfälle.
  - Nachprüfung 26.12.2026 (Claude, unabhängig): bestanden, 211/211; Teil 6 mit #1778.
  - _Anforderungen: 2.1, 7.4_
  - _Abhängig von: 43.3_

- [ ] 46.162 SR-B4-03 Vertrauensnetz (`tief`) [Infra]
  - Entscheid Fabian 20.12.2026: Umsetzung im nächsten Infra-Wartungsfenster; Restrisiko bis dahin angenommen.
  - _Anforderungen: 7.4, 7.6_
  - _Abhängig von: 43.4_

- [x] 46.163 SR-B6-04 Mengen und Vorrang der Eingangskanäle (`tief`) [Backend]
  - Umgesetzt. Nachprüfung 26.12.2026 (Claude): bestanden mit Rest; Platzsperre greift bei der Übernahme, nicht schon bei der SFTP-Annahme. Rest angenommen (Fabian, 26.12.2026).
  - _Anforderungen: 7.4, 7.6_
  - _Abhängig von: 43.6_

- [ ] 46.164 SR-B14-03 Protokoll der Anfragegrenzen (`tief`) [Backend] [Infra]
  - Entscheid Fabian 20.12.2026: Nachbesserung im Archiv vor dem Start, Überwachung nach dem Start.
  - Nachprüfung 20.12.2026 (Claude): teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen.
  - _Anforderungen: 7.4_
  - _Abhängig von: 43.13_

- [ ] 46.165 SR-B14-04 Protokoll bei Schreibfehler der Verweigerung (`tief`) [Backend] [Infra]
  - Entscheid Fabian 20.12.2026: Nachbesserung im Archiv vor dem Start, Überwachung nach dem Start.
  - Nachprüfung 20.12.2026 (Claude): teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen.
  - _Anforderungen: 7.4_
  - _Abhängig von: 43.13_

- [x] 46.166 SR-B2-03 PWA-Client: Rücksprungadressen (`tief`)
  - Status: umgesetzt. Nachprüfung 26.12.2026 (Claude): bestanden mit Rest; Abgleich des bestehenden Realms betrieblich zu belegen.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.2_

- [x] 46.167 SR-B2-05 Passwort-Richtlinie ohne Liste häufiger Passwörter (`tief`) [Infra] [Frontend]
  - Nachgeprüft am 24.12.2026; bestanden.
  - _Anforderungen: 7.3, 7.4, 7.5_
  - _Abhängig von: 43.2_

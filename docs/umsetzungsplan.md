# UriNet Archiv — Umsetzungsplan

**Entscheid Fabian 16.12.2026:** Kein letzter Stufe-A-Deploy. Der Restore-Lauf vom 15.12. für
`urinet` auf Stufe A genügt für den Wechsel; Zweitkopie und private Restore-Probe auf Stufe B,
Auftragsalarme sowie Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des Abschlussberichts
folgen vor den ersten echten Belegen (31.8). Bis zur Auftragsalarmierung täglich von Hand prüfen.
Bei fehlgeschlagenem B-Deploy bleiben die Eingänge geschlossen; Korrektur per PR und erneutem
Deploy, kein Rückbau auf A. Die Nachweise bleiben offen, siehe [Start echte Belege](betrieb/start-echtbelege.md).

**Nachtrag Fabian 12.12.2026:** Die neuere Planung sieht Stufe B am 18.12. ohne echte Belege vor; die
Restore-Probe ist am 16.12. vorgesehen. Echte Belege und der aktive Penetrationstest folgen erst nach Behebung
der hohen Befunde, der Test mit getrennter Testinstanz und menschlichem Prüfer. Zur gesonderten Freigabe und
den aktuellen Nachweisen siehe [Go/No-go-Unterlage](betrieb/go-no-go-18-12.md); ältere Terminangaben unten
bleiben historisch.

Stand 08.11.2026 · Grundlage: Konzept «UriNet Archiv — Konzept und Anforderungen» und die
Specs unter `.kiro/specs/`.

**17 Wellen in 5 Phasen, rund 35 Arbeitstage für die Wellen 0–12 (Spec 04, Wellen 13–16, noch nicht geschätzt). Nach jeder Phase steht ein messbares Gate;
die nächste Phase beginnt erst, wenn es erfüllt ist.**

> **Freigegeben:** Spec 01 am 08.11.2026 (PR #1, Merge `c7b83f4`) mit der eingearbeiteten Prüfung
> (Entscheide P1–P18 in Abschnitt 6). Die Werte der Dokumentarten im Seed bleiben Entwurf bis
> vor Welle 2. Specs 02 und 03 sind noch nicht geprüft.

## 1. Aufbau der Spec

| Ordner | Inhalt | Wellen | Aufwand |
| --- | --- | --- | --- |
| `.kiro/steering/` | `product.md` (Warum), `tech.md` (Stack und Regeln), `structure.md` (Ordner, Namen) | – | – |
| `.kiro/specs/01-archiv-kern/` | Phase 0 + 1: 17 Requirements, Design, Aufgaben | 0–5, 31 (Produktivbetrieb auf der bestehenden VPS, ergänzt 28.11.2026) | ca. 19 Tage (Welle 31 noch nicht geschätzt) |
| `.kiro/specs/02-abgleich-chat/` | Phase 2: 13 Requirements, Design, Aufgaben | 6–9 | ca. 10 Tage |
| `.kiro/specs/03-zweiter-mandant/` | Phase 3: 15 Requirements (10–15 ergänzt 13.11.2026: Webseiten-Schnittstelle), Design, Aufgaben | 10–12 | ca. 6 Tage (vor der Erweiterung; Aufgaben 11.6–11.13 noch nicht geschätzt) |
| `.kiro/specs/04-wissensbasis/` | Phase 4: 19 Requirements, Design, Aufgaben (Wissensbasis nach LLM-Wiki-Muster, ADR-013) | 13–16 | noch nicht geschätzt |
| `.kiro/specs/05-mandanten-konfiguration/` | Konfiguration je Mandant: 9 Requirements, Design, Aufgaben (Dokumentarten, Klassifikationen, Fristen, Regeln) | 17–18, umgesetzt nach Gate Phase 1 und spätestens vor Welle 10 (Entscheid Fabian 11.11.2026) | noch nicht geschätzt |
| `.kiro/specs/06-verwaltung-einstellungen-benutzer/` | Einstellungen, Benutzer und Rollen in der App verwalten: 9 Requirements, Design, Aufgaben (Keycloak-Dienstkonto, Benutzer, Rollen, Einstellungen; ADR-015) | 19–21, Welle 19 nach Gate Phase 1 und parallel zu 17–18, Welle 20 nach Spec 05, 17.7 | noch nicht geschätzt (27 Aufgaben bis je 3 Stunden) |
| `.kiro/specs/07-einfuehrung-hilfe/` | Einführung für neue Benutzer auf der Startseite und Benutzeranleitung «Hilfe» (Hilfe-Leiste, Seite `/hilfe`, offline): 10 Requirements, Design, Aufgaben; nur Frontend, keine Änderung an Rechten | 22–23, nach dem Merge parallel zu den übrigen Wellen (hängt nur vom bestehenden Frontend ab; vorgeschlagen 21.11.2026, entschieden mit dem Merge von Spec 07); Welle 22 Anleitung und Hilfe, Welle 23 Einführung und Abnahme (nach 22.3) | noch nicht geschätzt (13 Aufgaben bis je 3 Stunden) |
| `.kiro/specs/09-produktivimport/` | Produktivimport: 17 Requirements (0 bis 16), Design, Aufgaben (Scan-Eingang per SFTP, QR-Trennblätter, Stapel-Original, Quellenregister, Gmail-Import, Mac-Eingang, Dateinamen-Regeln, fachliche Dubletten, Vollständigkeitsbericht; ADR-016 bis ADR-019) | 27–30, Welle 27 nach dem Merge; Welle 30 (Echtbelege, Stichtag, Bestand 2026) erst nach dem Entscheid zum Start mit Echtbelegen (PR #731; entschieden 28.11.2026: Variante B) und nach Spec 01, Welle 31 | noch nicht geschätzt (Richtwert Wellen 27 bis 29 bis 23.12.2026) |
| `.kiro/specs/11-steuerunterlagen/` | Steuerunterlagen, Markierungen, Exporte und Chat (Entwurf; ADR-022) | 32–35; nach Zielbild-Merge Umsetzung erst nach Entscheid-Nachträgen in Welle 32 | noch nicht geschätzt |
| `.kiro/specs/12-startseite-personalisierung/` | Startseite pro Benutzer gestalten (Entwurf): Elemente der Schnellansicht als Favorit oder ausgeblendet, Standardlayout je Rolle, serverseitig je Benutzer und Mandant; 10 Requirements, Design, Aufgaben; keine Änderung an Rechten | 39–41, nach den Entscheiden OE-1 bis OE-7 in 39.1 | noch nicht geschätzt (14 Aufgaben bis je 3 Stunden) |
| `.kiro/specs/13-security-review/` | Security Review des ganzen Archivs: Bedrohungsmodell, Inventar der Endpunkte, 15 Prüfbereiche nach OWASP ASVS 5.0 Level 2, geplanter Sicherheits-Lauf in der CI, Befunde mit Regressionstest; 10 Requirements, Design, Aufgaben; ändert kein Produktverhalten (Entscheide Fabian 07.12.2026, E1 bis E7) | 42–46; Wellen 42–44 (Priorität 1) vor Spec 01, Aufgabe 31.8, Welle 45 vor dem Gate Phase 3, Welle 46 für Behebungen | rund 8 bis 10 Arbeitstage der Agenten und 1.5 Tage Fabian für Wellen 42–44 (Schätzung, ohne Behebungen) |

Jede Spec folgt dem Kiro-Muster: `requirements.md` (User Stories + Akzeptanzkriterien in EARS),
`design.md` (Architektur, Schnittstellen, Datenmodell, Fehler, Tests), `tasks.md` (Aufgaben mit
Rückverweis `_Anforderungen: x.y_`). Umgesetzt wird nicht mit dem Werkzeug Kiro, sondern mit
Claude Code; Einstieg ist `CLAUDE.md`.

Spec 09: Der Start einer Aufgabe richtet sich nach ihren «Abhängig von»-Angaben, nicht nach der Wellengrenze
(entschieden von Fabian am 28.11.2026).

## 2. Crew und Rollen

| Rolle | Wer | Aufgaben |
| --- | --- | --- |
| Product Owner / Reviewer | Fabian | Requirements und Design per Merge freigeben, Spec-PRs, PRs zu Gates und Aufgaben **[Fabian]** sowie PRs mit «Offen für Fabian» prüfen und mergen, Gates abnehmen, Aufgaben **[Fabian]** |
| Backend-Agent | Claude Code (Spec-Aufgaben **[Backend]**) | Quarkus, Datenbank, Worker, KI |
| Frontend-Agent | Claude Code bzw. Joel (**[Frontend]**) | Angular-PWA, WordPress-Plugin |
| Infra-Agent | Claude Code (**[Infra]**), Fabian für Zugänge und Secrets | Docker, Infomaniak, Deploy-Workflow, Sicherung |
| QA | Claude Code (**[QA]**) + Fabian | Last-, Isolations-, Sicherheits- und Abnahmetests |

Joel eignet sich für klar abgegrenzte Frontend-Aufgaben (2.7, 3.6, 4.4, 4.6, 7.4, 11.4, 11.5),
jeweils mit Review durch Fabian.

## 3. Ablauf mit Claude Code

1. Das Repository `Urinet-ch/dokumentenmanagement` (angelegt 08.11.2026) enthält `.kiro/`, `docs/` und `CLAUDE.md`.
2. Claude Code liest `CLAUDE.md`; diese bindet die drei Steering-Dateien per `@`-Import ein (Ersatz für `inclusion: always`).
3. **Requirements freigeben:** Jede Fassung von `requirements.md` kommt als PR. Freigabe = Fabian merged den PR auf `main`.
4. **Design freigeben:** ebenso per PR – das ist der wichtigste Prüfpunkt (Architektur, nicht Syntax).
5. **Tasks wellenweise:** Jede Aufgabe einer Welle bearbeitet eine eigene Claude-Code-Sitzung auf eigenem Branch; Aufgaben derselben Welle laufen parallel nach Rolle. Gemergt wird nach der Merge-Regel in `CLAUDE.md` (Entscheid Fabian 10.11.2026): Umsetzungs-PRs von Copilot merged Claude Code bei grüner CI (inkl. Secret-Scan), ohne Muss-Befund im Review und wenn unter «Offen für Fabian» nichts steht; die Auslegungen entscheidet das Review und nennt sie im Bericht an Fabian. «Offen für Fabian» heisst nur echte Entscheide (Anforderung, Rechte oder Produktverhalten ändern sich); technische Auslegungen innerhalb der Spec stehen im PR unter «Auslegungen (Review entscheidet)». Ändert ein Umsetzungs-PR `requirements.md` oder `design.md` nur nach einem schon gefallenen und datierten Entscheid von Fabian, merged ihn ebenfalls Claude Code. Spec-PRs, PRs zu Gates und zu Aufgaben **[Fabian]** sowie PRs mit «Offen für Fabian» merged Fabian; er merged nur, wenn ein PR einen **neuen** Entscheid braucht. Copilot erhält seine Aufträge von Claude Code über die Copilot CLI, in der Reihenfolge dieses Plans; die Welle ist abgeschlossen, wenn alle ihre Checkboxen in `tasks.md` auf `main` abgehakt sind.
6. Nach Welle 0, 5, 9, 12 und 16 das Gate abnehmen und in Abschnitt 6 eintragen.
7. Erkenntnisse aus Spikes (Welle 0) per PR zurück in `design.md` schreiben, bevor Welle 1 startet.

Konventionen pro Aufgabe:
- Branch `feature/<spec>-<aufgabe>-<stichwort>`, z. B. `feature/01-2.6-ocr`.
- Commit mit Verweis auf das Kriterium als `req-<x.y>`: `feat(verarbeitung): OCR mit OCRmyPDF (req-5.1)`. `A1`–`A19` bezeichnen nur die Zeilen der Rechtematrix (A15–A19 aus Spec 04, Requirement 12.1).
- PR-Beschreibung nennt die erfüllten Akzeptanzkriterien (`@req-x.y`) und die Tests dazu; Checkbox in `tasks.md` im selben PR abhaken.
- Änderungen an Requirements werden im PR ausdrücklich ausgewiesen, nie stillschweigend.
- Aufgabe gilt als erledigt, wenn die Definition of Done aus `tech.md` erfüllt ist.

Prüfungen (CI und Claude-Code-Hooks):
- **CI (GitHub Actions, Pflicht vor dem Merge):** `mvn verify` mit Cucumber, JUnit und ArchUnit (seit 13.11.2026 auf drei parallele Jobs verteilt, jede Testklasse läuft in genau einem; Entscheid Fabian; bei reinen Spec-Anpassungen nur die Spec-Prüfungen, entschieden von Fabian am 13.11.2026, tech.md «Tests und Qualität»); bestehende Liquibase-Changesets unverändert (nur neue Dateien unter `db/**`); OpenAPI und generierter Frontend-Client aktuell; jedes Akzeptanzkriterium hat ein Szenario mit `@req-x.y` oder einen Nachweis-Vermerk.
- **Claude-Code-Hooks (`.claude/settings.json` im Repo):** Es gelten die Hooks der Harness-Vorlage. Bearbeitungen unter `db/**` mit Edit oder Write fragen nach (`.claude/harness.yml`), die CI blockiert Änderungen an bestehenden Changesets (`pruefe-liquibase.sh`); keine Secret-Dateien lesen oder schreiben. Die Tests laufen in `mvn verify` und in der CI, ein Hook für Tests nach dem Bearbeiten einer Java-Datei entfällt (Entscheid Fabian 09.11.2026, Aufgabe 1.8).

## 4. Wellen, Abhängigkeiten und Aufwand

```mermaid
flowchart LR
  W0[W0 Klären<br/>3 T] --> G0{Gate 0<br/>≥18/20}
  G0 --> W1[W1 Fundament<br/>3 T] --> W2[W2 Dokumente,<br/>Ablage, OCR<br/>4 T] --> W3[W3 KI, Eingangskorb,<br/>Handy<br/>4 T] --> W4[W4 CSV, Suche,<br/>Generatoren<br/>3 T] --> W5[W5 GeBüV,<br/>Betrieb<br/>2 T] --> G1{Gate 1<br/>Belege 2026}
  G1 --> W6[W6 Mail, Embeddings,<br/>Export<br/>3 T] --> W7[W7 Chat<br/>4 T] --> W9[W9 Abnahme<br/>1 T] --> G2{Gate 2<br/>7 Fragen}
  W6 --> W8[W8 AbaNinja<br/>entfällt, E1 = nein] --> W9
  G2 --> W10[W10 Mandant VHF<br/>2 T] --> W11[W11 Schnittstelle,<br/>Plugin<br/>3 T] --> W12[W12 Abnahme<br/>1 T] --> G3{Gate 3<br/>online}
  G2 --> W13
  G3 --> W13[W13 Grundlagen<br/>Wissensbasis] --> W14[W14 Ingest,<br/>Freigabe] --> W15[W15 Suche, Chat,<br/>Lint, Export] --> W16[W16 Abnahme] --> G4{Gate 4<br/>47/50 · 14/15}
  W6 -.->|Embeddings, Hybridsuche| W15
  W7 -.->|Agent| W15
```

Spec 04 setzt Gate Phase 2 und Gate Phase 3 voraus; Welle 15 baut zusätzlich auf Embeddings, Hybridsuche
und Chat-Agent aus Spec 02 (Wellen 6–7) auf.

| Welle | Inhalt | Aufgaben | Parallel (Rollen) | Aufwand |
| --- | --- | --- | --- | --- |
| 0 | Golden-Datensatz, Spikes S3/AI, Test-Export 21.CRM, Prototyp, Stufe A vorbereiten (bestehende VPS) | 01: 0.1–0.7 | Fabian ∥ Backend ∥ Infra | 3 T |
| 1 | Gerüst, CI, Dev-Umgebung, Mandanten, Rollen, API-Tokens, Stammdaten Dokumentarten, Leitplanken, Deploy-Workflow, Stufe A einrichten und Speicherbudget messen, Profil lokal | 01: 1.1–1.11 | Infra ∥ Backend ∥ Fabian | 3 T |
| 2 | Dokumentarten, Datenmodell, S3, Upload, Aufträge, OCR, Frontend-Gerüst, Mindestversionen Handys | 01: 2.1–2.8 | Backend ∥ Infra ∥ Frontend ∥ Fabian | 4 T |
| 3 | Kontakte, Golden-Generator nach F4/F6, KI-Vorschlag, Lernen, Bestätigen, Versionen, Eingangskorb, PWA | 01: 3.1–3.8 (3.8 vor 3.2) | Backend ∥ Frontend ∥ Fabian | 4 T |
| 4 | CSV-Import, Suche, Generator-Client, Drive-Import, Entscheide vor Welle 5 (inkl. K5), Kontakte ansehen und pflegen | 01: 4.1–4.12 (4.11 und 4.12 parallel zu Welle 7, der Chat hat Vorrang, Entscheid 14.11.2026) | Backend ∥ Frontend ∥ Fabian | 3 T |
| 5 | Wechsel auf Stufe B (5.11 ersetzt durch Welle 31, 28.11.2026), Protokoll, Manifest, Prüflauf, Produktion, Sicherung, Überwachung und Monitoring-Anbindung, Verfahrensbeschreibung, Übernahme, Notfallunterlagen | 01: 5.1–5.11 | Backend ∥ Infra ∥ Fabian | 2 T |
| 6 | E-Mail-Eingang, Embeddings, Hybridsuche, Jahresexport, Hybridsuche als Standard in der PWA | 02: 6.1–6.6 (6.6 nach 01: 4.10) | Backend ∥ Frontend ∥ Fabian | 3 T |
| 7 | Werkzeuge, Agent, SSE, Chat-Oberfläche | 02: 7.1–7.4 (vor Gate Phase 1, Entscheid 14.11.2026; 9.1 bleibt an Gate Phase 1 gebunden) | Backend ∥ Frontend | 4 T |
| 8 | AbaNinja – **entfällt** (E1 = nein, entschieden 15.11.2026) | 02: 8.1–8.6 (entfallen) | – | 0 T |
| 9 | Chat-Prüfliste und Abnahme | 02: 9.1 | Fabian ∥ QA | 1 T |
| 10 | AVV, Mandant VHF/GSK, Branding, Erfassung, Altbestand | 03: 10.1–10.6 | Backend ∥ Frontend ∥ Infra ∥ Fabian | 2 T |
| 11 | Webseiten-Schnittstelle (Lesen, Erfassung, Schlüssel, Vertrag, Stream, Änderungs-Feed), Chatbot, WordPress-Plugin | 03: 11.1–11.13 (Reihenfolge nach «Abhängig von» in Spec 03 tasks.md: zuerst 11.7 und 11.6 (als neutrale Vorstufen schon vor Gate Phase 2, Entscheid 14.11.2026), dann 11.1, danach 11.2, 11.3, 11.8–11.11 und 11.4, zuletzt 11.13, 11.5 und 11.12) | Backend ∥ Frontend | 3 T (vor der Erweiterung vom 13.11.2026; 11.6–11.13 noch nicht geschätzt) |
| 12 | Bericht, Vollexport/Abbau, Isolation/Sicherheit, Einführung | 03: 12.1–12.4 | Backend ∥ QA ∥ Fabian | 1 T |
| 13 | Entscheide und Folgeänderungen, Dokumentart Wissensquelle, Fachbereich `wissen`, Seitenmodell, Sichtbarkeit, Lesen | 04: 13.1–13.6 | Fabian ∥ Backend | noch nicht geschätzt |
| 14 | Ingest, Entwurf und Freigabe, Widerspruchsschutz, Änderungen an Quelldokumenten, Oberflächen | 04: 14.1–14.6 | Backend ∥ Frontend | noch nicht geschätzt |
| 15 | Seiten-Embeddings und Suche, Chat-Werkzeuge, Analyse-Vorschlag, Lint, OKF-Export | 04: 15.1–15.5 | Backend ∥ Frontend | noch nicht geschätzt |
| 16 | Sicherheits- und Isolationstests, Prüfliste und Gate | 04: 16.1–16.2 | QA ∥ Fabian | noch nicht geschätzt |
| 27 | Entscheide E8–E13, Folgeänderungen und Rechte A25–A29, Prototyp und Spike SFTP (lokal im Heimnetz), Trennblatt-Generator, Quellenregister und Prüfsummen-Abfrage | 09: 27.1–27.6 | Fabian ∥ Backend ∥ Frontend | noch nicht geschätzt |
| 28 | Dienst `sftp`, Compose und Härtung, Weg nach aussen (Fabian, Infra-Repo), Scan-Eingang im Worker, Seitenanalyse, Trennung, Stapel-Original, Stapel in der Web-App, Rückfall E-Mail | 09: 28.1–28.12 (28.12 optional) | Backend ∥ Infra ∥ Frontend ∥ Fabian | noch nicht geschätzt |
| 29 | Quellen in Werkzeugen und Web-App, Mac-Eingang, Dateinamen-Regeln und Nachlauf, Gmail-Import, fachliche Dubletten, Vollständigkeitsbericht, Verfahrensbeschreibung, synthetischer Probelauf (Gate Probelauf) | 09: 29.1–29.10 | Backend ∥ Frontend ∥ Fabian ∥ QA | noch nicht geschätzt |
| 30 | Gate Echtbelege (nach Entscheid #731), Umstellung zum Stichtag, Import des Bestands 2026, Papier, Abschluss (Gate Abschluss, Nachweis Spec 01, 5.8) | 09: 30.1–30.5 | Fabian ∥ QA | noch nicht geschätzt |
| 31 | Produktivbetrieb auf der bestehenden VPS: Stufenwerte, Speichermessung, Schutzmassnahmen, Sicherung und Restore-Probe, Überwachung, Wechsel, Go/No-go; Leistungsmessung 31.6 auch nach Start | 01: 31.1–31.10 | Fabian ∥ Infra ∥ Backend ∥ QA | Wechsel 17.12., Go 18.12.2026 |
| 32 | Steuerunterlagen: offene Entscheide und Freigabe der Nachträge | 11: 32.1–32.3 | Fabian | noch nicht geschätzt |
| 33 | Steuerkategorien, Markierungen, Rechte und Erfassung | 11: 33.1–33.4 | Backend ∥ Frontend ∥ QA | noch nicht geschätzt |
| 34 | Steuerübersicht, Tabellenexport, Mappe und Chat | 11: 34.1–34.4 | Backend ∥ Frontend ∥ Infra ∥ QA | noch nicht geschätzt |
| 35 | Steuerbereich: Integration, Anleitung und Abnahme | 11: 35.1–35.3 | Fabian ∥ Frontend ∥ QA | noch nicht geschätzt |
| | **Total** | | | **ca. 35 T** (Wellen 0–12; Wellen 13–16 noch nicht geschätzt) |

Die Tage sind Aufwand von Fabian (Steuern, Prüfen, manuelle Aufgaben) bei Umsetzung durch
Agenten; ohne Agenten ist mit etwa dem doppelten Aufwand zu rechnen.

## 5. Zeitplan (Richtwerte, Nebenerwerb)

| Zeitraum | Phase | Wellen | Gate |
| --- | --- | --- | --- |
| Nov–Dez 2026 | 0 Klären | 0 | ≥ 18/20 zurückgehaltene Belege korrekt |
| Jan–Apr 2027 | 1 Archiv-Kern | 1–5 | alle Belege 2026 im Archiv, Prüflauf grün |
| Mai–Jul 2027 | 2 Abgleich und Chat | 6–9 | 7 Beispielfragen + ≥ 18/20 richtig mit Quelle |
| ab Etappe 2 VHF/GSK | 3 Zweiter Mandant | 10–12 | VHF/GSK-Archiv online |
| nach Gate 2 und Gate 3 | 4 Wissensbasis | 13–16 | 5 Wissensquellen, ≥ 47/50 Fussnoten belegt, ≥ 14/15 Fragen mit Seite und Quelldokument |

Spec 04 folgt nach Spec 02 und nach Spec 03 (entschieden von Fabian am 09.11.2026); Spec 01 bleibt im Umfang stabil.

Spec 09 (Produktivimport, Wellen 27–30, ergänzt 28.11.2026): Richtwerte Welle 27 vom 01.12. bis 04.12.2026, Welle 28 vom 07.12. bis 15.12.2026, Welle 29 vom 15.12. bis 23.12.2026, synthetischer Probelauf vom 28.12. bis 31.12.2026, Stichtag 01.01.2027 und Bestand 2026 bis 31.01.2027. Welle 30 mit echten Belegen beginnt erst nach dem Entscheid zum Start mit Echtbelegen (PR #731) und den dann geltenden Voraussetzungen (Spec 01, 16.15 und 16.17); bis dahin gelten die Zeitpunkte nur als Richtwert. **Geändert 28.11.2026 (entschieden von Fabian am 28.11.2026, Variante B, ADR-020):** Stichtag 01.01.2027 und Bestand bis 31.01.2027 sind entschieden (Spec 09, E7); Voraussetzung für Welle 30 sind die Gates aus Spec 01, Welle 31 (Richtwerte in `docs/betrieb/start-echtbelege.md`).

**Historische Planung 11.12.2026 (Entscheid Fabian; soweit abweichend ersetzt durch 16.12. oben):** Go und Stichtag 18.12.2026; bis 15.12. Abnahme Security Review,
synthetischer Probelauf und alle übrigen Wechsel-Gates einschliesslich Restore-Probe 31.4 abschliessen.
Schreibstopp 16.12. Am 17.12. erst letzter Stufe-A-Deploy, dann nach mindestens 24 Stunden seit dem letzten Upload
Testbestand vollständig löschen, anschliessend Stufe-B-Deploy. Die Frist ist eine harte Voraussetzung; wenn sie am
17.12. nicht erfüllt ist, werden Löschung und Stufe-B-Deploy verschoben. Die Leistungsmessung 31.6 darf nach dem
Start folgen, alle anderen Gates bleiben. Der Bestandstermin 31.01.2027 bleibt.

Plattform (P1): Wellen 1–4 laufen auf Stufe A (bestehende VPS, nur Testdaten). K5 fällt in Welle 4
(Aufgabe 4.9, Richtwert März 2027); Bestellung, Einrichtung und Wechsel auf Stufe B (Aufgabe 5.11)
liegen zu Beginn von Welle 5, vor der Übernahme der Belege 2026; bricht 1.10 ab oder tritt 16.18
später ein, rücken K5 und der Wechsel nach vorne. **Geändert 28.11.2026 (entschieden von Fabian am 28.11.2026, Variante B, ADR-020):** Es gibt keine eigene VPS; Stufe B läuft auf der bestehenden VPS, der Wechsel ist Spec 01, Aufgabe 31.7. K5 ist damit gegenstandslos. **Geändert 11.12.2026:** Wechsel geplant am 17.12.2026.

Fixpunkte: Vorstandsentscheid VHF/GSK 19.11.2026 (bestimmt E4 und den Start von Phase 3);
Jahresabschluss 2026 (Phase 1 sollte vorher die Belege 2026 enthalten, sonst Abschluss 2026
noch klassisch).

## 6. Gates und Entscheide

| Gate / Entscheid | Wann | Kriterium / Frage | Ergebnis |
| --- | --- | --- | --- |
| Gate 0 | Ende Welle 0 | Golden-Datensatz 30 Belege zum Abstimmen, 20 zurückgehalten; ≥ 18/20 zurückgehaltene in Art, Datum, Partner, Betrag korrekt (Vergleichsregeln je Feld); höchstens 1 Fehler unter Feldern mit Sicherheit ab der Schwelle (≥, Startwert 0.8, nach Req 0.9 anheben); Spikes dokumentiert | **Gate-Lauf 09.11.2026** (Lauf 2026-11-09-185812 auf dem Merge-Commit von PR #21, `2c36441`): Prompt v5 `v5-fb5c021d33fc`, Modell `google/gemma-4-31B-it`, Bildweg für Fotos, Nachbearbeitung `nb-2026-11-09`, Schwelle 0.8. Prüfteil: 20/20 Belege mit Art, Datum, Partner, Betrag richtig, 99/100 Felder, 1 Fehler mit Sicherheit ≥ 0.8, kleinste Schwelle mit höchstens 1 Fehler 0.00; Req 0.3 und 0.9 erfüllt (`docs/spikes/golden-ergebnis.md`, Abstimmungsteil und frühere Zwischenstände dort). Realitätsprüfung (Req 0.10, kein Gate-Kriterium): 20 echte Belege bestätigt; 13/20 Belege mit Art, Datum, Partner, Betrag richtig (65 %), 85/100 Felder, 12 falsche Felder mit Sicherheit ≥ 0.8 (davon 7 Belegnummern), keine Schwelle ≤ 1.0 mit höchstens 1 Fehler (Lauf 2026-11-09-191327). **Bestanden mit Auflagen A1 und A2, abgenommen von Fabian am 09.11.2026**. Spikes 0.2, 0.3, 0.4 dokumentiert (0.4 ohne Verkaufschancen, Nachexport vor Welle 4). Abnahme Gate 0 unten |
| E2 Eigenbau | Gate 0 | Eigenbau Quarkus/Angular bestätigen (Specs gehen davon aus) | **bestätigt von Fabian am 09.11.2026** |
| E3 PWA | Gate 0 | Handy zuerst als PWA (Specs gehen davon aus) | **bestätigt von Fabian am 09.11.2026** |
| K5 Server | vor Welle 5 (früher, falls 1.10 abbricht oder 16.18 später eintritt) | Grösse und Kosten der eigenen Infomaniak-VPS für Stufe B (P1) | **vorgeschlagen 12.11.2026, entschieden mit dem Merge von PR #86:** VPS Lite 4 vCPU / 4 GB / 80 GB, CHF 9.00/Mt. bei Jahresbindung; Bestellung erst zu Beginn von 5.11 nach stundenweiser Lastmessung auf einer Public-Cloud-Instanz; verfehlt die Messung die Ziele, an Ort auf 4/8/160 aufrüsten (CHF 18.00, nicht umkehrbar) (ADR-010, Nachtrag 12.11.2026). **Geändert 28.11.2026 (entschieden von Fabian am 28.11.2026, Variante B, ADR-020):** gegenstandslos, keine eigene VPS |
| E5 Papier | vor Welle 5 | Papieroriginale nach Scan vernichten? Verfahrensbeschreibung anpassen | **vorgeschlagen 15.11.2026, entschieden mit dem Merge des Spec-PR (Fabian): Nein, die Papieroriginale werden nach dem Scan nicht vernichtet, sondern aufbewahrt; das Archiv ist eine Kopie.** Folgen: Die Verfahrensbeschreibung (Spec 01, Aufgabe 5.7) braucht keine Vernichtungskontrolle und hält den Grundsatz «Original bleibt, Archiv ist Kopie» fest; die Papierablage selbst ist nicht Gegenstand des Archivs |
| Start mit Echtbelegen (PR #731) | vor Spec 09, Welle 30 | Variante A (Pilot mit Kopien), B (bestehende VPS produktiv) oder C (eigene VPS nach Spec) | **entschieden von Fabian am 28.11.2026: Variante B.** Keine zweite VPS; Bestand 2026 bis 31.01.2027 (Spec 09, E7); Gates in Spec 01, Welle 31 (ADR-020). **Entscheid 11.12.2026:** Go und Stichtag 18.12.2026, 31.6 darf nach Start folgen; übrige Gates bleiben. |
| Gate 1 | Ende Welle 5 | Belege 2026 im Archiv, Prüflauf ohne Abweichung | [offen] |
| E1 AbaNinja Basic | vor Welle 8 | Abo Basic (CHF 21/Mt.)? Nein → Welle 8 entfällt | **vorgeschlagen 15.11.2026, entschieden mit dem Merge des Spec-PR (Fabian): Nein, kein Abo; Welle 8 (Spec 02, Aufgaben 8.1–8.6) entfällt.** Folgen: Es gibt keine AbaNinja-Verbindung; Requirements 8–12 von Spec 02 bleiben als Text stehen, werden aber nicht umgesetzt (Vermerk dort); der Zahlstatus bleibt dauerhaft «unbekannt» (Spec 02, Req 3.4, Spec 05, 8.8); Kontakte kommen nur aus dem CSV-Export des 21.CRM (kein Abgleich «aus AbaNinja», Spec 01, Req 13); die Option O.1 (Rechnungen nach AbaNinja) und die Alias-Tabelle `belegnummer_alias` entfallen mit. Wer AbaNinja später doch anbindet, braucht einen neuen Entscheid und eine neue Spec-Änderung |
| Gate 2 | Ende Welle 9 | 7 Beispielfragen + ≥ 18/20 | [offen] |
| E4 VHF/GSK | nach 19.11.2026 | Archiv in Etappe 2 der Offerte O-2026-002 oder später | [offen] |
| Gate 3 | Ende Welle 12 | Archiv online, Geschäftsstelle veröffentlicht selbständig | [offen] |
| Gate 4 | Ende Welle 16 | Stichprobe 5 Wissensquellen; Belegtreue ≥ 47 von 50 Fussnoten, kein stilles Überschreiben, ≥ 14 von 15 Fragen korrekt mit Seite und Quelldokument; Isolationstest grün; Lauf manuell auf Stufe B (Spec 04, Req 18) | [offen] |

**Abnahme Gate 0** (abgenommen von Fabian am 09.11.2026)

Grundlagen: `docs/spikes/golden-ergebnis.md`, `docs/spikes/s3-object-lock.md`, `docs/spikes/infomaniak-ai.md`,
`docs/spikes/21crm-export.md`, ADR-007 (Nachtrag 09.11.2026). Kriterien: Req 0.3, 0.9, 0.10.

| Feld | Wert |
| --- | --- |
| Datum der Abnahme | 09.11.2026 (Fabian) |
| Prompt-Fassung und Hash im Gate-Lauf | v5 `v5-fb5c021d33fc`, Modell `google/gemma-4-31B-it`, Nachbearbeitung `nb-2026-11-09`, Merge-Commit PR #21 `2c36441` |
| Eingabe | OCR-Text, für Bild-Originale (Fotos) die gerenderten Seiten (K1 nur für Fotos, Bildweg Req 7.1) |
| Schwelle (Req 0.9, gilt für Req 7.6) | 0.8 (festgelegt auf dem Abstimmungsteil vor dem Gate-Lauf: `max(0.8, 0.00)`, Entscheid Fabian 09.11.2026; im Prüfteil kleinste Schwelle mit höchstens 1 Fehler ebenfalls 0.00) |
| Prüfteil: Belege mit Art, Datum, Partner, Betrag richtig | 20 / 20 (Gate: ≥ 18) |
| Prüfteil: Fehler mit Sicherheit ≥ Schwelle | 1 (Gate: ≤ 1) |
| Realitätsprüfung (Req 0.10): bestätigte echte Belege | 20 von 20 |
| Realitätsprüfung: Quote | 13/20 Belege mit Art, Datum, Partner, Betrag richtig (65 %), 85/100 Felder, 12 falsche Felder mit Sicherheit ≥ 0.8 (davon 7 Belegnummern), keine Schwelle ≤ 1.0 mit höchstens 1 Fehler (Lauf 2026-11-09-191327) |
| Gate 0 | **bestanden mit Auflagen** (Fabian, 09.11.2026). **A1 Belegnummer prüfen, ausser eigene Belege:** Die Sicherheit der Belegnummer wird in der Nachbearbeitung auf höchstens 0.7 begrenzt, ausser die Belegnummer entspricht einem Muster des Mandanten und der Mandant ist Aussteller (design.md «KI», Aufgabe 3.2). **A2 Ziel für echte Belege:** Vor der Übernahme (5.8) läuft die Realitätsprüfung erneut mit Ziel; abgestimmt wird nur auf einem Teil der echten Belege, der andere bleibt zurückgehalten. Ändert das Abstimmen Prompt, Regeln oder Parameter, ist offen, ob ein neuer Golden-Lauf nötig ist (Req 0.9, der synthetische Prüfteil ist verbraucht). Entscheid zu A2 siehe Tabelle «Entscheid», Zeile «Ziel für echte Belege» (Aufgabe 2.9, Vorschlag 15.11.2026) |

| Entscheid | Stand |
| --- | --- |
| Umstufung der Art bei eigener Art und fremdem QR-Zahlungsempfänger (statt nur Sicherheit 0) | **entschieden von Fabian am 09.11.2026**: ja – nur aus AUSGANGSRECHNUNG oder OFFERTE, nie aus LOHNABRECHNUNG (golden-ergebnis.md, Befund 3); Umsetzung im Prototyp (Aufgabe 0.5, nachschärfen) |
| K1: Bild an das Modell nur für Fotos, Volltext weiter per OCR | **entschieden von Fabian am 09.11.2026**: ja (golden-ergebnis.md, Befund 2; «nur Fotos» wird im Prototyp nachgemessen, Aufgabe 0.5) |
| Offerten: Betrag = einmaliges Total der Umsetzung | **festgelegt von Fabian am 09.11.2026** bei der Durchsicht der echten Belege (Bestätigung der Belege noch offen), für den Golden-Datensatz: der Betrag der Umsetzung zählt, eine monatliche Wartungsgebühr nicht. Verallgemeinerung auf alle Offerten bzw. Behördenschreiben und Übernahme in Prompt und design.md: **entschieden von Fabian am 09.11.2026** |
| Belegnummer bei Behördenschreiben | **festgelegt von Fabian am 09.11.2026** bei der Durchsicht der echten Belege (Bestätigung der Belege noch offen), für den Golden-Datensatz: bei einer EasyGov-Vollmacht ist die Antrags-ID die Belegnummer. Verallgemeinerung auf alle Offerten bzw. Behördenschreiben und Übernahme in Prompt und design.md: **entschieden von Fabian am 09.11.2026** |
| Abgrenzung BEHOERDE/VERSICHERUNG | **entschieden von Fabian am 09.11.2026:** Sozialversicherungen (AHV-Ausgleichskassen, IV, EO, FAK) sind BEHOERDE, auch bei Rückerstattungen und Gutschriften. UVG- und Krankentaggeld-Versicherer sind VERSICHERUNG (entschieden von Fabian am 09.11.2026). Nachtrag: Prämienrechnungen von Versicherern sind LIEFERANTENBELEG (entschieden von Fabian am 10.11.2026, F4), auch von UVG-, Krankentaggeld- und BVG-Versicherern; VERSICHERUNG bleibt für Police, Nachtrag und Kündigung (entschieden von Fabian am 11.11.2026). Regel kommt in Prompt und design.md «KI» (Aufgabe 0.5); Beschreibungsspalte in der Dokumentarten-Tabelle: **entschieden von Fabian am 09.11.2026**, Umsetzung mit Aufgabe 2.1, fliesst in den KI-Prompt |
| Object Lock: Option A / B / C (ADR-007, Nachtrag) | **entschieden von Fabian am 09.11.2026**: Option B (GOVERNANCE für Dokumente, COMPLIANCE für `manifest/`); Anpassung von Req 6.5 (sowie 6.10, 6.11, 15.4, 16.12 und Glossar (App-Schlüssel, Inhaber-Zugang) von Spec 01 sowie Req 1.5 von Spec 03) mit Aufgabe 0.6 umgesetzt (alt → neu im PR); Bucket Policy mit Deny auf `s3:BypassGovernanceRetention` in der Provisionierung als Schutz gegen Versehen und Sperrmodus von `manifest/` ab Stufe B fest COMPLIANCE, abweichend nur in Tests, lokal und auf Stufe A: **entschieden von Fabian am 09.11.2026** (ADR-007, Nachtrag) |
| E2 Eigenbau | **bestätigt von Fabian am 09.11.2026** |
| E3 PWA | **bestätigt von Fabian am 09.11.2026** |
| D8 | **entschieden von Fabian am 09.11.2026:** bewusst gestrichen («Ich möchte keine native App, nur Web-App.»); ersetzt den früheren Stand «einer Folge-Spec zuordnen, nicht streichen»; Rückverfolgung in requirements.md nachgetragen |
| Spec 04 Wissensbasis (zwölf Entscheide, Spec 04, design.md, Open Points) | **entschieden von Fabian am 09.11.2026** (alle Empfehlungen übernommen): (1) Spec 04 nach Spec 03, Wellen 13–16; (2) in `vhf-gsk` nur die sechs Standard-Seitentypen; (3) A19 der Geschäftsstelle 403, Einstellungen und OKF-Export nur `inhaber`; (4) Ingest nur für die Art `WISSENSQUELLE`, sonst 422 `KEINE_WISSENSQUELLE`; (5) Tokenbudget je Ingest 300'000, konfigurierbar; (6) Gate Phase 4: 5 Wissensquellen, ≥ 47/50 Fussnoten, ≥ 14/15 Fragen; (7) `WISSENSQUELLE` nur von Hand, KI-Vorschlag der Art bleibt Option; (8) `ueberblick` nur aus `NORMAL`-Wissen; (9) Kontextstufe: eine `NORMAL`-Seite bleibt nach `INTERN`-Ingest dauerhaft `INTERN` (`STUFE_STEIGT`), akzeptiert; (10) ein offener Ingest je Mandant, akzeptiert; (11) Monatsbudget der Wissensbasis 1'000'000 Tokens je Mandant, konfigurierbar; (12) neue Fehlercodes per Folge-PR in die Code-Liste von Spec 01. Einziger offener Punkt: [offen: Umgang mit Seitenversionen, die auf einem gelöschten Dokument beruhen (revDSG) – Entscheid in der Spec zur Löschfunktion] (Spec 04, Req 15.5) |
| Modell der Erfassung (ADR-006, Nachtrag 09.11.2026) | **entschieden von Fabian am 09.11.2026**: `archiv.ki.erfassung-modell=google/gemma-4-31B-it` (Gate 0), `archiv.ki.chat-modell` bleibt `mistralai/Mistral-Small-4-119B-2603` für Chat (Spec 02) und Wissensbasis (Spec 04), bis Gate 2 bzw. Gate 4 messen; ein anderes Erfassungsmodell erst nach neuem Golden-Lauf (design.md «KI») |
| Freigabe ADR-001 bis ADR-012 (per Merge) | **ADR-001 bis ADR-011 freigegeben** per Merge von PR #23 (Gate 0, Fabian, 09.11.2026); ADR-012 per eigenem Merge (nicht Teil von 0.6), ADR-013 mit Spec 04 (Aufgabe 13.1) |
| Entscheide vor Welle 5 (Aufgabe 4.9, Kennungen 4.9-E1 bis 4.9-E7, nicht zu verwechseln mit den Konzept-Entscheiden E1–E5) | **vorgeschlagen 12.11.2026, entschieden mit dem Merge von PR #86** (Spec 01; tasks.md 4.9). **4.9-E1 Zeitstempel:** Hauptdienst TSA der Swiss Government PKI (BIT, ZertES-qualifiziert, ohne Anmeldung, geduldete Nutzung ohne formelle Anfrage), jedes Manifest zusätzlich bei einem zweiten RFC-3161-Dienst (FreeTSA; Sectigo als Option), Erneuerung über die Hash-Kette (Req 15.2, 15.3, 15.11, 15.12, Ausnahme in 16.7). **4.9-E2 Zweitkopie:** bestehendes Hostpoint-Webhosting, restic nur anhängend, Ausdünnen nur von Hand, Zuwächse des Buckets nie ausgedünnt; Rückfall cloudscale.ch (Req 16.2, ADR-008). **4.9-E3 Rhythmus der Restore-Probe:** monatlich plus von Hand nach Änderungen, Alarm rot oder älter als 35 Tage (Req 16.3, 16.25). **4.9-E4 Schlüsselweg:** Probe-Schlüssel nur auf der Stufe-B-VPS, Runner sieht nur Chiffrat (Req 16.8, 16.23). **4.9-E5 Sperren im Probe-Bucket:** ja, Stufe P mit höchstens 1 Tag, nur in `deploy/probe/`, Kappung beim Wiederherstellen nur beim Präfix der Probe (Req 16.24, 16.27). **4.9-E6 Zugriffsprotokoll:** später von `aufbewahren_bis` (pflichtige oder gesperrte Dokumente) und Geschäftsjahresende + 10 Jahre, keine Pseudonymisierung, Benutzerverzeichnis (Req 10.9, 10.10). **4.9-E7 K5:** siehe oben; Messung mit eigenem Mess-Mandanten, Budget nach Plattform; Speicherabbrüche durch manuelle Eingriffe zählen nicht für 16.18. Offen [Fabian] bis zum Haken von 4.9: schriftliche Zusage von Hostpoint, Paket und Platz, eigene FTP-Konten für die Website-Deploys, Konto der Zweitkopie (eigenes Konto ohne Websites bevorzugt) |
| Buckets der Stufe A (Req 6.11, ADR-002/-004/-010, Nachtrag 09.11.2026) | **entschieden von Fabian am 09.11.2026** (Option A): Präfix `archiv.ablage.bucket-praefix`, Standard `urinet-archiv-`, Stufe A `urinet-archiv-a-`; Dokumente unter `archiv/` auf Stufe A höchstens 1 Tag gesperrt (`archiv.ablage.max-sperrfrist=P1D`, GOVERNANCE); Startabbruch ab Stufe B bei Höchstfrist oder Präfix der Stufe A; beim Wechsel (5.11) Test-Buckets frühestens 1 Tag nach dem letzten Upload mit dem App-Schlüssel ohne Bypass-Header leeren und löschen |
| Webseiten-Schnittstelle (Spec 03, Requirements 10–15, ADR-014; Kennungen E-A bis E-D, nicht zu verwechseln mit den Konzept-Entscheiden E1–E5) | **entschieden von Fabian am 13.11.2026** (Auftrag: Archiv über eine API in eine andere Webseite einbinden, zuerst die VHF/GSK-Webseite). **E-A Erfassung «beides»:** Web-App bleibt; zusätzlich Erfassung über die Webseite (Upload nur als Bytes, Status, Eingangskorb bestätigen, Metadaten ändern mit `If-Match`, veröffentlichen/zurückziehen); kein Löschen, «entfernen» = zurückziehen, physisches Löschen nach Spec 01, 9.9. **E-B neutrale Server-API:** `/public/v1` als versionierter OpenAPI-Vertrag für jede Webseite, Webseiten-Schlüssel je Mandant und Webseite statt Site-Key `wordpress`, nur serverseitig, CORS zu, Breaking Changes nur mit `/public/v2`, Parallelbetrieb, Abkündigung über Header. **E-C drei Zugriffsstufen** `oeffentlich` < `mitglieder` < `vorstand`; die Webseite meldet die höchste Stufe der Person. **E-D Dateien gemischt:** öffentlich vorsignierte URL (≤ 5 Min.), `mitglieder`/`vorstand` als Stream über den Webseitenserver, speicherschonend und begrenzt (429). **Vorgeschlagen 13.11.2026, entschieden mit dem Merge dieses PR:** getrennte Lese- und Erfassungs-Schlüssel mit höchster Stufe, Rotation mit Überlappung, optionale Absender-Einschränkung; Idempotenz über eine Referenz der Webseite; Änderungs-Feed statt Webhooks; Grenzen je Schlüssel; Problem Details auch öffentlich; Klassifikation `verband`; Fundstelle (Seite) in Treffern; Parallelbetrieb einer alten Hauptversion mindestens 6 Monate; Prüf-Cache für Webseiten-Schlüssel (Abweichung von «kein Cache», Spec 01, 2.5) und `gueltig_bis` nach Rotation (Abweichung von «kein Ablauf», Entscheid vom 10.11.2026, nur für Webseiten-Schlüssel); Bearbeiter der Webseite im Benutzerverzeichnis; in der Erfassung zusätzlich Liste, Datei ansehen und Wiederholen, aber kein Verwerfen (löscht Dateien); Dokumentseite, Umleitung alter Links und feste Antwortfelder ohne Seiten-URLs; Filter nur bis zur Stufe. Offen bleiben: Bulletin-Erschliessung bis Fachbericht, Aufbewahrung der Chat-Fragen (30 oder 90 Tage), Zeitpunkt (Etappe 1 der Webseite will die Suche schon Dezember/Januar, Spec 03 setzt Gate Phase 2 voraus; E4 nach dem 19.11.2026) |
| Mindestversionen der Handys (Aufgabe 2.8, Req 4.1) | **entschieden von Fabian am 13.11.2026**: nur die aktuelle Hauptversion von iOS (Safari) und das aktuelle Chrome auf Android; ältere Versionen werden nicht unterstützt und nicht geprüft. |
| Spec 02 Welle 6 vor Gate Phase 1 | **entschieden von Fabian am 13.11.2026**: Fokus auf Funktionen für die Benutzer – Welle 6 (E-Mail-Eingang 6.1, Embeddings 6.3, Hybridsuche 6.4, Jahresexport 6.5) wird vor Gate Phase 1 entwickelt; Gate Phase 1 bleibt Bedingung für den produktiven Betrieb; Welle 7 (Chat) folgte zunächst nach Plan und ist seit 14.11.2026 ebenfalls vorgezogen (Zeile unten). Betriebsaufgaben (5.2-Rest, 5.5, 5.11) werden dafür zurückgestellt. |
| Spec 02 Welle 7 vor Gate Phase 1 und Entscheide zum Chat (Spec 02, 7.1–7.4; design.md «Vertrag Welle 7») | **entschieden von Fabian am 14.11.2026** («priorisiere vor allem die Chat-Funktionen als nächstes»): Welle 7 (7.1–7.4) wird wie Welle 6 vor Gate Phase 1 entwickelt; Gate Phase 1 bleibt Bedingung für den produktiven Betrieb mit echten Belegen (Spec 01, Req 16.17), 9.1 (echter Lauf der Chat-Prüfliste) bleibt an Gate Phase 1 gebunden. **(1) `kennzahl`:** Liste der Arten je Mandant als Konfiguration (Übergang bis Spec 05); `urinet`: Einnahmen = `AUSGANGSRECHNUNG`; Ausgaben = `LIEFERANTENBELEG`, `QUITTUNG`, `LOHNABRECHNUNG` nur Monatsabrechnungen (`periode` JJJJ-MM), `BEHOERDE`; `OFFERTE`, `VERSICHERUNG` und Lohnausweise zählen nicht. **(2) `vollstaendigkeit`:** Übergangsquelle jetzt – Port `Lueckenbericht` mit drei Regeln je Mandant als Konfiguration (Nummernfolge der Ausgangsrechnungen `^(?<jahr>\d{4})-(?<nr>\d{3})$`, Lohnabrechnung je Monat, Kontoauszug je Monat), später durch Spec 05, 17.6 ersetzt. **(3) Chat-Zugang:** alle vier Rollen (`inhaber`, `mitarbeiter`, `treuhaender`, `geschaeftsstelle`) mit dem Recht wie A2; Werkzeuge filtern nach A2–A4; jeder sieht nur seine eigenen Gespräche, auch der Inhaber keine fremden. **(4) Zugriffsprotokoll:** `dokument_zeigen` schreibt `ANZEIGEN` mit Benutzer, Rolle und Kanal Chat; eine unsichtbare ID wie REST `VERWEIGERT` (Spec 01, Req 10.7). **Vorgeschlagen 14.11.2026, entschieden mit dem Merge des Spec-PR:** der Vertrag für 7.1–7.4 (Spec 02 design.md «Vertrag Welle 7»), Verbrauch des Chats mit Zweck `CHAT` nur protokolliert wie `SUCHE`, Dateiname nicht an das Sprachmodell (Spec 01, Req 3.13). |
| Postfach des E-Mail-Eingangs (Spec 02, 6.2) | **entschieden von Fabian am 13.11.2026**: `archiv@urinet.ch` liegt bei Hostpoint statt bei Infomaniak (Schweizer Anbieter, Daten bleiben in der Schweiz). |
| Mail-Versand und Alarm-Empfänger in prod (Spec 01, 5.6) | **entschieden von Fabian am 14.11.2026**: Versand über Hostpoint mit dem Postfach `archiv@urinet.ch` (`asmtp.mail.hostpoint.ch`, Port 587, STARTTLS, Anmeldung); Passwort als GitHub-Secret `ARCHIV_SMTP_PASSWORT`, Empfänger je Mandant als GitHub-Variable (`ARCHIV_ALARM_EMPFAENGER_URINET`), nicht im Repo. |
| Ziel für echte Belege (Auflage A2 aus Gate 0, Aufgabe 2.9, Req 0.10) | **entschieden von Fabian am 15.11.2026**, **vorgeschlagen 15.11.2026, entschieden mit dem Merge des Spec-PR:** (1) **Aufteilung:** die echten Belege 2026 je etwa zur Hälfte in einen Abstimm-Teil (Prompt, Regeln, Parameter) und einen zurückgehaltenen Prüfteil (nur Abnahme, nie zum Abstimmen angesehen); Zuteilung per Zufall mit festem Seed, stratifiziert nach Dokumentart (jede Art in beiden Teilen), Zuordnung als Liste der Dokument-IDs ausserhalb des Repositorys, nie im Repository, Verwahrung bei Fabian. (2) **Änderungen aus dem Abstimmen:** nur Regeln, die Sicherheiten senken (wie A1, mehr Handprüfung), brauchen keinen neuen Golden-Lauf nach Req 0.9; jede Änderung an Prompt oder Parametern verlangt vor der Übernahme einen neuen Lauf. (3) **Zielwerte:** wie beim bestandenen Gate 0 (Zeile Gate 0: «≥ 18/20 zurückgehaltene in Art, Datum, Partner, Betrag korrekt», «höchstens 1 Fehler unter Feldern mit Sicherheit ab der Schwelle»), gemessen auf dem zurückgehaltenen Teil; der Lauf auf dem zurückgehaltenen Teil muss nach dem Abstimmen, mit den dann geltenden Änderungen an Prompt und Parametern, wiederholt worden sein; Voraussetzung von 5.8. **Anzahl (Fabian, 16.11.2026):** etwa 50 echte Belege 2026 für Urinet, also Prüfteil rund 25. **Umrechnung** (vorgeschlagen 16.11.2026, entschieden mit dem Merge): gleicher Anteil wie Gate 0, mindestens 23/25 (≥ 90 %); «höchstens 1 Fehler unter Feldern mit Sicherheit ab der Schwelle» bleibt; bei abweichender Zahl derselbe Anteil, aufgerundet |
| Hybridsuche als Standard (Spec 02, Aufgaben 6.4 und 6.6, Req 2.7; Spec 01, Req 14.3) | **entschieden von Fabian am 14.11.2026** («Hybrid wird Standard»): In der Web-App ist jede Suche mit Suchbegriff hybrid, mit höchstens den 30 besten Treffern, ohne Blättern und ohne Gesamtzahl; die Volltextsuche bleibt als Rückfall (`degradiert`, Req 2.3) und als ausdrücklich gewählter Modus mit dem bisherigen Verhalten. Die Umstellung der PWA ist die eigene Aufgabe 6.6 nach Spec 01, 4.10. **Vorgeschlagen 14.11.2026, entschieden mit dem Merge des Spec-PR:** ohne Suchbegriff und bei Sortierung nach Datum Volltext; der Rückfall zeigt höchstens 30 Volltexttreffer in derselben Form; in der API gilt ohne `modus` weiterhin `volltext`. |
| Kosten der Hybridsuche (Spec 02, Req 2.8) | **entschieden von Fabian am 14.11.2026** («Nur protokollieren»): Jede Hybridsuche zählt in `ki_verbrauch` mit Zweck `SUCHE` und erscheint in den Auswertungen nach Zweck; kein Limit, kein Budget. |
| Spec 03: neutrale Vorstufen vor Gate Phase 2 | **entschieden von Fabian am 14.11.2026** («Neutrale Vorstufen jetzt»): 11.6 (Vertrag und Versionierung `/public/v1`) und 11.7 (Webseiten-Schlüssel) werden vor Gate Phase 2 und vor dem Zuschlag VHF/GSK entwickelt, nur mandantenneutral (keine Domain VHF/GSK, kein Seed `vhf-gsk`, keine Dateiauslieferung 11.8, kein Feed 11.9, keine Erfassung 11.10). Welle 10, 11.1–11.5, 11.8–11.13 und Welle 12 bleiben an Gate Phase 2, Zuschlag und E4 gebunden. **Erweitert am 16.11.2026 (entschieden von Fabian, «Webseiten-Anbindung inkl. Chat wichtiger»):** zusätzlich werden die Backend-Aufgaben 11.1, 11.2, 11.3, 11.8 und 11.9 vorgezogen, nur mandantenneutral (Urinet bzw. Testmandanten, kein Seed `vhf-gsk`, keine Domain, keine Erfassung 11.10); das WordPress-Plugin (11.4, 11.5) entsteht in einem eigenen Repository. Welle 10, 11.10–11.13 und Welle 12 bleiben an Gate Phase 2, Zuschlag und E4 gebunden. O.3 (MCP-Server) entfällt (Entscheid Fabian 18.11.2026; keine Weitergabe von Archivinhalten an Cloud-Modelle). |
| Kontakte ansehen und pflegen (Spec 01, Req 17, Aufgaben 4.11 und 4.12) | **entschieden von Fabian am 14.11.2026** (nach dem ersten CSV-Import mit Adressen): neue Seite «Kontakte» mit Liste (Suche, Blättern) und Detail für die Rollen mit Partnerauswahl (A6), Ändern nur mit A12; falsche oder doppelte Kontakte werden zusammengeführt (Dokumente, Verkaufschancen und Verweise wandern zum Ziel, Protokolleintrag) bzw. als inaktiv markiert, nie gelöscht; inaktive erscheinen nicht in der Partnerauswahl; die Detailansicht zeigt Stammdaten und die Dokumente nach der Rechtematrix 2.6. Parallel zu Welle 7, der Chat hat Vorrang. Zusammenspiel mit Import und Abgleich: vorgeschlagen 14.11.2026, entschieden mit dem Merge des Spec-PR. |

Entscheide aus der Prüfung von Spec 01 (im Prüfbericht E1–E18; hier P1–P18, damit sie nicht
mit den Konzept-Entscheiden E1–E5 oben verwechselt werden). Alle **entschieden 08.11.2026, wie empfohlen**;
P1 am 08.11.2026 von Fabian **geändert** («Zuerst mit der vorhandenen VPS starten»); P2 am 09.11.2026 von Fabian **geändert** (Option B); P19 am 08.11.2026 von Fabian
**ergänzt** (lokales Modell, eng begrenzt); P20–P22 am 09.11.2026 und P23 am 18.11.2026 von Fabian zu Spec 04 **ergänzt** (Wissensbasis, ADR-013):

| Nr. | Thema | Entscheid | Noch offen |
| --- | --- | --- | --- |
| P1 | Zielplattform | **geändert 08.11.2026:** zwei Stufen mit gleichem Muster (Traefik, Bundle-Deploy, Compose-Policy) + Public-Cloud-Projekt nur für Object Storage (unverändert). **Stufe A** ab Welle 1 auf der bestehenden Infomaniak-VPS: nur Test- und anonymisierte Daten, API und Worker in einem Container, keine Leistungsziele, Sicherung nur als Funktionstest. Speicherbudget zuletzt geändert 12.12.2026 auf gleichzeitig höchstens 3040 MiB / 1.7 CPU, API 1024 MiB (#1202); zuvor 2400 MiB / 1.7 CPU (11.12.2026) und 2048 MiB / 1.5 CPU (27.11.2026). **Stufe B** Produktivbetrieb auf derselben VPS nach den Gates aus Spec 01, Welle 31 (Variante B, ADR-020); keine eigene VPS (Req 16.15, 16.17, 16.28–16.31). Auch dort gilt das Budget von 3040 MiB / 1.7 CPU und API 1024 MiB (Req 16.30) | – |
| P2 | Unveränderbarkeit | **geändert 09.11.2026 (Option B, ADR-007, Nachtrag 09.11.2026):** Object Lock GOVERNANCE für Dokumente unter `archiv/`, COMPLIANCE fest für `manifest/`; der App-Schlüssel hat technisch das Bypass-Recht, die Anwendung setzt den Bypass-Header nie (Req 6.5); Inhaber-Zugang offline (Req 6.10, 16.12); RFC-3161-Zeitstempel Pflicht. Bisher: App-Schlüssel ohne Bypass, Bypass-Schlüssel offline, COMPLIANCE nur als Rückfall | – (Zeitstempeldienst vorgeschlagen 12.11.2026, entschieden mit dem Merge von PR #86: TSA der Swiss Government PKI plus zweiter Stempel, Abschnitt 6) |
| P3 | Rollen | eng: `mitarbeiter` erfasst, liest `NORMAL` und eigene `PERSONAL`; nur `inhaber` bestätigt, ändert Vertraulichkeit, verwirft; `INTERN` nur `inhaber`/`treuhaender`; `treuhaender` liest `PERSONAL`; gilt für Mandant `urinet`, `geschaeftsstelle` (Mandant 2) nach Matrix; Matrix Rolle × Aktion in Req 2 | – |
| P4 | Sicherung Belegdateien | Datenbank (inkl. Keycloak, Realm) und Bucket; Zweitkopie bei zweitem Schweizer Anbieter; über GitHub Actions (Muster `maintenance`), Server verschlüsselt vorher asymmetrisch; Ausnahme in Req 16.7; Restore-Probe automatisiert inkl. Dateien und Anmeldung | Anbieter vorgeschlagen 12.11.2026, entschieden mit dem Merge von PR #86: Hostpoint-Webhosting (Abschnitt 6); offen [Fabian]: schriftliche Zusage von Hostpoint, Platz, eigene FTP-Konten (Aufgabe 4.9) |
| P5 | Anmeldung | Keycloak bleibt, auf der VPS aus P1, nach P4 gesichert | – |
| P6 | Dokumentarten | Tabelle aus dem Konzept als `backend/src/main/resources/seed/urinet/konfiguration.json`, Test gegen die Tabelle, Attribut `gesetzliche_pflicht` | **entschieden von Fabian am 10.11.2026**: Werte wie im Seed-Entwurf, nur `OFFERTE` ohne `gesetzliche_pflicht` (10 Jahre ohne Sperre); `NORMAL` nur für `OFFERTE` und `PROJEKTDOKUMENT`; `VERTRAG` bleibt `PERSONAL` (Kundenverträge per A8 auf `NORMAL`), 11 Arten (Aufgabe 1.7) |
| P7 | Belegnummer | eindeutig je Mandant und Art nur bei eigenen Arten; Fremdbelege nur Warnung; Generator idempotent bei gleicher SHA-256 (200 + vorhandene ID), Konflikt → `archiv-konflikt/` | – |
| P8 | Dublette | Ergebnis pro Datei `DUBLETTE` mit `vorhandenId` (ohne Leserecht nur «bereits vorhanden»); PWA und Drive-Import werten als übertragen | – |
| P9 | Drive-Import | Token-Scope `import`; Office, `.eml`, ZIP in Phase 1 ausgeschlossen und gemeldet; PDF/A darf Signatur verlieren, sonst Original mit `pdfa_fehlt`; Import in den Eingangskorb | – |
| P10 | Korrekturbeispiele | deterministische Vorauswahl über IBAN, UID, E-Mail, Swiss-QR-Code, Belegnummer-Muster, sonst die 5 neuesten | – |
| P11 | Gate 0 | Vergleichsregeln je Feld, 30/20 aufgeteilt, ≥ 18/20, ≤ 1 Fehler bei Sicherheit ab der Schwelle (≥, Startwert 0.8, nach Req 0.9 anheben), Swiss-QR-Code deterministisch, Korrekturquote als Kennzahl, «genau 10» je Kategorie | – |
| P12 | Fristablauf | Löschfunktion später (erste Frist 2036); jetzt `gesetzliche_pflicht`, WORM nur bei «ja»; Sperrvermerk und Auskunft später | – |
| P13 | Handy-Original | Rohaufnahme als Original, Zuschnitt als Arbeitsfassung; ohne erkannte Kanten ganzes Bild | – |
| P14 | Rückverfolgung | Req 16 als «ohne Konzept-ID» gekennzeichnet | – (D8 bewusst gestrichen, entschieden von Fabian am 09.11.2026: nur Web-App; Rückverfolgung in requirements.md) |
| P15 | Domains | `archiv.apps.urinet.ch`, `archiv-auth.apps.urinet.ch` | – |
| P16 | Tests | BDD nach Blueprint: Cucumber-Features mit Tag `@req-x.y`, JUnit für Unit-Tests | – |
| P17 | Notfallzugang | versiegelte Notfallunterlagen ausserhalb des Systems (neues Kriterium in Req 16); Notfallablauf für den Treuhänder in der Verfahrensbeschreibung; bis Welle 5 | – |
| P18 | AVV KI | Spike AI Services hält Speicherung und Training fest; AVV unter `docs/vertrag/` | – |
| P19 | Lokales Modell (08.11.2026) | **neu 08.11.2026:** Profil `lokal` (ADR-012): Sprachmodell in LM Studio nur auf dem Entwicklerrechner, nur an `localhost`; erlaubt für Entwicklung, Prompt-Vorarbeit und echte Belege, die den Rechner nicht verlassen; nicht für Gate 0, Golden-Lauf, Abnahmen, CI, Stufe A/B und Produktion; Startprüfung der KI-Basis-URL (Req 16.20–16.22, Aufgaben 0.5 und 1.11); Startmodell Mistral Small 3.2 24B, weil Mistral Small 4 nicht belegt in 64 GB läuft (trägt seit Gate 0 nur für den Chat; Erfassung: gemma-4-31B-it, ADR-012, Nachtrag 09.11.2026); Embeddings und Reranker lokal als Stub; Ergebnisse kein Nachweis für Infomaniak | Durchsetzung von `strict` in LM Studio (nicht dokumentiert, in 1.11 prüfen und im README festhalten); Schema-Features (`anyOf`, #103); [offen: lokales Modell für die Erfassung – Entscheid vor Welle 3] |
| P20 | Pflege der Wissensbasis (09.11.2026) | **neu 09.11.2026:** Die KI schreibt nur Entwürfe; wirksam wird eine Änderung erst, wenn der `inhaber` bzw. im Mandanten `vhf-gsk` die `geschaeftsstelle` sie einzeln nach angesehenem Diff freigibt (A17; Spec 04, Req 6; ADR-013) | Seitenversionen gelöschter Dokumente (revDSG), siehe Entscheid «Spec 04 Wissensbasis» oben |
| P21 | Quelle der Wissensbasis (09.11.2026) | **neu 09.11.2026:** Dokumentart `WISSENSQUELLE` ohne gesetzliche Pflicht, auf demselben Erfassungsweg wie andere Dokumente (Spec 04, Req 1) | – |
| P22 | Zeitpunkt Spec 04 (09.11.2026) | **neu 09.11.2026:** Spec 04 nach Spec 02 und Spec 03 (Wellen 13–16); Spec 01 bleibt im Umfang stabil | – |
| P23 | Lokale Erarbeitung und Import (18.11.2026) | **neu 18.11.2026** (Spec 04, Req 19): (1) Ein lokales Modell darf mit allen Quellen ausser Personendaten arbeiten, Cloud-Modelle nur mit `NORMAL` ohne Personendaten auf Verantwortung des Inhabers, `INTERN` und `PERSONAL` nie; (2) Quellen per SHA-256 zugeordnet, kein Quellen-Export; (3) Übertragung per Upload eines ZIP in der Web-App plus Offline-Prüfwerkzeug, kein Import per API-Token. Aufgaben 15.6 bis 15.8 (Welle 15) | 19-a bis 19-c (Spec 04, design.md, Open Points) |

Offene Klärungen aus dem Konzept: K1 Bildeingabe (Spike AI Services, Aufgabe 0.3, Req 0.5), K2 Zeitbudget, K3 Treuhänder
(Aufgabe 5.7), K4 21.CRM-Export (Aufgabe 0.4), K5 Servergrösse und -kosten (vor Welle 5; vorgeschlagen 12.11.2026, entschieden mit dem Merge von PR #86, VPS Lite 4/4/80, siehe Abschnitt 6 und P1).

## 7. Risiken

| Risiko | Wirkung | Massnahme |
| --- | --- | --- |
| KI-Erkennung unter 18/20 | Phase 1 bringt weniger Zeitersparnis | Prompt und Beispiele verbessern; sonst Vorschläge nur für Art/Partner, Rest manuell |
| Echte Belege schlechter erkannt als synthetische (Realitätsprüfung Gate 0: 13/20, 12 sichere Fehler) | weniger Zeitersparnis, mehr Korrekturen im Eingangskorb | Bestätigung durch Menschen bleibt Pflicht (ADR-006); Auflagen A1 (Belegnummer prüfen, ausser eigene Belege) und A2 (Ziel für echte Belege vor 5.8), Abschnitt 6 |
| Infomaniak zieht `google/gemma-4-31B-it` zurück oder ändert es | Erfassung ohne Gate-Nachweis | Modellliste vor jedem Deploy prüfen (Name, `is_beta`); bei Ankündigung neuer Golden-Lauf mit einem anderen Modell (Req 0.3, 0.9), bis dahin weiter mit Vorschlägen und Bestätigung durch Menschen (ADR-006) |
| Object Lock pro Objekt nicht verfügbar | zweistufige Ablage nicht möglich | Rückfall: getrennte Buckets `…-eingang` (ohne Sperre), `…-archiv` (Standard-Aufbewahrung) und `…-ablage` für Arten ohne `gesetzliche_pflicht` (design.md) |
| Kein S3-Schlüssel ohne Bypass-Recht (eingetreten, Spike 0.2 [T 6b–7g]) | GOVERNANCE schützt Dokumente nur gegen Fehler der App und Versehen, nicht gegen einen gestohlenen App-Schlüssel | Option B (09.11.2026; ADR-007, Nachtrag): COMPLIANCE fest für `manifest/`, die Anwendung setzt den Bypass-Header nie (Req 6.5); Manipulation fällt über Manifest und Prüflauf auf, Wiederherstellung aus der Zweitkopie, soweit der Stand dort gesichert ist (ADR-008) |
| Zeitstempel nicht von Anfang an | Speicherzeitpunkt nicht belegbar, nicht nachholbar | Zeitstempeldienste vor Welle 5 gewählt (4.9-E1), kein produktives Archivieren ohne Zeitstempel |
| Hauptdienst (TSA der Swiss Government PKI) fällt aus, wird für Private eingestellt oder kostenpflichtig; Nutzung ist nur geduldet, ohne Zusage und Support | Tage ohne qualifizierten Stempel; ein Stempel lässt sich nicht nachholen | Jedes Manifest zusätzlich beim zweiten Dienst gestempelt, der dann massgeblich wird (Req 15.3, 15.11); Ersatz in die Liste aufnehmen (Offerte SwissSign oder Swisscom); Alarm bei fehlendem Manifest (15.8) |
| Zeitstempel veralten (Gültigkeit der TSA-Zertifikate, Algorithmen) | Speicherzeitpunkt nach Jahrzehnten nicht mehr belegbar | Erneuerung über die Hash-Kette mit `.sig`, `.tsr` und Prüfdaten des Vortags (Req 15.2, RFC 4998); Zertifikatskette und OCSP/CRL mitarchiviert; Lücken als Fehler im Prüfwerkzeug (15.12) |
| Konto- oder Anbieterverlust | Verlust des Archivs; die Papieroriginale bleiben nach E5 erhalten, die Wiedererfassung wäre aufwendig | Zweitkopie bei zweitem Schweizer Anbieter (Hostpoint, unabhängig von Infomaniak), Restore-Probe inkl. Dateien (P4) |
| Hostpoint lehnt die Nutzung des Webspace für das Backup ab (AGB Ziff. 2.2.2) | keine Zweitkopie zum Preis von CHF 0 | schriftliche Zusage vor Welle 5 (4.9); sonst Rückfall cloudscale.ch Object Storage mit Object Lock (CHF 1–6/Mt.) |
| Geleakter FTP-Zugang mit Vollzugriff, gestohlener Workflow-Schlüssel oder kompromittiertes Hostpoint-Konto (PHP der Websites, Deploy-Schlüssel, Control Panel) | Zweitkopie gelöscht bzw. Webspace durch Anhängen gefüllt; über das Konto lassen sich `authorized_keys` und rclone umschreiben und damit das Anhängen-only aufheben | Website-Deploys auf eigene FTP-Konten mit festem Verzeichnis (4.9); Zweitkopie bevorzugt in einem eigenen Konto ohne Websites und PHP, sonst ausserhalb des Webroots (4.9, Vorbedingung 5); täglicher Schlüssel nur anhängend (schützt nur gegen den gestohlenen Workflow-Schlüssel); Alarm beim Kontingent (5.6) und bei roter Restore-Probe (16.25); Hostpoint-eigene Sicherungen mit ihrer Frist als letztes Netz |
| Privater Probe-Schlüssel auf der Stufe-B-VPS | Wer die VPS übernimmt, kann Exporte entschlüsseln | nur root, in keinen Container eingehängt, entschlüsselt nur über eine sudo-Regel für `probe-entschluesseln`; Historie ohne restic-Schlüssel nicht erreichbar; Gate nimmt nur Chiffrat mit bekannter SHA-256; Wechsel bei Verdacht mit neuem Vollexport (Req 16.23) |
| Restore-Probe oder Prüflauf setzt lange COMPLIANCE-Sperren in Probe- oder Test-Buckets | Buckets nicht mehr löschbar, Kosten wachsen | Stufe P mit höchstens 1 Tag, Präfix `urinet-archiv-p-`, Kappung wie in `Sperrfrist` im Prüflauf der Stufe A, keine Verlängerung in Stufe P, Tests in 5.3; Wiederherstellungswerkzeug kappt nur beim Präfix `urinet-archiv-p-` (Req 16.24, 16.27) |
| Sicherung über Runner ausserhalb der Schweiz | Verstoss gegen Regel 6 | Server verschlüsselt asymmetrisch, Runner sieht nur verschlüsselte Daten |
| VPS zu klein (Stufe B, VPS Lite 4/4/80) | Leistungsziele verfehlt, OCR blockiert API, Restore-Probe verdrängt die Produktion | Lastmessung vor der Bestellung auf einer Public-Cloud-Instanz und vor dem Umstellen auf der VPS (Req 16.26), Limits je Dienst, Worker höchstens 2 CPU, Probe nachts mit angehaltenem Worker; verfehlt: an Ort auf 4/8/160 aufrüsten, danach Wechsel auf VPS Cloud nach den Kriterien in design.md «Stufen der Plattform» (inkl. Spec 03) | **Geändert 22.11.2026 (Entscheid Fabian):** Stufe B ist eine VPS mit 4 vCPU / 8 GB / 160 GB (CHF 18.00/Mt.); die Lastmessung auf einer Public-Cloud-Instanz vor der Bestellung entfällt; Messungen nach Req 3.2, 5.5, 14.3 und 16.26 erfolgen, falls noch nötig, auf der Stufe-B-VPS. Die übrigen Angaben dieser Zeile zu Lite 4/4/80 und der Lastmessung gelten nicht mehr. **Geändert 28.11.2026 (entschieden von Fabian am 28.11.2026, Variante B, ADR-020):** gegenstandslos, keine eigene VPS; siehe Zeile «Produktion auf der geteilten VPS»
| VPS Lite ohne SLA und Snapshots | Ausfall macht das Archiv unerreichbar | Daten liegen in S3 mit Object Lock und in der Zweitkopie; Restore-Probe auf Stufe B von Anfang an grün (5.5, 5.11); Wechsel auf VPS Cloud, wenn SLA nötig wird |
| Stufe A reicht nicht oder belastet andere Apps | Archiv oder andere Apps der VPS instabil (Speicher, Health) | Speicherbudget mit Messung und Abbruchkriterium in 1.10, Prüfung nach jedem Deploy (1.9, Req 16.18); bricht 1.10 ab oder tritt 16.18 später ein, Archiv auf Stufe A stoppen, K5 und Wechsel (5.11) vorziehen. **Geändert 28.11.2026 (entschieden von Fabian am 28.11.2026, Variante B, ADR-020):** stoppen, Fabian entscheidet über Budget oder Plattform (Req 16.18) |
| Echte Daten auf Stufe A | Belege, Personal- oder Lohndaten auf einer geteilten VPS ohne Reserven | nur Test- und anonymisierte Daten (Req 16.15); Übernahme 5.8 erst nach dem Wechsel 5.11. **Geändert 28.11.2026 (entschieden von Fabian am 28.11.2026, Variante B, ADR-020):** Übernahme erst nach dem Wechsel 31.7 und Go/No-go 31.8 |
| Produktion auf der geteilten VPS (Variante B, ergänzt 28.11.2026) | Schwachstelle oder Last einer anderen App trifft das Archiv mit echten Belegen; Container am Netz «web» erreichen `api` und `kc` an Traefik vorbei | Req 16.28 (Netze, Ports, eigenes Netz nur für Traefik und das Archiv, Entscheid Fabian 28.11.2026, 31.10), 16.29 (Geheimnisse nur im Archiv), 16.30 (Budget 3040 MiB / 1.7 CPU inklusive `sftp` und Werkzeug-Dienst, Entscheid Fabian 12.12.2026; zuvor 2400 MiB / 1.7 CPU und 1.6 CPU nach E11 vom 28.11.2026; Alarm, kein Deploy bei kranker anderer App) |
| Eine VPS ohne Ausweichmaschine (Variante B, ergänzt 28.11.2026) | Ausfall der VPS macht das Archiv bis zum Wiederaufbau unerreichbar | Daten in Bucket mit Object Lock, Manifeste und Zweitkopie; Wiederaufbau auf einer neuen VPS beschrieben (Req 16.31), Zielzeit nach Entscheid 31.1 |
| Leistung im Budget der Stufe A (Variante B, ergänzt 28.11.2026) | OCR und API teilen sich einen Container; Restore-Probe braucht Speicher neben der Produktion | Messung nach Req 16.26 (31.6) darf nach dem Start erfolgen (Entscheid Fabian 11.12.2026); verfehlte Ziele als Entscheid an Fabian; Restore-Probe mit angehaltener API im Wartungsfenster nach Req 16.30 |
| Geheimnisse der Testphase gelten produktiv weiter (Variante B, ergänzt 28.11.2026) | Wer Zugangsdaten oder Schlüssel in der Testphase sehen konnte, kann sie weiter nutzen; Testdaten sind mit demselben Manifest-Schlüssel signiert | Entscheid Fabian 28.11.2026: Zugangsdaten und Schlüssel bleiben; der Wechsel (31.7) prüft, dass keine Testbenutzer, Test-API-Tokens und Test-Webseiten-Schlüssel übrig bleiben (Req 16.29) |
| Infomaniak ohne strukturierte Antworten / Tool Calling | Extraktor bzw. Chat aufwendiger | JSON-Modus + Validierung; Chat mit Apertus oder späterem Modell, Werkzeugauswahl per Klassifikation |
| Embedding-Dimension > 4'000 | kein HNSW-Index | anderes Modell (Qwen3-Embedding-8B) oder Dimension reduzieren |
| Zeitbudget im Nebenerwerb | Verzögerung | Wellen sind einzeln abschliessbar; Phase 2/3 verschiebbar ohne Folgen für Phase 1 |
| AbaNinja-API ändert sich | Abgleich bricht | entfällt mit Welle 8 (E1 = nein, 15.11.2026) |

## 8. Laufende Kosten (Richtwerte)

| Posten | Kosten |
| --- | --- |
| Bestehende Infomaniak-VPS (Stufe A, Welle 1 bis zum Wechsel) | keine Zusatzkosten (bestehende VPS) |
| Eigene Infomaniak-VPS (Stufe B, ab Welle 5) | CHF 9.00/Mt. (VPS Lite 4/4/80, Jahresbindung, CHF 108 im Voraus, Stand 12.11.2026; nach Aufrüsten auf 4/8/160 CHF 18.00/Mt.); dazu Rappen für die stundenweise Lastmessung vor der Bestellung | **Geändert 22.11.2026 (Entscheid Fabian):** Stufe B ist eine VPS mit 4 vCPU / 8 GB / 160 GB (CHF 18.00/Mt.); die Lastmessung auf einer Public-Cloud-Instanz vor der Bestellung entfällt; Messungen nach Req 3.2, 5.5, 14.3 und 16.26 erfolgen, falls noch nötig, auf der Stufe-B-VPS. Die übrigen Angaben dieser Zeile zu Lite 4/4/80 und der Lastmessung gelten nicht mehr. **Geändert 28.11.2026 (entschieden von Fabian am 28.11.2026, Variante B, ADR-020):** entfällt, keine eigene VPS
| Restore-Probe | CHF 0 (läuft auf der Stufe-B-VPS, seit 28.11.2026 die bestehende VPS; Probe-Projekt ohne Grundgebühr, Probe-Bucket nach Verbrauch, Rappen je Lauf) |
| Object Storage (Public-Cloud-Projekt) | nach Verbrauch, einige GB pro Jahr |
| Infomaniak AI Services | ca. CHF 1.50 pro 1'000 Chat-Fragen (Mistral), ca. CHF 0.40 pro 1'000 erfasste Dokumente (gemma-4-31B-it, Golden-Lauf 09.11.2026), exkl. MWST |
| Zweitkopie Sicherung (zweiter Schweizer Anbieter) | CHF 0 (bestehendes Hostpoint-Webhosting; braucht es nach 4.9, Vorbedingung 5 ein eigenes Konto ohne Websites, kommen dessen Kosten dazu; Wiederherstellung aus den Hostpoint-eigenen Sicherungen kostenpflichtig); bei Absage von Hostpoint cloudscale.ch, ca. CHF 1–6/Mt. nach Verbrauch |
| RFC-3161-Zeitstempel | CHF 0 (TSA der Swiss Government PKI und FreeTSA ohne Gebühr; Sectigo nur nach Prüfung der Bedingungen) |
| AbaNinja Basic | entfällt (E1 = nein, 15.11.2026) |

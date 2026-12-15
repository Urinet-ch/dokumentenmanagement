# Entscheidungsblatt: Security-Abnahme 44.7

**Stand: 15.12.2026 (aktualisiert; erste Fassung 13.12.). Entscheid durch Fabian bis 15.12.2026.** Dieses Blatt ist eine
Entscheidungsgrundlage, keine Abnahme und kein Betriebsnachweis.

**Entscheid Fabian vom 12.12.2026:** Geplant ist ein Go für Stufe B am 18.12.
ohne echte Belege; echte Eingänge und Kopien echter Belege bleiben ausgeschlossen.
44.7 bleibt vor dem Wechsel 31.7 erforderlich. Der aktive Pentest folgt nach 44.7
und nach Behebung der Hoch-Befunde auf einer getrennten Testinstanz durch einen
menschlichen Prüfer. Die gesonderte Freigabe 31.8 für echte Belege bleibt offen;
die übrigen Wechselvoraussetzungen bleiben bestehen. 31.6 darf nach dem Start
erfolgen. Massgeblich ist die [Go/No-go-Liste](../betrieb/go-no-go-18-12.md).

## Befundübersicht

Gezählt sind ausschliesslich Befundzeilen mit Stufe und Status in den Tabellen der
Bereichsnotizen von [review-2026-12.md](review-2026-12.md) auf `origin/main` Stand
`bcb9bee2c`. Die dort abgeglichenen Zweitlesungs-Kennungen SR-B3-Z3 bis Z5,
SR-B5-Z1 und Z4 bis Z6 ergänzen bestehende Befunde und werden nicht doppelt gezählt.
Aufzählungen ohne Stufe-/Statusspalten und Infrastruktur-Review 47 sind nicht in
dieser Tabelle enthalten. Sie ist daher **keine Gesamtzahl aller Befunde**.

| Stufe | Anzahl | Nachgeprüft | Behoben | Offen | In Arbeit | Teilweise | Angenommen |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| kritisch | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| hoch | 7 | 7 | 0 | 0 | 0 | 0 | 0 |
| mittel | 19 | 10 | 2 | 7 | 0 | 0 | 0 |
| tief | 33 | 1 | 1 | 14 | 14 | 1 | 2 |
| Hinweis | 25 | 2 | 0 | 20 | 1 | 1 | 1 |

«Teilweise» fasst die Registerwerte `teilweise` und `teilweise nachgeprüft` zusammen;
der jeweilige Rest bleibt offen. `behoben` belegt keine Nachprüfung. Der Bericht
führt `angenommen` ausdrücklich: SR-B3-07 und SR-B5-04 am 11.12.2026 sowie
SR-B9-05 am 08.12.2026. Offene Aufgaben oder Restpunkte werden nicht allein durch
einen nachgeprüften Teilnachweis geschlossen.

Zusätzlich sind **30 Kennungen aus B7, B12 und B14** mit PR #1258 im öffentlichen
Kurzformenregister erfasst (Stand 15.12.2026, nach Merge). Sie sind in der obigen
Stufensumme nicht enthalten; ihr Stand steht im Review-Bericht. **Review/Zweitlesung**
gleicht sie bis 15.12.2026 vor 44.7 ab und führt die neutralen Kurzformen im
[Review-Bericht](review-2026-12.md) und im
[Abschlussbericht](abschlussbericht-2026-12.md) nach; Fabian entscheidet über
ausstehende Einstufungen.

## Befunde ab Stufe hoch

Offene Hoch-Befunde verhindern die Abnahme nach Requirement 8.2. Gemäss Entscheid
Fabian vom 12.12.2026 sind die Behebung der Hoch-Befunde Voraussetzung für den
aktiven Penetrationstest und echte Belege.

| Kennung | Neutraler Titel | Stufe | Status |
| --- | --- | --- | --- |
| SR-B2-01 | Laufzeit und Widerruf von Tokens des PWA-Clients | hoch | nachgeprüft; Registerabgleich offen |
| SR-B3-01 | Spur der Seitenvorschau von Stapeln im Zugriffsprotokoll | hoch | nachgeprüft |
| SR-B5-01 | Abschottung der Datei-Werkzeuge | hoch | nachgeprüft; Registerabgleich offen |
| SR-B6-01 | Absenderprüfung des E-Mail-Eingangs | hoch | nachgeprüft; Restpunkte offen |
| SR-B6-02 | Schutz des gespeicherten Zugangs der Gmail-Quelle | hoch | nachgeprüft |
| SR-B8-01 | Rechte der Datenbank-Eigentümerrolle im Laufzeitbetrieb | hoch | nachgeprüft; Registerabgleich offen |
| SR-B8-04 | Aufbewahrung des Zugriffsprotokolls beim Mandantenabbau | hoch | nachgeprüft; Registerabgleich offen |
| Infra-Review 47 / Punkt 1 | Infrastruktur-Prüfpunkt 1 | hoch | behoben (Infra #49), nachgeprüft 15.12.2026 |
| Infra-Review 47 / Punkt 2 | Infrastruktur-Prüfpunkt 2 | hoch | behoben (Infra #50), nachgeprüft 15.12.2026 |

Die beiden Infra-Review-Kennungen verweisen nur auf nummerierte Punkte des privaten
Registers; die Titel sind neutrale Platzhalter, keine Befundbeschreibung. Sie sind
zusätzlich zu den sieben Hoch-Zeilen der öffentlichen Tabelle zu führen: zusammen neun
Hoch-Punkte, davon neun mit Nachprüfung (die beiden Infra-Punkte am 15.12.2026, siehe unten). Davon unberührt bleiben
offene Restpunkte, Registerabweichungen und noch ausstehende Einstufungen.

Die Nachprüfungen stehen im [Review-Bericht](review-2026-12.md) und in
[Spec 13, Aufgaben 46.20, 46.40–46.41, 46.60, 46.100–46.101 und 46.120](../../.kiro/specs/13-security-review/tasks.md);
die privaten Register wurden ebenfalls abgeglichen. Dort weichen die Statusfelder
für SR-B2-01, SR-B5-01, SR-B8-01 und SR-B8-04 vom öffentlichen Nachprüfungsstand
ab; bei SR-B8-01 auch die Stufe. Bis Review/Zweitlesung die Register nachgeführt
und abgeglichen hat, bleiben diese Abweichungen für die Abnahme offen; bei der Stufe
gilt vorsorglich `hoch`. Für SR-B2-01 und SR-B6-01 bleiben zudem die jeweiligen
Gesamtaufgaben offen. Ein offener Aufgabenhaken widerruft nicht den belegten
Teilnachweis. Der betriebliche Nachweis zu SR-B5-01 bleibt im Rahmen der
[Prüfliste Betrieb](pruefliste-betrieb.md) offen.

Für die noch nicht entschiedene Einstufung gilt vorsorglich die höhere Stufe;
die folgenden Zeilen sind bereits als `mittel` in der obigen Registerzählung
enthalten und dürfen nicht zusätzlich gezählt werden:

| Kennung | Neutraler Titel | Stufe | Status |
| --- | --- | --- | --- |
| SR-B11-01 | Netzwerkzugriff der Dienste | hoch / mittel, Entscheid offen | offen |
| SR-B11-02 | Zugang zu Verwaltungsfunktionen | hoch / mittel, Entscheid offen | offen |

SR-B12-03 ist öffentlich erfasst und von Fabian am 15.12.2026 als `mittel` eingestuft
(umgesetzt am 15.12.2026, Nachprüfung offen).

## Nachprüfung Infra-Hoch 1 und 2 (15.12.2026)
Lesend am Stand `0878b73` des Infra-Repos, ohne Eingriff auf der VPS:
- Punkt 1 (#49, Traefik-Labels aus der Image-Konfiguration): Policy-Tests 362 ok;
  die 2 Fehler stammen aus dem Testlauf gegen den App-Compose, dem die inzwischen
  Pflicht-Variable für die Proxy-Netze fehlt. Sie betreffen die Label-Prüfung nicht.
  Der Test setzt die Variable nicht (Nacharbeit Infra-Repo).
- Punkt 2 (#50, Deploy und Sicherung nur auf freigegebenem Stand): `deploy-app-test`,
  `deploy-freigabe-test`, `backup-gate-test` und `archiv-sicherung-systemd-test` bestanden.
- Nicht geprüft: installierte Policy und Skripte auf der VPS (Rollout-Stand), der
  pytest-Teil `test_archiv_sicherung.py` (pytest lokal nicht installiert).

## Entscheide Fabian vom 15.12.2026
- SR-B11-01 und SR-B11-02: Einstufung `mittel`. Egress-Filter folgen im Infra-Repo.
- SR-B12-03: Einstufung `mittel` mit Auflage: Branch-Regel `main` und `v*` auf dem
  Environment `produktion`, doppelte Repo-Secrets löschen, SHA-Pinning aktivieren.
  Stand 15.12.: Environment ohne Branch-Regel, `sha_pinning_required` false.

## Restrisiken und Fristen (Entscheid Fabian, 15.12.2026)
Zu den sieben bisher offenen mittleren Befunden:
- SR-B11-01, SR-B11-02: als Restrisiko angenommen bis zu den Egress-Filtern im Infra-Repo; Frist: vor Freigabe echter Belege (31.8).
- SR-B13-03: angenommen bis zur ersten Löschung echter Daten; Entscheid und Umsetzung vor 31.8 (Verfahrensentwurf PR #1291).
- SR-B13-01, SR-B13-02, SR-B13-05: Fix-PRs sind gemergt (#1286, #1352, #1293); Nachprüfung offen. SR-B13-02 und SR-B13-05 gelten bis dahin als angenommen, nur für synthetische Daten.
- SR-B13-04: behoben; der Alarm wird beim B-Deploy am 17.12.2026 nachgewiesen.
Alle Fristen: vor Freigabe echter Belege, spätestens 31.8.

Hinweis: Von den öffentlich erfassten Kurzformen aus B7, B12 und B14 (PR #1258) bleiben zwei mittlere
Befunde offen: SR-B12-02 und SR-B12-04. Sie sind nachzuprüfen oder von Fabian als Restrisiko
anzunehmen; die Tabelle oben zählt sie noch nicht. Bei SR-B14-01 ist der Betriebsnachweis offen.

## Entscheide und Handlungen für Fabian

| Entscheid / Handlung | Anleitung |
| --- | --- |
| SR-B11-01 und SR-B11-02 als `hoch` oder `mittel` einstufen; bis zum Entscheid die höhere Stufe berücksichtigen. Eine Stufe nur mit Begründung senken. | [Spec 13, Requirement 7.2](../../.kiro/specs/13-security-review/requirements.md); [Review-Bericht](review-2026-12.md) |
| SR-B12-03 einstufen; bis zum Entscheid die höhere Stufe berücksichtigen. | [Spec 13, Requirement 7.2](../../.kiro/specs/13-security-review/requirements.md); [Deploy-Environment](../betrieb/deploy-environment.md) |
| Ein zulässiges Restrisiko mit Datum und Begründung annehmen. | [Spec 13, Requirement 7.6](../../.kiro/specs/13-security-review/requirements.md); [Review, Abschnitt «Weg eines Befunds»](review-2026-12.md) |
| Über die Anwendung verbleibender Workflow-Patches entscheiden; Workflow-Dateien bleiben in diesem PR unverändert. | [Workflow-Patches](../betrieb/workflow-patches.md) und die dort verlinkten Patch-Dateien |
| SR-B12-03: Environment `produktion` einrichten, erforderliche Secrets geschützt eintragen und prüfen; erst danach den Patch prüfen und anwenden. | [Deploy-Environment](../betrieb/deploy-environment.md) |
| Prüfliste Betrieb vollständig ausführen und Abweichungen als offen behandeln. | [Prüfliste Betrieb](pruefliste-betrieb.md) |
| Passive ZAP-Baseline für Staging im freigegebenen Verfahren ausführen und bewerten. | [ZAP-Anleitung](../betrieb/zap-baseline-staging.md) |
| Restore-Probe mit synthetischen Daten am 16.12. ausführen und geschützt nachweisen. | [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md) |
| Golden-Lauf zu SR-B7-Z3 veranlassen und Ergebnis geschützt nachweisen. | [Spec 13, Aufgabe 43.7](../../.kiro/specs/13-security-review/tasks.md); [Abschlussbericht](abschlussbericht-2026-12.md) |
| Bewusste Annahme der fehlenden unabhängigen Freigabe auf `main` als mittleres Restrisiko beachten: Entscheid Fabian vom 12.12.2026, bereits getroffen. | [Abschlussbericht, Restrisiken](abschlussbericht-2026-12.md#restrisiken) |
| Pentest erst nach 44.7 und Behebung der Hoch-Befunde schriftlich freigeben; getrennte Testinstanz, autorisierten menschlichen Tester und Umfang festlegen. | [Spec 13, Aufgabe 45.4](../../.kiro/specs/13-security-review/tasks.md); [Abschlussbericht](abschlussbericht-2026-12.md) |
| Bericht freigeben und 44.7 im Go/No-go festhalten; echte Belege bleiben bis zur gesonderten Freigabe ausgeschlossen. | [Spec 13, Requirement 8.2–8.3](../../.kiro/specs/13-security-review/requirements.md); [Go/No-go 18.12.](../betrieb/go-no-go-18-12.md); [Checkliste echte Belege](../betrieb/start-echtbelege.md) |

## Abnahme erteilt, wenn …

- jeder Bereich der Priorität 1 eine Abdeckungsnotiz hat;
- die Kurzformen aus B7, B12 und B14 öffentlich neutral zugeordnet und im Bericht
  berücksichtigt sind (mit PR #1258 erledigt; die ASVS-Zuordnung von SR-B7-Z2 bis Z6 bleibt offen);
- die Prüfliste Betrieb vollständig ausgefüllt und der Nachweis geschützt festgehalten ist;
- kein kritischer oder hoher Befund offen ist;
- jeder mittlere Befund nachgeprüft oder von Fabian als Restrisiko angenommen ist;
- die Nachprüfungen gemäss Spec 13, Requirement 7.5, abgeschlossen und im Bericht abgebildet sind;
- Fabian den Abschlussbericht ausdrücklich freigegeben und den Entscheid 44.7 im Go/No-go dokumentiert hat.

Die Abnahme erteilt weder das Go für echte Belege noch ersetzt sie den späteren
aktiven Penetrationstest. Für echte Belege gelten die gesonderte Freigabe und die
übrigen Nachweise der Go/No-go-Checkliste.

## Abschlussbericht

Der zu vervollständigende [Abschlussbericht 2026-12](abschlussbericht-2026-12.md)
ist die Grundlage für Fabians Freigabe.

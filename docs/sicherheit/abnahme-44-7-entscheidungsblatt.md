# Entscheidungsblatt: Security-Abnahme 44.7

**Stand: 13.12.2026. Entscheid durch Fabian bis 15.12.2026.** Dieses Blatt ist eine
Entscheidungsgrundlage, keine Abnahme und kein Betriebsnachweis. Das geplante Go für
Stufe B am 18.12.2026 gilt gemäss Entscheid vom 12.12. ohne echte Belege. Es gibt
weder echte Eingänge noch Kopien echter Belege frei.

## Befundübersicht

Gezählt sind deduplizierte Kennungen aus den Kurzform-Tabellen in
[review-2026-12.md](review-2026-12.md), abgeglichen mit den Statushaken in
[Spec 13, tasks.md](../../.kiro/specs/13-security-review/tasks.md), sowie die
aggregierten Punkte des privaten Infrastruktur-Reviews 47. Offene Welle-46-Aufgaben
gelten als offen, auch wenn eine frühere Nachprüfung vermerkt ist. Die älteren
71er-Zahlen in der Zusammenfassung des Review-Berichts bilden nur einen Teilumfang ab.

| Stufe | Anzahl | Behoben und nachgeprüft | Behoben, Nachprüfung offen | Offen | Angenommen |
| --- | ---: | ---: | ---: | ---: | ---: |
| kritisch | 0 | 0 | 0 | 0 | 0 |
| hoch | 9 | 3 | 0 | 6 | 0 |
| mittel | 24 | 11 | 2 | 11 | 0 |
| tief | 35 | 1 | 1 | 31 | 2 |
| Hinweis | 30 | 3 | 0 | 26 | 1 |

Zusätzlich sind **30 Kennungen aus B7, B12 und B14** noch nicht mit dem öffentlichen
Kurzformenregister abgeglichen. Bis zum Abgleich gelten sie für die Abnahme als
offen und sind in der obigen Stufensumme nicht enthalten. Eine öffentliche
Kurzform darf erst nach diesem Abgleich erscheinen.

## Befunde ab Stufe hoch

Offene Hoch-Befunde verhindern die Abnahme nach Requirement 8.2. Gemäss Entscheid
Fabian vom 12.12.2026 sind die Behebung der Hoch-Befunde Voraussetzung für den
aktiven Penetrationstest und echte Belege.

| Kennung | Neutraler Titel | Stufe | Status |
| --- | --- | --- | --- |
| SR-B2-01 | Laufzeit und Widerruf von Tokens des PWA-Clients | hoch | offen |
| SR-B3-01 | Spur der Seitenvorschau von Stapeln im Zugriffsprotokoll | hoch | nachgeprüft |
| SR-B5-01 | Abschottung der Datei-Werkzeuge | hoch | nachgeprüft |
| SR-B6-01 | Absenderprüfung des E-Mail-Eingangs | hoch | offen |
| SR-B6-02 | Schutz des gespeicherten Zugangs der Gmail-Quelle | hoch | in Arbeit |
| SR-B8-01 | Rechte der Datenbank-Eigentümerrolle im Laufzeitbetrieb | hoch | nachgeprüft |
| SR-B8-04 | Aufbewahrung des Zugriffsprotokolls beim Mandantenabbau | hoch | offen |
| Infra-Review 47 / Punkt 1 | Infrastruktur-Prüfpunkt 1 | hoch | offen |
| Infra-Review 47 / Punkt 2 | Infrastruktur-Prüfpunkt 2 | hoch | offen |

Die beiden Infra-Review-Kennungen verweisen nur auf nummerierte Punkte des privaten
Registers; die Titel sind neutrale Platzhalter, keine Befundbeschreibung.

## Entscheide und Handlungen für Fabian

| Entscheid / Handlung | Anleitung |
| --- | --- |
| Stufenzuordnung bestätigen; eine Stufe nur mit Begründung senken. | [Spec 13, Requirement 7.2](../../.kiro/specs/13-security-review/requirements.md); [Review, Abschnitt «Stufen»](review-2026-12.md) |
| Ein zulässiges Restrisiko mit Datum und Begründung annehmen. | [Spec 13, Requirement 7.6](../../.kiro/specs/13-security-review/requirements.md); [Review, Abschnitt «Weg eines Befunds»](review-2026-12.md) |
| Über die Anwendung verbleibender Workflow-Patches entscheiden; Workflow-Dateien bleiben in diesem PR unverändert. | [Workflow-Patches](../betrieb/workflow-patches.md) und die dort verlinkten Patch-Dateien |
| Environment `produktion` und zugehörigen Workflow-Patch gemäss Anleitung prüfen und einrichten. | [Deploy-Environment](../betrieb/deploy-environment.md) |
| Prüfliste Betrieb vollständig ausführen und Abweichungen als offen behandeln. | [Prüfliste Betrieb](pruefliste-betrieb.md) |
| Passive ZAP-Baseline für Staging im freigegebenen Verfahren ausführen und bewerten. | [ZAP-Anleitung](../betrieb/zap-baseline-staging.md) |
| Bericht freigeben und 44.7 im Go/No-go festhalten; echte Belege bleiben bis zur gesonderten Freigabe ausgeschlossen. | [Spec 13, Requirement 8.2–8.3](../../.kiro/specs/13-security-review/requirements.md); [Go/No-go 18.12.](../betrieb/go-no-go-18-12.md); [Checkliste echte Belege](../betrieb/start-echtbelege.md) |

## Abnahme erteilt, wenn …

- jeder Bereich der Priorität 1 eine Abdeckungsnotiz hat;
- die noch nicht abgeglichenen Kurzformen aus B7, B12 und B14 öffentlich neutral
  zugeordnet und im Bericht berücksichtigt sind;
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

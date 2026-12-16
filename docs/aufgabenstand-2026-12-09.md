# Aufgabenstand der Specs 01–13 (14.12.2026)

**Stand:** `origin/main` bis zum gemergten PR #1377 (einschliesslich PR #1378).
Grundlage sind die aktuellen
Taskdateien, die Go/No-go-Unterlage und die dokumentierten Abnahme- und
Betriebsnachweise. Gezählte Häkchen beschreiben nur den Tasklistenstand:
Ein gemergter Teil, ein lokaler Test oder eine vorbereitete Anleitung ersetzt
weder einen vollständigen Aufgabenabschluss noch einen Betriebsnachweis.
Diese Übersicht ist keine Abnahme.

**Nachtrag 15.12.2026:** Ein Systemlauf war für `urinet` auf Stufe A erfolgreich.
Der [Laufnachweis](betrieb/restore-probe-lauf-2026-12.md) beschreibt den begrenzten
Umfang; Aufgabe 31.4 bleibt insgesamt offen.

## Übersicht

| Spec | Erledigte Checkboxen | Offene Checkboxen | Status und Beleg |
|---|---:|---:|---|
| 01 Archiv-Kern | 59 | 25 | **offen**: 31.2, 31.4–31.9 und weitere Betriebsaufgaben; 31.3 ist abgehakt. [Tasks](../.kiro/specs/01-archiv-kern/tasks.md), [Go/No-go](betrieb/go-no-go-18-12.md) |
| 02 Abgleich und Chat | 14 | 11 | **offen**: 6.2 und 9.1; neun nicht abgehakte Einträge sind als entfallen markiert. [Tasks](../.kiro/specs/02-abgleich-chat/tasks.md), [Chat-Prüfliste](abnahme/chat.md) |
| 03 Zweiter Mandant | 16 | 8 | **offen**: unter anderem Vertrag, Mandant, Isolation und Abnahmen. [Tasks](../.kiro/specs/03-zweiter-mandant/tasks.md), [Abnahmen 12.3/12.4](abnahme/03-12.3-sicherheit.md) |
| 04 Wissensbasis | 39 | 8 | **offen**: fünf aktive Aufgaben und die optionale O.4; O.5 ist übernommen, O.6 entfällt. [Tasks](../.kiro/specs/04-wissensbasis/tasks.md), [Abnahme 25.6](abnahme/04-25.6-wissen.md) |
| 05 Mandantenkonfiguration | 13 | 0 | **erledigt** gemäss Checkboxen der Taskdatei. [Tasks](../.kiro/specs/05-mandanten-konfiguration/tasks.md) |
| 06 Verwaltung und Einstellungen | 36 | 2 | **offen**: Abnahmen 21.6 und 26.5. [Tasks](../.kiro/specs/06-verwaltung-einstellungen-benutzer/tasks.md), [Verwaltung](abnahme/06-21.6-verwaltung.md), [Mein Konto](abnahme/06-26.5-mein-konto.md) |
| 07 Einführung und Hilfe | 13 | 0 | **erledigt** gemäss Checkboxen der Taskdatei. [Tasks](../.kiro/specs/07-einfuehrung-hilfe/tasks.md) |
| 08 Löschung nach revDSG | – | – | Entwurf ohne Taskdatei und Umsetzungsaufgaben; [Design](../.kiro/specs/08-loeschung-revdsg/design.md). |
| 09 Produktivimport | 28 | 11 | **offen**: 29.10 ist lokal geprobt, das Gate aber nicht bewertet; Scanner, Echtbeleg-Gate und Import bleiben offen. [Tasks](../.kiro/specs/09-produktivimport/tasks.md), [Probelauf](abnahme/09-probelauf.md) |
| 10 Bereitstellung | 0 | 14 | **offen**, spätere Planung ab Januar 2027 gemäss Taskdatei. [Tasks](../.kiro/specs/10-bereitstellung/tasks.md) |
| 11 Steuerunterlagen | 13 | 5 | **offen**: Aufbewahrung, Löschung, PDF-Mappe und Abnahmen. [Tasks](../.kiro/specs/11-steuerunterlagen/tasks.md) |
| 12 Startseite personalisieren | 14 | 1 | **offen**: Abnahme 41.4 auf iPhone und Computer. [Tasks](../.kiro/specs/12-startseite-personalisierung/tasks.md) |
| 13 Security Review | 37 | 25 | **offen**: Betriebsprüfung, Bericht, Nachprüfung und Abnahme sind nicht vollständig abgeschlossen. [Tasks](../.kiro/specs/13-security-review/tasks.md), [Abschlussbericht](sicherheit/abschlussbericht-2026-12.md) |
| **Total** | **282** | **110** | 12 Taskdateien; Spec 08 ohne Aufgabenplan. |

Die 110 nicht abgehakten Checkboxen umfassen 11 ausdrücklich entfallene und
2 ersetzte beziehungsweise übernommene Einträge. Damit verbleiben 97 aktive
offene Einträge; darin enthalten sind die drei optionalen Aufgaben 01 O.8,
01 O.11 und 04 O.4 sowie die 14 später geplanten Aufgaben von Spec 10.
Abhängigkeiten, Freigaben und manuelle Nachweise bleiben massgeblich.

## Zwingend für die Produktivsetzung

Die Go/No-go-Unterlage vom 12.12.2026 unterscheidet zwischen dem geplanten
Stufe-B-Go und der späteren Freigabe echter Belege. **Entscheid Fabian vom
12.12.2026:** Go Stufe B am 18.12. ohne echte Belege; echte Eingänge bleiben
geschlossen. Aktiver Penetrationstest und echte Dokumente folgen erst nach
Behebung der hohen Befunde; der Test erfolgt nach der Security-Abnahme auf
einer getrennten Testinstanz mit einem menschlichen Prüfer. Die Security-
Abnahme 44.7 bleibt bis 15.12. und vor dem Wechsel erforderlich. Restore-
Probe 31.4 und Schreibstopp sind für den 16.12., der Wechsel 31.7 für den
17.12. geplant. Die Leistungsmessung 31.6 darf nach dem Start erfolgen und
bleibt geschuldet. Der formelle Go/No-go für echte Belege 31.8 ist ein
separater, weiterhin offener Entscheid. Siehe [Go/No-go am 18.12.](betrieb/go-no-go-18-12.md)
und [Wechseldrehbuch](betrieb/wechsel-stufe-b.md).

### A. Vor dem Go Stufe B ohne echte Belege

| Voraussetzung | Aufgabe | Status und Beleg | Termin |
|---|---|---|---|
| Stufenwerte und Repo-Prüfungen | Spec 01, 31.2 | **offen**; noch kein Betriebsnachweis. [Tasks](../.kiro/specs/01-archiv-kern/tasks.md), [Go/No-go](betrieb/go-no-go-18-12.md) | 17.12. |
| Speichermessung und Schutzmassnahmen | Spec 01, 31.3 | **erledigt** gemäss Taskdatei und [Messbericht](spikes/stufe-a-speicher.md); die gesonderte Prüfung beim Wechsel bleibt erforderlich. | 17.12. |
| Sicherung und vollständige Restore-Probe | Spec 01, 31.4 | **offen**; lokale Teilprüfungen und ein unvollständiger lokaler Versuch, aber kein vollständiger Restore-Roundtrip oder Betriebsnachweis. [Nachweisentwurf](abnahme/restore-probe-nachweise.md), PR #1266 | 16.12. |
| Überwachung und Alarmierung | Spec 01, 31.5 | **offen**; PR #1222 ist Vorbereitung, die Einrichtung und Zustellung sind nicht nachgewiesen. [Überwachungsstatus](betrieb/ueberwachung-stufe-b.md) | bis 15.12. |
| Synthetischer Probelauf | Spec 09, 29.10 | **lokal geprobt**; lokale Generalprobe bestanden, Stage-A-Lauf und Gate nicht bewertet. [Abnahmebericht](abnahme/09-probelauf.md), PR #1262 | vor Schreibstopp 16.12. |
| Security-Abnahme Priorität 1 | Spec 13, 44.7 | **offen**; Prüfliste und Berichtsentwurf sind keine Abnahme. [Prüfliste](sicherheit/pruefliste-betrieb.md), [Abschlussbericht](sicherheit/abschlussbericht-2026-12.md), PRs #1264 und #1265 | bis 15.12., vor 31.7 |
| Wechsel, Bereinigung und Stufe-B-Start | Spec 01, 31.7 | **offen**; Werkzeuge und Drehbuch belegen keine Ausführung. [Wechselprotokoll-Vorlage](abnahme/wechsel-stufe-b-vorlage.md), [Drehbuch](betrieb/wechsel-stufe-b.md) | 17.12., nur wenn alle Voraussetzungen erfüllt sind |
| Go/No-go Stufe B ohne echte Belege | Fabian, 31.8 | **Entscheid Fabian** am 18.12.; der Entscheid vom 12.12. ist eine Planung, keine erteilte Freigabe. [Go/No-go](betrieb/go-no-go-18-12.md) | 18.12. |
| Leistungsmessung | Spec 01, 31.6 | **offen**; kein Wechsel- oder Go-Gate, aber weiterhin geschuldet. [Messvorbereitung](betrieb/leistungsmessung-stufe-b.md) | nach dem Start |

Der Schreibstopp am 16.12. und die Termine sind Planungen, keine Ausführungs-
nachweise. Die Bereinigung am 17.12. setzt voraus, dass alle betroffenen
Sperren abgelaufen sind und seit dem letzten Upload mindestens 24 Stunden
vergangen sind; andernfalls sind Bereinigung und Wechsel zu verschieben. Ein
PR, Merge oder grüner Repository-Test belegt keinen erfolgreichen Betrieb.

**Befunde der Stufe «hoch»** – nur Kennung, neutraler Titel, Stufe und Status;
Status gemäss [Abschlussbericht](sicherheit/abschlussbericht-2026-12.md):

| Kennung | Neutraler Titel | Stufe | Status |
|---|---|---|---|
| SR-B2-01 | Befund B2-01 | hoch | nachgeprüft; Gesamtaufgabe offen |
| SR-B3-01 | Befund B3-01 | hoch | nachgeprüft |
| SR-B5-01 | Befund B5-01 | hoch | nachgeprüft |
| SR-B6-01 | Befund B6-01 | hoch | nachgeprüft; Gesamtaufgabe offen |
| SR-B6-02 | Befund B6-02 | hoch | nachgeprüft; Teilpunkt offen (PR #1277 gemergt) |
| SR-B8-01 | Befund B8-01 | hoch | nachgeprüft |
| SR-B8-04 | Befund B8-04 | hoch | nachgeprüft; Gesamtaufgabe offen |

Die Security-Abnahme 44.7 verlangt, dass keine Befunde der Stufe «kritisch»
oder «hoch» offen sind, alle Befunde der Stufe «mittel» nachgeprüft oder
angenommen sind und Fabian den Bericht freigegeben hat. Der aktuelle
Abschlussbericht ist ein Entwurf; 44.7 bleibt offen.

### B. Vor echten Belegen und vor dem Import des Bestands

Ein Stufe-B-Go ohne echte Belege hebt diese Gates nicht auf. Echte Belege
bleiben bis zur gesonderten Freigabe geschlossen; danach gelten 31.8 und die
Abhängigkeiten der Specs.

| Voraussetzung | Aufgabe | Status und Beleg |
|---|---|---|
| Startwerte der Vollständigkeitsregeln | Spec 09, 29.8a | **offen**. [Tasks](../.kiro/specs/09-produktivimport/tasks.md) |
| Scanner und Weg nach aussen | Spec 09, 28.4 und 28.6 | **offen**; Einrichtung nicht belegt. [Tasks](../.kiro/specs/09-produktivimport/tasks.md), [Probelauf-Anleitung](betrieb/probelauf-synthetisch.md) |
| Synthetischer Probelauf | Spec 09, 29.10 | **lokal geprobt**; das Gate vor dem Schreibstopp bleibt offen. [Abnahmebericht](abnahme/09-probelauf.md) |
| Jahresregel und Prüfung bei der Umstellung | Spec 09, 29.11 und 30.2a | **offen** gemäss Taskdatei; PR #1225 ist gemergt, ersetzt den offenen Abnahmehaken nicht. [Tasks](../.kiro/specs/09-produktivimport/tasks.md) |
| Gate Echtbelege | Spec 09, 30.1 | **offen**; erst nach Behebung der hohen Befunde, 44.7 und gesondertem Entscheid 31.8. [Go/No-go](betrieb/go-no-go-18-12.md) |
| Restore-Probe auf Stufe B vor Bestandsimport | Spec 01, 31.9 | **offen**; zeitlich nachgelagert und kein Nachweis durch 31.4. [Tasks](../.kiro/specs/01-archiv-kern/tasks.md), [Go/No-go](betrieb/go-no-go-18-12.md) |
| Umstellung, digitaler und Papierbestand, Abschluss | Spec 09, 30.2–30.5 | **offen**. [Tasks](../.kiro/specs/09-produktivimport/tasks.md) |
| Externer Penetrationstest | Spec 13, 45.4 | **offen**; nach Behebung der hohen Befunde und 44.7, getrennte Testinstanz und menschlicher Prüfer. [Tasks](../.kiro/specs/13-security-review/tasks.md), [Go/No-go](betrieb/go-no-go-18-12.md) |

### C. Weitere offene Aufgaben und Abnahmen

| Bereich | Status und Beleg |
|---|---|
| Spec 01, ältere Betriebsaufgaben 5.4–5.10 | **offen** gemäss [Taskdatei](../.kiro/specs/01-archiv-kern/tasks.md). PR #1229 aktualisiert Dokumentation, die offenen Taskhaken und erforderlichen Betriebsnachweise bleiben bestehen. |
| Spec 02 | **offen**: 6.2 Postfach und 9.1 Chat-Prüfliste; die Abnahme-Checkliste ist vorbereitet, nicht ausgeführt. [Tasks](../.kiro/specs/02-abgleich-chat/tasks.md), [Chat-Abnahme](abnahme/chat.md) |
| Spec 03 | **offen**: acht Checkboxen, einschliesslich Abnahmen 12.3/12.4. [Tasks](../.kiro/specs/03-zweiter-mandant/tasks.md), [Sicherheitsabnahme](abnahme/03-12.3-sicherheit.md), [Webseitenabnahme](abnahme/03-12.4-webseite.md) |
| Spec 04 | **offen**: 13.1, 13.7, 16.2, 19.6 und 25.6; O.4 ist optional, O.5 übernommen und O.6 entfällt. [Tasks](../.kiro/specs/04-wissensbasis/tasks.md), [Abnahme 25.6](abnahme/04-25.6-wissen.md) |
| Spec 06 | **offen**: Abnahmen 21.6 und 26.5; Dokumente vorhanden, Abnahmen nicht abgehakt. [Tasks](../.kiro/specs/06-verwaltung-einstellungen-benutzer/tasks.md), [Verwaltung](abnahme/06-21.6-verwaltung.md), [Mein Konto](abnahme/06-26.5-mein-konto.md) |
| Spec 09 | **offen**: 28.4, 28.6, 29.8a, 29.10 und 30.1–30.5; 29.11 ist gemäss Taskdatei abgehakt (PR #1328), der manuelle Steuerjahresabschluss bleibt bei Fabian. 28.11 ist als entfallen markiert. [Tasks](../.kiro/specs/09-produktivimport/tasks.md), [Probelaufbericht](abnahme/09-probelauf.md) |
| Spec 10 | **offen**, alle 14 Aufgaben; Umsetzung frühestens Januar 2027 gemäss [Taskdatei](../.kiro/specs/10-bereitstellung/tasks.md). |
| Spec 11 | **offen**: 32.2, 32.3, 34.3, 35.3 und 35.4. Bis zur fachlichen Freigabe 32.3 keine physische Löschung. [Tasks](../.kiro/specs/11-steuerunterlagen/tasks.md) |
| Spec 12 | **offen**: Geräteabnahme 41.4. [Tasks](../.kiro/specs/12-startseite-personalisierung/tasks.md) |
| Spec 13 | **offen**: 25 Checkboxen, unter anderem Review- und Betriebstests, Nachprüfung sowie Abnahmen. Ein gemergter Teil ersetzt weder den Taskabschluss noch eine geforderte Nachprüfung. [Tasks](../.kiro/specs/13-security-review/tasks.md), [Abschlussbericht](sicherheit/abschlussbericht-2026-12.md) |

### Repo-Umsetzungen seit dem letzten Stand (kein Betriebsnachweis)

| Bereich | Umsetzung und Statusgrenze |
|---|---|
| Datenschlüsselwechsel | Die Wechsel-Funktion ist in PR #1346 umgesetzt; der Workflow-Patch ist mit PR #1365 übernommen und am 14.12. ausgerollt. Nachprüfung steht aus; eine durchgeführte Rotation ist nicht belegt. Spec 13, Aufgabe 46.44 bleibt offen. |
| Betreiberklärung von Verwaltungsvorgängen | Umsetzung und Nachweise für Spec 06, Aufgabe 27.1, in PRs #1360 und #1364. Der Merge belegt keine Ausführung eines konkreten Betriebsvorgangs. |
| Mandantenbereitschaft | Prüfkommando und Dokumentation in PRs #1357 und #1363 ergänzt. Eine ausgeführte Go-Prüfung oder Betriebsfreigabe ist damit nicht belegt. |
| Realm-Abgleich | Vergleichswerkzeug und Anleitung in PRs #1361 und #1364 ergänzt. Ein ausgeführter Abgleich im Betrieb ist damit nicht belegt. |
| Öffentliche Go-Probe | Werkzeug und Anleitung in PR #1355; Nachbesserung des lokalen Testwegs in PR #1354. Die Probe ersetzt weder interne Readiness noch die weiteren Go-Nachweise. |
| Restore-Probe / Wissenszähler | Repository-Prüfumfang in PR #1352 erweitert. Die betriebliche Restore-Probe auf Stufe B bleibt offen (Spec 01, 31.4; Spec 04, 13.7). |
| Betriebsdokumentation | Verweis korrigiert und automatisierte Prüfung dokumentiert in PR #1366; das Workflow-Patch-Inventar wurde in PR #1378 ergänzt. Das ist keine vollständige Betriebsprüfung. |

Die vollständigen Aufgaben, Abhängigkeiten und allfälligen Teilnachweise stehen
in den verlinkten `tasks.md`-Dateien. Für Spec 08 ist der Status im
[Design](../.kiro/specs/08-loeschung-revdsg/design.md) festgehalten.

**Stand 14.12.2026.**

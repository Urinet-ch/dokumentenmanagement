# Aufgabenstand der Specs 01–13 (19.12.2026)

**Stand der Taskzählung:** `origin/main` bei `59d63d4f4` (19.12.2026), einschliesslich
der nachgeführten Checkbox zu SR-B11-02.
Grundlage sind die aktuellen
Taskdateien, die Go/No-go-Unterlage und die dokumentierten Abnahme- und
Betriebsnachweise. Gezählte Häkchen beschreiben nur den Tasklistenstand:
Ein gemergter Teil, ein lokaler Test oder eine vorbereitete Anleitung ersetzt
weder einen vollständigen Aufgabenabschluss noch einen Betriebsnachweis.
Diese Übersicht ist keine Abnahme.

Der Dateiname bleibt für bestehende Verweise erhalten. Der
[Laufnachweis vom 15.12.](betrieb/restore-probe-lauf-2026-12.md) dokumentiert
einen erfolgreichen Systemlauf für `urinet` auf Stufe A; Aufgabe 31.4 bleibt
insgesamt offen.

**Betriebsstand 16.12.2026:** Stufe A ist seit 13:22 Uhr gestoppt; Stufe B wurde um 14:07 Uhr mit
Deploy-Lauf `49801679314` und Commit `387024b87` vor der Bereinigung ausgerollt. Beide Mandanten
sind angelegt und in der Sicherungsliste enthalten. Verwaltungsclient und Mailversand sind eingerichtet;
beide Inhaber sind eingeladen und angemeldet. `mandant pruefen` endete für beide Mandanten mit Exit 0
bei leerem Startbestand vor dem ersten Manifest. Stand 16.12.: Stufe-A-Buckets und Volumes bestehen noch;
Bereinigung frühestens am 17.12. ab 13:22 Uhr, nach Prüfung von Frist, Sperren, Inventar und
Freigabe durch Fabian; die drei unbenutzten Stufe-A-Volumes
sind am 17.12. um 13:25 nach lesender Prüfung und Freigabe durch Fabian gelöscht; der Stufe-A-Test-Bucket besteht
noch, alle erfassten Sperren darin sind abgelaufen.

**Betriebsstand 17.12.2026:** Der dritte Deploy und die anschliessende Restore-Probe auf Stufe B
bestanden; die ausführlichen Laufdaten und Grenzen stehen im
[Laufprotokoll](betrieb/restore-probe-lauf-2026-12.md). Beide Inhaber haben sich nach dem zweiten
Deploy angemeldet und je einen Passkey eingerichtet; Aufgabe 31.4 bleibt ohne neue Taskhaken offen.

**Betriebsstand 19.12.2026:** Auftragsalarm-Testmails für beide Mandanten wurden am 18.12.
zugestellt und von Fabian bestätigt. Öffentliche Go-Probe und Rauchtest bestanden vollständig
am Live-Stand `d83711989`. `mandant pruefen` nach dem Deploy vom 18.12. meldete den Seed
für beide Mandanten OK, sonst nur erwartete Meldungen. Laufzeithärtung und Grenzen aller fünf
Dienste sind lesend geprüft, das Budget eingehalten. Nach einem Speicherabbruch im SFTP-Dienst
ist #1550 die Behebung; das Ausrollen und Req 16.18 bleiben offen. `forget` wurde mit dem
täglichen Zugang abgelehnt; der Trockenlauf des Ausdünnens bestand. Teile der Prüfliste Betrieb,
die Bedingungen zu 44.7 und die Freigabe des Abschlussberichts bleiben offen.

**Entscheide Fabian 19.12.2026:** Version 1.0 gilt erst mit dem Go für echte Belege (31.8).
SR-B11-01: Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen.
Echte Belege dürfen während der Beobachtung beginnen; die übrigen Voraussetzungen bleiben bestehen. SR-B13-03 bleibt bis
zur ersten Löschung echter Daten angenommen; bis das Verfahren steht, werden weder Dokumente
noch Mandanten gelöscht. Der externe Penetrationstest folgt nach dem Start bis Ende März 2027
auf getrennter Testinstanz. Der Sicherheits-Workflow (#1009) wird nach erledigter Auswertung
42.6 aktiviert.

SR-B11-02 ist umgesetzt und ausgeliefert (19.12.2026), betriebliche Nachprüfung erfolgt.

Die private KI-Freigabe wurde am 17.12. gesetzt; die zugehörige Ausnahme in Spec 05 ist mit #1488
gemergt.

## Übersicht

| Spec | Erledigte Checkboxen | Offene Checkboxen | Status und Beleg |
|---|---:|---:|---|
| 01 Archiv-Kern | 59 | 25 | **offen**: 31.2, 31.4–31.9 und weitere Betriebsaufgaben; 31.3 ist abgehakt. [Tasks](../.kiro/specs/01-archiv-kern/tasks.md), [Go/No-go](betrieb/go-no-go-18-12.md) |
| 02 Abgleich und Chat | 17 | 11 | **offen**: 6.2 und 9.1; neun nicht abgehakte Einträge sind als entfallen markiert. [Tasks](../.kiro/specs/02-abgleich-chat/tasks.md), [Chat-Prüfliste](abnahme/chat.md) |
| 03 Zweiter Mandant | 16 | 8 | **offen**: unter anderem Vertrag, Mandant, Isolation und Abnahmen. [Tasks](../.kiro/specs/03-zweiter-mandant/tasks.md), [Abnahmen 12.3/12.4](abnahme/03-12.3-sicherheit.md) |
| 04 Wissensbasis | 39 | 8 | **offen**: fünf aktive Aufgaben und die optionale O.4; O.5 ist übernommen, O.6 entfällt. [Tasks](../.kiro/specs/04-wissensbasis/tasks.md), [Abnahme 25.6](abnahme/04-25.6-wissen.md) |
| 05 Mandantenkonfiguration | 15 | 1 | **offen**: Abnahme 18.7. [Tasks](../.kiro/specs/05-mandanten-konfiguration/tasks.md) |
| 06 Verwaltung und Einstellungen | 36 | 2 | **offen**: Abnahmen 21.6 und 26.5. [Tasks](../.kiro/specs/06-verwaltung-einstellungen-benutzer/tasks.md), [Verwaltung](abnahme/06-21.6-verwaltung.md), [Mein Konto](abnahme/06-26.5-mein-konto.md) |
| 07 Einführung und Hilfe | 13 | 0 | **erledigt** gemäss Checkboxen der Taskdatei. [Tasks](../.kiro/specs/07-einfuehrung-hilfe/tasks.md) |
| 08 Löschung nach revDSG | – | – | Entwurf ohne Taskdatei und Umsetzungsaufgaben; [Design](../.kiro/specs/08-loeschung-revdsg/design.md). |
| 09 Produktivimport | 31 | 12 | **offen**: 29.10 ist lokal geprobt, das Gate aber nicht bewertet; Scanner, 29.15, Echtbeleg-Gate und Import bleiben offen. [Tasks](../.kiro/specs/09-produktivimport/tasks.md), [Probelauf](abnahme/09-probelauf.md) |
| 10 Bereitstellung | 0 | 14 | **offen**, spätere Planung ab Januar 2027 gemäss Taskdatei. [Tasks](../.kiro/specs/10-bereitstellung/tasks.md) |
| 11 Steuerunterlagen | 13 | 5 | **offen**: Aufbewahrung, Löschung, PDF-Mappe und Abnahmen. [Tasks](../.kiro/specs/11-steuerunterlagen/tasks.md) |
| 12 Startseite personalisieren | 14 | 1 | **offen**: Abnahme 41.4 auf iPhone und Computer. [Tasks](../.kiro/specs/12-startseite-personalisierung/tasks.md) |
| 13 Security Review | 50 | 19 | **offen**: Betriebsprüfung, Bericht und Nachprüfung sind nicht vollständig abgeschlossen; zu 44.7 siehe unten. [Tasks](../.kiro/specs/13-security-review/tasks.md), [Abschlussbericht](sicherheit/abschlussbericht-2026-12.md) |
| **Total** | **303** | **106** | 12 Taskdateien der Specs 01–13; Spec 08 ohne Aufgabenplan. |

Gezählt wurden alle Markdown-Checkboxen in den 12 verlinkten `tasks.md`, auch
optionale Einträge; eine Checkbox zählt unabhängig von Teilnachweisen einmal.
Die 107 nicht abgehakten Checkboxen umfassen 11 ausdrücklich entfallene und
2 ersetzte beziehungsweise übernommene Einträge: entfallen sind 02 8.1–8.6
und O.1–O.3, 04 O.6 und 09 28.11; ersetzt beziehungsweise übernommen sind
01 5.11 und 04 O.5. Damit verbleiben 94 aktive
offene Einträge; darin enthalten sind die drei optionalen Aufgaben 01 O.8,
01 O.11 und 04 O.4 sowie die 14 später geplanten Aufgaben von Spec 10.
Abhängigkeiten, Freigaben und manuelle Nachweise bleiben massgeblich.

## Zwingend für die Produktivsetzung

**Stand:** Go für Stufe B am 18.12. ohne echte Belege erteilt; echte Eingänge und Kopien
echter Belege bleiben geschlossen. Der Entscheid für echte Belege (31.8) ist
separat und offen. Version 1.0 gilt erst mit dieser Freigabe. Der aktive Penetrationstest folgt
nach dem Start bis Ende März 2027 auf einer getrennten Testinstanz mit externem
Prüfer (Entscheid Fabian 19.12.2026). [Go/No-go](betrieb/go-no-go-18-12.md),
[Checkliste echte Belege](betrieb/start-echtbelege.md).

**Fabians Entscheid zu 44.7 vom 16.12.2026:** Prüfliste Betrieb, passive
ZAP-Baseline und Freigabe des Abschlussberichts blockieren den Wechsel nicht;
sie bleiben vor den ersten echten Belegen erforderlich. Der Abschlussbericht
ist nicht freigegeben, die Bedingungen und der Taskhaken bleiben offen.
[Go/No-go](betrieb/go-no-go-18-12.md),
[Entscheidungsblatt](sicherheit/abnahme-44-7-entscheidungsblatt.md),
[Tasks 44.6/44.7](../.kiro/specs/13-security-review/tasks.md).

### A. Wechsel auf Stufe B ohne echte Belege und verbleibende Nachweise

| Voraussetzung | Aufgabe | Status und Beleg | Termin |
|---|---|---|---|
| Stufenwerte und Repo-Prüfungen | Spec 01, 31.2 | **offen**; der Speicherbudget-Patch im Deploy-Workflow ist übernommen, ein Betriebsnachweis fehlt. [Patchstand](betrieb/workflow-patches-stand.md), [Tasks](../.kiro/specs/01-archiv-kern/tasks.md) | 17.12. |
| Speichermessung und Schutzmassnahmen | Spec 01, 31.3 | **erledigt** gemäss Taskdatei und [Messbericht](spikes/stufe-a-speicher.md); die gesonderte Prüfung beim Wechsel bleibt erforderlich. | 17.12. |
| Sicherung und vollständige Restore-Probe | Spec 01, 31.4 | **offen**; die Stufe-B-Probe bestand am 17.12. für beide Mandanten. Ergänzende Prüfungen bleiben offen; Details und Nachweisgrenzen stehen im [Laufprotokoll](betrieb/restore-probe-lauf-2026-12.md). | Ergänzende Prüfungen vor echten Belegen |
| Überwachung und Alarmierung | Spec 01, 31.5 | **offen**; Auftragsalarm-Testmails für beide Mandanten am 18.12. zugestellt und bestätigt; übrige Nachweise offen. [Überwachungsstatus](betrieb/ueberwachung-stufe-b.md) | vor 31.8 |
| Synthetischer Probelauf | Spec 09, 29.10 | **teilweise lokal geprobt**; kein vollständiger Scan, Stage-A-Lauf und Gate nicht bewertet. [Abnahmebericht](abnahme/09-probelauf.md), PR #1262 | vor Schreibstopp 16.12. |
| Security-Abnahme Priorität 1 | Spec 13, 44.7 | **offen**; die passive Staging-Baseline ist dokumentiert (#1468), Prüfliste und Berichtsfreigabe bleiben offen. [Go/No-go](betrieb/go-no-go-18-12.md), [Entscheidungsblatt](sicherheit/abnahme-44-7-entscheidungsblatt.md) | Bedingungen vor 31.8 |
| Wechsel, Bereinigung und Stufe-B-Start | Spec 01, 31.7 | **teilweise erfolgt, insgesamt offen**; Deploy 16.12., Bereinigung und Nachweise ausstehend. [Wechselprotokoll-Vorlage](abnahme/wechsel-stufe-b-vorlage.md), [Drehbuch](betrieb/wechsel-stufe-b.md) | Bereinigung frühestens 17.12., 13:22 Uhr, nach allen Prüfungen |
| Go/No-go Stufe B ohne echte Belege | Fabian | **Go erteilt** am 18.12.; 31.8 betrifft separat echte Belege. [Go/No-go](betrieb/go-no-go-18-12.md), [Tasks](../.kiro/specs/01-archiv-kern/tasks.md) | 18.12. |
| Leistungsmessung | Spec 01, 31.6 | **offen**; kein Wechsel- oder Go-Gate, aber weiterhin geschuldet. [Messvorbereitung](betrieb/leistungsmessung-stufe-b.md) | nach dem Start |

Der Stopp von Stufe A am 16.12. um 13:22 Uhr und der B-Deploy um 14:07 Uhr
sind erfolgt. Die Bereinigung am 17.12. setzt voraus, dass alle betroffenen
Sperren abgelaufen sind und seit dem letzten Upload mindestens 24 Stunden
vergangen sind; andernfalls ist die Bereinigung zu verschieben. Ein
PR, Merge oder grüner Repository-Test belegt keinen erfolgreichen Betrieb.

**Fabian / Infra nach dem Deploy:** Verbleibende wechselrelevante Nachweise zu
Restore, Überwachung und synthetischem Probelauf erbringen und bewerten;
nicht prüfbare Punkte der erfolgten Mandantenprüfung und den Schreibschutz separat
nachweisen. [Go/No-go](betrieb/go-no-go-18-12.md),
[Mandantenablauf](betrieb/produktivgang-beide-mandanten.md),
[Wechseldrehbuch](betrieb/wechsel-stufe-b.md).
Die Zustellung der Auftragsalarm-Testmails ist bestätigt; die übrigen Nachweise und die
Bedingungen zu 44.7 bleiben vor 31.8 erforderlich (Entscheid Fabian 16.12.2026).
[Überwachungsstatus](betrieb/ueberwachung-stufe-b.md).

**Als Nächstes:** Offene Teile der Prüfliste Betrieb, Bedingungen zu 44.7 und
Freigabe des Abschlussberichts vor echten Belegen nachweisen. Den verbliebenen
Stufe-A-Test-Bucket nur nach Trockenlauf und Freigabe löschen.
Go-Probe und Rauchtest sind am 19.12. bestanden. [Go/No-go](betrieb/go-no-go-18-12.md),
[Rückweg](betrieb/rueckweg-wechsel.md).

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
| Infra-Review 47 / Punkt 1 | Infrastruktur-Prüfpunkt 1 | hoch | nachgeprüft |
| Infra-Review 47 / Punkt 2 | Infrastruktur-Prüfpunkt 2 | hoch | nachgeprüft |

Registerabgleich und Restpunkte bleiben gemäss
[Entscheidungsblatt](sicherheit/abnahme-44-7-entscheidungsblatt.md) offen.

| Kennung | Neutraler Titel | Stufe | Status |
|---|---|---|---|
| SR-B11-01 | Befund B11-01 | mittel | Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen |
| SR-B11-02 | Zugang zu Verwaltungsfunktionen | mittel | umgesetzt und ausgeliefert (19.12.2026), betriebliche Nachprüfung erfolgt |
| SR-B12-03 | Befund B12-03 | mittel | nachgeprüft |
| SR-B13-04 | Konfiguration der Sicherungsüberwachung | mittel | behoben; Restrisiko des nicht ausgelösten Alarms angenommen (Fabian, 19.12.2026) |
| SR-B14-01 | Befund B14-01 | mittel | nachgeprüft; Betriebsnachweis erbracht |

### B. Vor echten Belegen und vor dem Import des Bestands

Ein Stufe-B-Go ohne echte Belege hebt diese Gates nicht auf. Echte Belege
bleiben bis zur gesonderten Freigabe nach 31.8 ausgeschlossen; die weiteren
Abhängigkeiten der Specs gelten danach weiter.

| Voraussetzung | Aufgabe | Status und Beleg |
|---|---|---|
| Startwerte der Vollständigkeitsregeln | Spec 09, 29.8a | **offen**. [Tasks](../.kiro/specs/09-produktivimport/tasks.md) |
| Scanner und Weg nach aussen | Spec 09, 28.4 und 28.6 | **offen**; Einrichtung nicht belegt. [Tasks](../.kiro/specs/09-produktivimport/tasks.md), [Probelauf-Anleitung](betrieb/probelauf-synthetisch.md) |
| Synthetischer Probelauf | Spec 09, 29.10 | **lokal geprobt**; das Gate vor dem Schreibstopp bleibt offen. [Abnahmebericht](abnahme/09-probelauf.md) |
| Jahresregel und Prüfung bei der Umstellung | Spec 09, 29.11 und 30.2a | **29.11 abgehakt**, manueller Steuerjahresabschluss und Prüfung 30.2a bei Fabian offen. [Tasks](../.kiro/specs/09-produktivimport/tasks.md), [Mandanten-Go](betrieb/privater-mandant-go.md) |
| Gate Echtbelege | Spec 09, 30.1 | **offen**; erst nach Behebung der hohen Befunde, 44.7 und gesondertem Entscheid 31.8. [Go/No-go](betrieb/go-no-go-18-12.md) |
| Restore-Probe auf Stufe B vor Bestandsimport | Spec 01, 31.9 | **offen**; zeitlich nachgelagert und kein Nachweis durch 31.4. [Tasks](../.kiro/specs/01-archiv-kern/tasks.md), [Go/No-go](betrieb/go-no-go-18-12.md) |
| Umstellung, digitaler und Papierbestand, Abschluss | Spec 09, 30.2–30.5 | **offen**. [Tasks](../.kiro/specs/09-produktivimport/tasks.md) |
| Externer Penetrationstest | Spec 13, 45.4 | **offen**; nach dem Start bis Ende März 2027, getrennte Testinstanz und externer Prüfer. [Tasks](../.kiro/specs/13-security-review/tasks.md), [Go/No-go](betrieb/go-no-go-18-12.md) |

### C. Weitere offene Aufgaben und Abnahmen

| Bereich | Status und Beleg |
|---|---|
| Spec 01, ältere Betriebsaufgaben 5.4–5.10 | **offen** gemäss [Taskdatei](../.kiro/specs/01-archiv-kern/tasks.md). PR #1229 aktualisiert Dokumentation, die offenen Taskhaken und erforderlichen Betriebsnachweise bleiben bestehen. |
| Spec 02 | **offen**: 6.2 Postfach und 9.1 Chat-Prüfliste; die Abnahme-Checkliste ist vorbereitet, nicht ausgeführt. [Tasks](../.kiro/specs/02-abgleich-chat/tasks.md), [Chat-Abnahme](abnahme/chat.md) |
| Spec 03 | **offen**: acht Checkboxen, einschliesslich Abnahmen 12.3/12.4. [Tasks](../.kiro/specs/03-zweiter-mandant/tasks.md), [Sicherheitsabnahme](abnahme/03-12.3-sicherheit.md), [Webseitenabnahme](abnahme/03-12.4-webseite.md) |
| Spec 04 | **offen**: 13.1, 13.7, 16.2, 19.6 und 25.6; O.4 ist optional, O.5 übernommen und O.6 entfällt. [Tasks](../.kiro/specs/04-wissensbasis/tasks.md), [Abnahme 25.6](abnahme/04-25.6-wissen.md) |
| Spec 05 | **offen**: 18.7 zur Probe im Eingangskorb und Abnahme; 18.6 ist abgehakt. [Tasks](../.kiro/specs/05-mandanten-konfiguration/tasks.md) |
| Spec 06 | **offen**: Abnahmen 21.6 und 26.5; Dokumente vorhanden, Abnahmen nicht abgehakt. [Tasks](../.kiro/specs/06-verwaltung-einstellungen-benutzer/tasks.md), [Verwaltung](abnahme/06-21.6-verwaltung.md), [Mein Konto](abnahme/06-26.5-mein-konto.md) |
| Spec 09 | **offen**: 28.4, 28.6, 29.8a, 29.10, 29.15 und 30.1–30.5 einschliesslich 30.2a; 29.11 ist abgehakt, der manuelle Steuerjahresabschluss bleibt bei Fabian. 28.11 ist als entfallen markiert. [Tasks](../.kiro/specs/09-produktivimport/tasks.md), [Probelaufbericht](abnahme/09-probelauf.md) |
| Spec 10 | **offen**, alle 14 Aufgaben; Umsetzung frühestens Januar 2027 gemäss [Taskdatei](../.kiro/specs/10-bereitstellung/tasks.md). |
| Spec 11 | **offen**: 32.2, 32.3, 34.3, 35.3 und 35.4. Bis zur fachlichen Freigabe 32.3 keine physische Löschung. [Tasks](../.kiro/specs/11-steuerunterlagen/tasks.md) |
| Spec 12 | **offen**: Geräteabnahme 41.4. [Tasks](../.kiro/specs/12-startseite-personalisierung/tasks.md) |
| Spec 13 | **offen**: 20 Checkboxen, unter anderem Review- und Betriebstests sowie Nachprüfung. Fabians Entscheid zu 44.7 und die offenen Bedingungen sind oben getrennt aufgeführt. [Tasks](../.kiro/specs/13-security-review/tasks.md), [Abschlussbericht](sicherheit/abschlussbericht-2026-12.md) |

### Änderungen seit PR #1377 (kein vollständiger Betriebsnachweis)

| Bereich | Umsetzung und Statusgrenze |
|---|---|
| Security-Review | Erste Lesungen und Nachweise nachgeführt (#1258, #1396, #1398, #1404, #1407, #1409, #1415, #1423). Status der Befunde und 44.7 siehe oben; [Bericht](sicherheit/abschlussbericht-2026-12.md). |
| Sicherung und Restore | Mehrmandantenfähigkeit und Restore-Werkzeuge ergänzt (#1385, #1406, #1411, #1414, #1430). Der begrenzte Systemlauf ist in [#1419](betrieb/restore-probe-lauf-2026-12.md) dokumentiert; 31.4 und 31.9 bleiben offen. |
| Beide Mandanten | Go-Prüfung, Seed und Tests ergänzt (#1389, #1392, #1431, #1435); Ergebnis nach Anlage geklärt (#1434). Die Auftragsalarm-Testmails für beide Mandanten wurden am 18.12. zugestellt und bestätigt. [Lokale Generalprobe](betrieb/generalprobe-beide-mandanten-2026-12-16.md) ist kein Betriebsnachweis; [Mandantenprüfung](betrieb/mandant-pruefen.md). |
| Jahresregel und Export | Jahresregel zusätzlich getestet (#1387, #1391); Jahresexport für den privaten Mandanten ergänzt (#1429). Tatsächlicher Jahreswechsel und Prüfung bei der Umstellung bleiben offen. [Mandanten-Go](betrieb/privater-mandant-go.md), [Tasks](../.kiro/specs/09-produktivimport/tasks.md). |
| Deploy und Go-Ablauf | Deploy 16.12., 14:07 Uhr erfolgt; Bereinigung und weitere Betriebsnachweise offen. [Mandantenablauf](betrieb/produktivgang-beide-mandanten.md), [Vorflug](betrieb/vorflug.md). |
| Prüfungen | Realm-, Rauch-, Prüflauf- und Stabilitätstests ergänzt (#1388, #1424, #1426, #1433); CI-Berichte und übrige Abhängigkeits- oder Teständerungen ändern keinen Taskhaken. [Flake-Bericht](betrieb/flake-bericht-2026-12-16.md). |
| Verarbeitung | Ergänzungen an Verarbeitung und KI (#1408, #1416, #1417, #1422, #1428, #1432); keine betriebliche Abnahme daraus ableiten. |

### Merges nach #1434 bis #1459

| Bereich | Einordnung |
|---|---|
| Go und Betrieb | #1437, #1438, #1441, #1443, #1444, #1442, #1451 und #1455 führen Planung, Generalprobe und Betriebsstand nach; #1446 ergänzt die Mandantenanlage, #757 die Stufenwerte und #1459 die lesende Bucket-Zuordnung. Kein Merge ersetzt einen Betriebsnachweis. |
| Überwachung und Security | #1449 ergänzt den Auftragsalarm; mit dem Deploy vom 17.12. ausgerollt, Testmails am 18.12. bestätigt. #1448 und #1450 ergänzen die Betriebsprüfung. 31.5 und 44.7 bleiben offen. |
| KI und Stichprobe | #1445 ergänzt die Aufgaben 18.6 und 18.7 für nach dem Go; #1452, #1453 und #1457 behandeln Anweisung und Golden-Lauf. Die private KI-Freigabe wurde am 17.12. gesetzt; die zugehörige Ausnahme in Spec 05 ist mit #1488 gemergt. |
| Qualität und Abhängigkeiten | #1436, #1439, #1440, #1399, #1447, #1454, #1456 und #1460 betreffen Verarbeitung, Tests, Abhängigkeiten und CI; daraus folgt kein neuer Taskhaken. |

### Nachträge ab #1460

#1460 ergänzt einen Download-Test, #1459 die lesende Bucket-Zuordnung und #1463 den
Aufgaben- und Betriebsstand. Fabian hat Prompt v8 nach dem Gate-Lauf (#1462) am 16.12.
abgenommen. #1464 hat die Gate-Kennung auf `main` übernommen; `GATE_KENNUNG` ist seit dem
Deploy `de6c2f5a0` wirksam. Die Abnahme ersetzt nicht das Go für echte Belege. Die private KI-Freigabe wurde am 17.12.
gesetzt; die zugehörige Ausnahme in Spec 05 ist mit #1488 gemergt.

Seit #1463 folgten #1468 (passive Baseline), #1464 (Gate-Kennung), #1470 (PWA),
#1471 (Umfang des Go-Rauchtests), #1472 (Überwachungstests), #1473 (Restore-Tests),
#1474 (Prüflauftest), #1475 (Review-Punkte), #1476 (Browser-Tests), #1465
(Geschäftsjahr und Gate-Stand), #1461 (Testabgleich) und #1466 (weitere Tests).
Die damalige Zählung ergab 294 erledigte und 107 offene Checkboxen; die Merges ersetzen
keine offenen Betriebsnachweise.

Am 17.12. wurden #1467, #1477, #1478, #1479, #1481, #1483, #1485, #1486,
#1488 und #1490 gemergt. #1486 war mit dem dritten Deploy ausgerollt; #1490
war am 17.12. noch nicht deployt.
#1488 enthält die zugehörige Ausnahme zu Spec 05; die private KI-Freigabe
wurde am 17.12. gesetzt. Kein Merge ersetzt einen Betriebsnachweis; Taskhaken
bleiben unverändert.

Die vollständigen Aufgaben, Abhängigkeiten und allfälligen Teilnachweise stehen
in den verlinkten `tasks.md`-Dateien. Für Spec 08 ist der Status im
[Design](../.kiro/specs/08-loeschung-revdsg/design.md) festgehalten.

**Aktueller Stand: 19.12.2026.**

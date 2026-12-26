# Entscheidungsblatt: Security-Abnahme 44.7

**Stand: 21.12.2026 (erste Fassung 13.12.).** Fabian hat den Abschlussbericht am 21.12.2026
freigegeben und die Security-Abnahme 44.7 erteilt. Dieses Blatt ist kein Betriebsnachweis.

**Entscheid Fabian vom 16.12.2026:** Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des
Abschlussberichts blockieren den Wechsel nicht mehr. Sie bleiben vor den ersten echten Belegen
und dem gesonderten Go 31.8 erforderlich.

**Entscheid Fabian vom 12.12.2026:** Geplant ist ein Go für Stufe B am 18.12.
ohne echte Belege; echte Eingänge und Kopien echter Belege bleiben ausgeschlossen.
Die Bedingungen für 44.7 gelten nach dem Entscheid vom 16.12. vor 31.8. Der aktive Pentest folgt nach 44.7
und nach Behebung der Hoch-Befunde auf einer getrennten Testinstanz durch einen
menschlichen Prüfer. Die gesonderte Freigabe 31.8 für echte Belege bleibt offen;
die übrigen Wechselvoraussetzungen bleiben bestehen. 31.6 darf nach dem Start
erfolgen. Massgeblich ist die [Go/No-go-Liste](../betrieb/go-no-go-18-12.md).

**Entscheide Fabian vom 19.12.2026:** Version 1.0 gilt erst mit der Freigabe 31.8.
SR-B11-01: Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen.
Echte Belege dürfen während der Beobachtung beginnen; die übrigen Voraussetzungen bleiben bestehen.
SR-B11-02: umgesetzt und ausgeliefert (19.12.2026), betriebliche Nachprüfung erfolgt.
SR-B13-03 bleibt bis zur ersten Löschung echter Daten angenommen; vorher muss das Verfahren
stehen und es werden weder Dokumente noch Mandanten gelöscht. Der aktive Pentest folgt nach
dem Start bis Ende März 2027 auf einer getrennten Testinstanz mit externem Prüfer. Der
Sicherheits-Workflow (#1009) ist aktiv; der letzte Lauf auf `main` am 20.12.2026 war grün.

Für das Go zu echten Belegen genügt je Missbrauchsfall ein Nachweis der wichtigsten Abwehr;
weitere Nachweise folgen bis 31.03.2027 zusammen mit 45.4 (Fabian, 19.12.2026).
Der [Abgleich](review-2026-12.md#liste-der-angriffs-tests) belegt diesen Massstab für alle 46 Fälle; 44.2 ist abgeschlossen.

**Entscheide Fabian vom 20.12.2026:** SR-B4-03 und SR-B6-04: Restrisiko bis zur
Umsetzung angenommen. SR-B3-08: weitere Nachweise bis 31.03.2027. SR-B14-03 und
SR-B14-04: Nachbesserung im Archiv vor dem Start, Überwachung nach dem Start.
Die Nachprüfung des Archivteils ist inzwischen bestanden; die Überwachung bleibt offen.

MF-38: Umgebungsnachprüfung am 20.12.2026 lesend durch Claude nachgeprüft, bestanden.

**Stand 20.12.2026:** Die Sicherung lief von 16:57 bis 17:12, war erfolgreich und ist in
der Zweitkopie enthalten. Die Restore-Probe lief von 17:18 bis 17:42 und bestand für beide
Mandanten aus der Zweitkopie derselben Tages-Sicherung; je 34 Versionen, Sperrprüfung und
Prüflauf mit 0 Abweichungen. A13: lokale Probe mit synthetischen Daten bestanden (#1644);
Fabian entschied am 20.12.2026, dass sie für das Go genügt. Den Weg auf eine neue VPS bis
31.01.2027 beschreiben; eine Probe auf einer echten neuen VPS folgt bis 31.03.2027. Die
[Nachweise](../abnahme/restore-probe-nachweise.md) sind verlinkt.

**Prüfliste Betrieb, 20.12.2026:** A09 und S01 bestanden; P-B11-03 lesend durch Claude
geprüft, ohne Abweichung. P-B11-09: Belegung deutlich unter 80 %, Alarmschwelle 80 % im
Monitoring aktiv. A14: Notfallunterlagen laut Fabian bereitgestellt, versiegelt und versorgt,
ohne privaten Probe-Schlüssel; nicht durch Claude geprüft. P-B11-05: Ablage, Berechtigungen
und Bereinigung ohne Abweichung; Verschlüsselung des Datenträgers nicht belegt, Restrisiko
angenommen bis 31.03.2027 (Fabian, 20.12.2026). P-B11-06 bestanden; zweiter Faktor befristet
angenommen bis 31.03.2027 (Fabian, 19.12.2026). Alle Punkte der Prüfliste sind belegt oder
durch Entscheid gedeckt; Fabian hat die Prüfliste am 20.12.2026 abgenommen. Einzelheiten: [Prüfliste](pruefliste-betrieb.md).

## Befundübersicht

Gezählt sind die Befundzeilen mit Stufe und Status in der Befundliste des
[Abschlussberichts](abschlussbericht-2026-12.md). Abgeglichene Zweitlesungs-Kennungen,
die bestehende Befunde ergänzen, werden nicht doppelt gezählt. Infrastruktur-Review 47
ist separat zu führen; diese Tabelle bildet die 142 öffentlichen Kurzformen ab (132 aus dem Abschlussbericht und zehn aus B16), nicht
alle Befunde.

| Stufe | Anzahl | Nachgeprüft | Code geprüft; Betriebsnachweis offen | Umgesetzt / behoben | Offen | In Arbeit | Teilweise | Angenommen |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| kritisch | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| hoch | 7 | 7 | 0 | 0 | 0 | 0 | 0 | 0 |
| mittel | 30 | 25 | 0 | 1 | 0 | 0 | 1 | 3 |
| tief | 52 | 16 | 0 | 0 | 16 | 6 | 11 | 3 |
| Hinweis | 53 | 9 | 0 | 1 | 34 | 0 | 8 | 1 |

Die Stufenzahlen beruhen auf den 142 Zeilen des öffentlichen Kurzformenregisters;
die zwei Hoch-Befunde aus Infrastruktur-Review 47 sind separat zu zählen. «Code
geprüft; Betriebsnachweis offen» bleibt von «Nachgeprüft» getrennt. Die Registerwerte
`teilweise umgesetzt` und `teilweise nachgeprüft` werden unter «Teilweise» zusammengefasst;
«bestanden mit Rest» zählt ebenfalls als «Teilweise», «nicht bestanden» als «Offen»,
ausser wenn Fabian das Restrisiko angenommen hat;
der jeweilige Rest bleibt offen. `umgesetzt` und `behoben` belegen keine Nachprüfung. Der Bericht
führt `angenommen` ausdrücklich: SR-B3-07 und SR-B5-04 (11.12.2026), SR-B4-03 und
SR-B6-04 (20.12.2026), SR-B9-05
(08.12.2026), SR-B12-02 (15.12.2026), SR-B13-03 und SR-B11-01 bis zur Durchsetzung (19.12.2026).
Offene Aufgaben oder Restpunkte werden nicht allein durch
einen nachgeprüften Teilnachweis geschlossen.

Die Statusverteilung wurde am 20.12.2026 mit dem öffentlichen Register abgeglichen und am 26.12.2026
mit den Statuswerten aus [review-2026-12.md](review-2026-12.md) neu gezählt (#1790). Der
Review-Bericht enthält die Einzelstände der Nachprüfung 44.6 vom 20.12.2026 (Claude);
SR-B13-02 und SR-B13-05 sind nachgeprüft,
die befristeten Annahmen dazu entfallen. SR-B8-03 ist nachgeprüft; SR-B12-02 ist
angenommen. SR-B11-01 ist bis zur Durchsetzung angenommen (Fabian, 19.12.2026) und wird unter «Angenommen» gezählt.

### Nachprüfung 44.6 vom 20.12.2026 (Claude)

| Kennung | Neutraler Titel | Stufe | Status |
| --- | --- | --- | --- |
| SR-B1-Z2 | Mandantenbezug beim Export | tief | bestanden |
| SR-B1-Z4 | Regeln für Datenbankzugriffe | Hinweis | bestanden mit Rest |
| SR-B3-04 | Sichtregeln im Eingangskorb | Hinweis | bestanden |
| SR-B3-05 | Rechteprüfung der Webseitenfreigabe | tief | bestanden mit Rest |
| SR-B3-08 | Zuordnung der Laufzeittests | tief | nicht bestanden; weitere Nachweise bis 31.03.2027 offen |
| SR-B3-Z2 | Rechteprüfung von Importentwürfen | tief | bestanden |
| SR-B4-02 | Quellangaben im Protokoll | tief | bestanden |
| SR-B4-03 | Vertrauensnetz | tief | nicht bestanden; Restrisiko bis zum nächsten Infra-Wartungsfenster angenommen |
| SR-B4-04 | Schlüsselereignisse | tief | teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen |
| SR-B4-Z1 | Löschschutz-Prüfung beim Wechsel | mittel | nachgeprüft am 20.12.2026 (Claude), bestanden |
| SR-B5-05 | Grenzen der Stapelvorschau | tief | nachgeprüft, bestanden |
| SR-B5-Z3 | Ressourcen bei Uploads | tief | teilweise nachgeprüft, bestanden mit Rest |
| SR-B6-03 | Zuordnung der Mail-Kanäle | tief | bestanden mit Rest |
| SR-B6-04 | Mengen und Vorrang der Eingangskanäle | tief | nicht bestanden; Restrisiko bis zur Umsetzung nach dem Start angenommen |
| SR-B7-03 | Erfassung: Ausgabegrenzen | tief | bestanden mit Rest |
| SR-B8-Z5 | Tabellenregeln und Tests | tief | bestanden |
| SR-B9-03 | Zuordnung von Aufnahmen | tief | bestanden |
| SR-B9-04 | Browser-Richtlinie | tief | bestanden |
| SR-B12-06 | Fehlermeldungs-Workflow: Herkunft der Läufe | tief | bestanden |
| SR-B14-02 | Protokoll fehlgeschlagener Schlüsselprüfungen | tief | bestanden |
| SR-B14-03 | Protokoll der Anfragegrenzen | tief | teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen (46.164) |
| SR-B14-04 | Protokoll bei Schreibfehler der Verweigerung | tief | teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen (46.165) |
| SR-B13-04 | Konfiguration der Sicherungsüberwachung | mittel | nachgeprüft, bestanden mit Rest; Restrisiko angenommen (Fabian, 19.12.2026) |
| SR-A426-01 | Robustheit des Mail-Abrufs | mittel | nachgeprüft, bestanden |
| SR-A426-02 | Robustheit des Wissenspaket-Imports | tief | nachgeprüft, bestanden |
| SR-A426-03 | Trennung von Bauen und Ausliefern | mittel | nachgeprüft, bestanden; unabhängig gemäss Entscheid Fabian vom 20.12.2026 (Behebung und Nachprüfung in getrennten Sessions, Merge durch Fabian) |
| SR-B6-08 | Rechte im Mail-Eingang | Hinweis | offen, nach dem Start |
| SR-B6-09 | Zuordnung zugelassener Absender | Hinweis | offen, nach dem Start |

## Befunde ab Stufe hoch

Offene Hoch-Befunde verhindern die Abnahme nach Requirement 8.2. Gemäss Entscheid
Fabian vom 12.12.2026 sind die Behebung der Hoch-Befunde Voraussetzung für den
aktiven Penetrationstest und echte Belege.

| Kennung | Neutraler Titel | Stufe | Status |
| --- | --- | --- | --- |
| SR-B2-01 | Laufzeit und Widerruf von Tokens des PWA-Clients | hoch | nachgeprüft und ausgeliefert |
| SR-B3-01 | Spur der Seitenvorschau von Stapeln im Zugriffsprotokoll | hoch | nachgeprüft |
| SR-B5-01 | Abschottung der Datei-Werkzeuge | hoch | nachgeprüft |
| SR-B6-01 | Absenderprüfung des E-Mail-Eingangs | hoch | nachgeprüft und ausgeliefert |
| SR-B6-02 | Schutz des gespeicherten Zugangs der Gmail-Quelle | hoch | nachgeprüft und ausgeliefert |
| SR-B8-01 | Rechte der Datenbank-Eigentümerrolle im Laufzeitbetrieb | hoch | nachgeprüft |
| SR-B8-04 | Aufbewahrung des Zugriffsprotokolls beim Mandantenabbau | hoch | nachgeprüft und ausgeliefert |
| Infra-Review 47 / Punkt 1 | Infrastruktur-Prüfpunkt 1 | hoch | behoben (Infra #49), nachgeprüft 15.12.2026 |
| Infra-Review 47 / Punkt 2 | Infrastruktur-Prüfpunkt 2 | hoch | behoben (Infra #50), nachgeprüft 15.12.2026 |

Die beiden Infra-Review-Kennungen verweisen nur auf nummerierte Punkte des privaten
Registers; die Titel sind neutrale Platzhalter, keine Befundbeschreibung. Sie sind
zusätzlich zu den sieben Hoch-Zeilen der öffentlichen Tabelle zu führen: zusammen neun
Hoch-Punkte, davon neun mit Nachprüfung (die beiden Infra-Punkte am 15.12.2026, siehe unten). Davon unberührt bleiben
offene Restpunkte und noch ausstehende Einstufungen.

Die Nachprüfungen stehen im [Review-Bericht](review-2026-12.md) und in
[Spec 13, Aufgaben 46.20, 46.23, 46.40–46.43, 46.60, 46.100–46.101, 46.120,
46.143, 46.146, 46.152–46.153 und 46.156](../../.kiro/specs/13-security-review/tasks.md);
die privaten Register sind am 20.12.2026 abgeglichen; die Statusfelder stimmen überein. Bei SR-B8-01 gilt für die Stufe vorsorglich `hoch`. Die Prüfliste Betrieb ist vollständig belegt.

Die folgenden Zeilen sind bereits in der obigen Registerzählung enthalten und
werden nicht zusätzlich gezählt:

| Kennung | Neutraler Titel | Stufe | Status |
| --- | --- | --- | --- |
| SR-B11-01 | Netzwerkzugriff der Dienste | mittel | Restrisiko bis zur Durchsetzung angenommen (Fabian, 19.12.2026); Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen |
| SR-B11-02 | Zugang zu Verwaltungsfunktionen | mittel | umgesetzt und ausgeliefert (19.12.2026), betriebliche Nachprüfung erfolgt |
| SR-B12-02 | Merge-Gate: Umfang der Schutzliste | mittel | angenommen (Fabian, 15.12.2026) |
| SR-B13-03 | Löschfolgen in Sicherungskopien | mittel | angenommen bis zur ersten Löschung echter Daten (Fabian, 19.12.2026) |
| SR-B12-03 | Deploy: Umfang der Geheimnisse je Umgebung | mittel | nachgeprüft (19.12.2026) |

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

## Entscheide Fabian vom 15.12.2026 und Nachprüfung
- SR-B11-01 und SR-B11-02: Annahmen vom 15.12. durch den Entscheid vom 19.12. ersetzt.
- SR-B12-02 | Merge-Gate: Umfang der Schutzliste | mittel | angenommen (15.12.2026).
- SR-B12-03: Einstufung `mittel` mit Auflage: Branch-Regel `main` und `v*` auf dem
  Environment `produktion`, doppelte Repo-Secrets löschen, SHA-Pinning aktivieren.
  Auflagen erfüllt und Nachprüfung am 19.12.2026 bestanden.

## Restrisiken und Fristen
- SR-B4-03 | Vertrauensnetz | tief | angenommen bis zur Umsetzung im nächsten Infra-Wartungsfenster (Fabian, 20.12.2026); Aufgabe 46.162 offen.
- SR-B6-04 | Mengen und Vorrang der Eingangskanäle | tief | angenommen bis zur Umsetzung nach dem Start (Fabian, 20.12.2026); Aufgabe 46.163 offen.
- SR-B3-08 | Zuordnung der Laufzeittests | tief | weitere Nachweise bis 31.03.2027 offen (Aufgabe 46.161).
- SR-B14-03 und SR-B14-04 | tief | Teil im Archiv bestanden, Überwachung nach dem Start offen (Aufgaben 46.164 und 46.165).
- MF-38 | Umgebungsnachprüfung | Stufe nicht festgelegt | nachgeprüft am 20.12.2026 (Claude), bestanden (Aufgabe 44.8).
- SR-B11-01: Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen. Echte Belege dürfen während der Beobachtung beginnen (Fabian, 19.12.2026). Restrisiko bis zur Durchsetzung angenommen.
- SR-B13-03: angenommen bis zur ersten Löschung echter Daten; bis das Verfahren steht, keine Löschung von Dokumenten oder Mandanten (Fabian, 19.12.2026; Verfahrensentwurf PR #1291).
- SR-B13-02 und SR-B13-05: am 15.12.2026 nachgeprüft; die befristeten Annahmen sind damit entfallen.
- P-B11-05 | Geheimnisdateien | Stufe nicht festgelegt | Verschlüsselung des Datenträgers nicht belegt; Restrisiko angenommen bis 31.03.2027 (Fabian, 20.12.2026).
- P-B11-06 | Identitätsverwaltung | Stufe nicht festgelegt | Bestanden 20.12.2026; Schutz gegen Durchprobieren eingeschaltet; zweiter Faktor befristet angenommen bis 31.03.2027 (Fabian, 19.12.2026); Neubeurteilung beim Penetrationstest.
- SR-B13-04 | Konfiguration der Sicherungsüberwachung | mittel | nachgeprüft am 20.12.2026 (Claude), bestanden mit Rest; Restrisiko angenommen (Fabian, 19.12.2026).
- A08 | Object-Storage-Berechtigungen | Stufe nicht festgelegt | Laut Fabian geprüft und am 20.12.2026 lesend bestätigt; Restrisiko angenommen bis 31.03.2027 (Fabian, 19.12.2026); Anbieter-Auskunft folgt nach dem Start.
- B13-P5 | Zugangsumfang der Probe | Stufe nicht festgelegt | Geprüft 20.12.2026; Restrisiko gemäss Entscheid vom 03.12.2026 angenommen, siehe ADR-008.
- A13 | Wiederaufbau auf neuer VPS | Stufe nicht festgelegt | Lokale Probe mit synthetischen Daten bestanden und für das Go ausreichend (Fabian, 20.12.2026); Beschreibung bis 31.01.2027, Probe auf einer neuen VPS bis 31.03.2027.
- Automatische Analyse (42.6) | Meldungen der Images | Befristet angenommen (Fabian, 19. und 20.12.2026); Liste nur privat; Überprüfung bei jedem Lauf, spätestens 31.03.2027.
- SR-B6-01 | Eine Ausnahme in der Zulassungsliste des privaten Mandanten; angenommen (Fabian, 19.12.2026); Absenderprüfung unverändert.
- 45.4 und 45.6 | Externer Penetrationstest und weitere Nachweise | Nach dem Start bis 31.03.2027.
- Verfahrensbeschreibung | Freigegeben und gültig ab dem Go; externes Gegenlesen bis 31.01.2027.

SR-B12-03 ist nachgeprüft, der Betriebsnachweis zu SR-B14-01 erbracht (19.12.2026).

## Entscheide und Handlungen für Fabian

| Entscheid / Handlung | Anleitung |
| --- | --- |
| Ein zulässiges Restrisiko mit Datum und Begründung annehmen. | [Spec 13, Requirement 7.6](../../.kiro/specs/13-security-review/requirements.md); [Review, Abschnitt «Weg eines Befunds»](review-2026-12.md) |
| Fünf Workflow-Entscheide nach dem Start mit je einer Empfehlung vorlegen (Entscheid Fabian, 20.12.2026); kein Gate für das Go. | [Workflow-Patches](../betrieb/workflow-patches.md) |
| Prüfliste Betrieb am 20.12.2026 durch Fabian abgenommen. | [Prüfliste Betrieb](pruefliste-betrieb.md) |
| Passive ZAP-Baseline am 16.12.2026 vollständig ausgeführt und bewertet; S01 am 20.12.2026 bestanden. | [ZAP-Anleitung](../betrieb/zap-baseline-staging.md) |
| Restore-Probe auf Stufe B am 20.12.2026 bestanden; A13 durch Entscheid gedeckt. | [Restore-Nachweisentwurf](../abnahme/restore-probe-nachweise.md) |
| Golden-Lauf vom 18.12.2026 abgenommen (19.12.2026). | [Spec 14, Aufgabe 47.11](../../.kiro/specs/14-qr-rechnung/tasks.md) |
| Bewusste Annahme der fehlenden unabhängigen Freigabe auf `main` als mittleres Restrisiko beachten: Entscheid Fabian vom 12.12.2026, bereits getroffen. | [Abschlussbericht, Restrisiken](abschlussbericht-2026-12.md#restrisiken) |
| Pentest nach dem Start bis Ende März 2027 durchführen; getrennte Testinstanz, externen Prüfer und Umfang festlegen. | [Spec 13, Aufgabe 45.4](../../.kiro/specs/13-security-review/tasks.md); [Abschlussbericht](abschlussbericht-2026-12.md) |
| Bericht am 21.12.2026 freigegeben und 44.7 erteilt; echte Belege bleiben bis zur gesonderten Freigabe ausgeschlossen. | [Spec 13, Requirement 8.2–8.3](../../.kiro/specs/13-security-review/requirements.md); [Go/No-go 18.12.](../betrieb/go-no-go-18-12.md); [Checkliste echte Belege](../betrieb/start-echtbelege.md) |

## Abnahme erteilt, wenn …

- jeder Bereich der Priorität 1 eine Abdeckungsnotiz hat;
- die Kurzformen aus B7, B12 und B14 öffentlich neutral zugeordnet und im Bericht
  berücksichtigt sind (mit PR #1258 erledigt; für SR-B7-Z2 bis Z6 keine passende ASVS-Anforderung anhand der öffentlichen Kurzformen);
- die Prüfliste Betrieb vollständig ausgefüllt und der Nachweis geschützt festgehalten ist;
- kein kritischer oder hoher Befund offen ist;
- jeder mittlere Befund nachgeprüft oder von Fabian als Restrisiko angenommen ist;
- die Nachprüfungen gemäss Spec 13, Requirement 7.5, abgeschlossen und im Bericht abgebildet sind;
- Fabian den Abschlussbericht ausdrücklich freigegeben und den Entscheid 44.7 im Go/No-go dokumentiert hat.

Die Abnahme erteilt weder das Go für echte Belege noch ersetzt sie den späteren
aktiven Penetrationstest. Für echte Belege gelten die gesonderte Freigabe und die
übrigen Nachweise der Go/No-go-Checkliste.

## Abschlussbericht

Der [Abschlussbericht 2026-12](abschlussbericht-2026-12.md)
wurde von Fabian am 21.12.2026 freigegeben.

## Empfehlung

Die Bedingungen der Abnahme nach Requirement 8.2 sind erfüllt oder durch Entscheide Fabians gedeckt. Aus Sicht der Prüfung spricht nach Freigabe dieses Berichts nichts gegen das Go 31.8. Die befristet angenommenen Restrisiken und die Nacharbeiten bis 31.01.2027 und 31.03.2027 sind in den Abschnitten «Restrisiken» und «Nacharbeiten mit Frist» des [Abschlussberichts](abschlussbericht-2026-12.md) aufgeführt.

Der Entscheid über das gesonderte Go für echte Belege bleibt offen für Fabian.

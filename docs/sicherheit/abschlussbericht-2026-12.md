# Sicherheitsabnahme Dezember 2026 – Abschlussbericht

## Zusammenfassung

**Stand: freigegeben durch Fabian am 21.12.2026.** Alle Bereiche der Priorität 1 (B1 bis B9 ohne öffentlichen Chat, B11 bis B14) sind gelesen und haben eine Abdeckungsnotiz; die Zweitlesungen für B1, B3, B5 und B8 sind erfolgt (Aufgaben 43.1 bis 43.14). Die automatische Analyse (42.6) ist ausgewertet, der Abgleich der Angriffs-Tests nach dem Go-Massstab ist abgeschlossen (44.2), und Fabian hat die Prüfliste Betrieb am 20.12.2026 abgenommen (44.4). Offen sind die Freigabe dieses Berichts und der Eintrag 44.7. B10 und der öffentliche Chat (Priorität 2) sowie B15 (Priorität 3) folgen vor dem Gate Phase 3.

Die öffentliche Kurzformenliste enthält 132 Einträge: keine kritisch, 7 hoch, 29 mittel, 48 tief und 48 Hinweise. Hoch: alle 7 nachgeprüft. Mittel: 25 nachgeprüft, 1 nachgeprüft mit angenommenem Rest (SR-B13-04) und 3 angenommen (SR-B12-02, SR-B13-03 sowie SR-B11-01 bis zur Durchsetzung). Die zwei Hoch-Befunde des
Infrastruktur-Reviews sind separat im privaten Register geführt und in diesen Zahlen nicht enthalten;
beide wurden am 15.12.2026 nachgeprüft. Die Zahlen sind eine Momentaufnahme der öffentlichen
Kurzformen und keine Aussage über noch ausstehende Prüfungen.

Entscheid Fabian vom 12.12.2026: **Go Stufe B ohne echte Belege**, erteilt am 18.12.2026. Die Hoch-Befunde sind behoben und nachgeprüft. Echte Belege bleiben bis zur Abnahme 44.7 und zum gesonderten Go 31.8 ausgeschlossen.

Das am 15.12.2026 vermerkte «Go für die Security-Abnahme 44.7» ersetzt die Abnahme nach Requirement 8.2 nicht. Deren Bedingungen sind heute erfüllt oder durch Entscheide gedeckt; es fehlt die Freigabe dieses Berichts durch Fabian.

**Entscheide Fabian vom 19.12.2026:** Version 1.0 gilt erst mit der Freigabe für echte
Belege nach 31.8. SR-B11-01: Beobachtung seit 19.12.2026 aktiv; Durchsetzung frühestens nach 14 Tagen. Restrisiko bis zur Durchsetzung angenommen.
Echte Belege dürfen während der Beobachtung beginnen; die übrigen Voraussetzungen bleiben bestehen.
SR-B11-02: umgesetzt und ausgeliefert (19.12.2026), betriebliche Nachprüfung erfolgt.
SR-B13-03 bleibt bis zur ersten Löschung echter Daten angenommen: Bis das Verfahren steht,
werden weder Dokumente noch Mandanten gelöscht. Der aktive externe Penetrationstest folgt
nach dem Start bis Ende März 2027 auf einer getrennten Testinstanz. Der Sicherheits-Workflow
(#1009) ist aktiv; der letzte Lauf auf `main` am 20.12.2026 war grün.

Für das Go zu echten Belegen genügt je Missbrauchsfall ein Nachweis der wichtigsten Abwehr;
weitere Nachweise folgen bis 31.03.2027 zusammen mit 45.4 (Entscheid Fabian, 19.12.2026).
Der [Abgleich](review-2026-12.md#liste-der-angriffs-tests) belegt diesen Massstab für alle 46 Fälle; 44.2 ist abgeschlossen.

**Entscheide Fabian vom 20.12.2026:** SR-B4-03 und SR-B6-04: Restrisiko bis zur
Umsetzung angenommen. SR-B3-08: weitere Nachweise bis 31.03.2027. SR-B14-03 und
SR-B14-04: Nachbesserung im Archiv vor dem Start, Überwachung nach dem Start.
Die Nachprüfung des Archivteils ist inzwischen bestanden; die Überwachung bleibt offen.

Wiederaufbau (A13): Die lokale Probe mit synthetischen Daten genügt für das Go; der Weg auf eine neue VPS wird bis 31.01.2027 beschrieben, eine Probe auf einer neuen VPS folgt bis 31.03.2027. Angenommene Meldungen der automatischen Analyse sind befristet und datiert in einer privaten Liste geführt; Überprüfung bei jedem Lauf, spätestens 31.03.2027. Die Verfahrensbeschreibung ist freigegeben und gilt ab dem Go; das externe Gegenlesen folgt bis 31.01.2027.

MF-38: Umgebungsnachprüfung am 20.12.2026 lesend durch Claude nachgeprüft, bestanden.

**Prüfliste Betrieb, 20.12.2026:** A09 und S01 bestanden; P-B11-03 lesend durch Claude
geprüft, ohne Abweichung. P-B11-09: geprüft. A14: Notfallunterlagen laut Fabian bereitgestellt, versiegelt und versorgt,
ohne privaten Probe-Schlüssel; nicht durch Claude geprüft. P-B11-05: Ablage, Berechtigungen
und Bereinigung ohne Abweichung; Verschlüsselung des Datenträgers nicht belegt, Restrisiko
angenommen bis 31.03.2027 (Fabian, 20.12.2026). P-B11-06 bestanden; Schutz gegen Durchprobieren im Verwaltungsbereich am 20.12.2026 eingeschaltet und nachgeprüft; zweiter Faktor befristet
angenommen bis 31.03.2027 (Fabian, 19.12.2026). Sicherung und Restore-Probe vom 20.12.2026 für beide Mandanten bestanden (A09 bis A12); A13 durch Entscheid gedeckt (siehe oben); B13-P6 laut Fabian erledigt, nicht durch Claude geprüft. Alle Punkte der Prüfliste sind belegt oder
durch Entscheid gedeckt; Fabian hat die Prüfliste am 20.12.2026 abgenommen. Einzelheiten und Nachweise:
[Prüfliste](pruefliste-betrieb.md).

## Quellstand

| Gegenstand | Stand |
| --- | --- |
| Grundlage der ursprünglichen Bereichslesungen | `357fef3b9d990c5c742ba2767afe775c0bf80be1`, 15.12.2026 |
| Lesende Betriebsnachprüfung durch Claude | 19.12.2026 |
| Lesende Betriebsprüfung | 20.12.2026; A08 und B13-P1 sind gesondert belegt beziehungsweise angenommen. B13-P6 laut Fabian erledigt, nicht durch Claude geprüft; Prüfliste durch Fabian abgenommen |
| Einzelne Lesungen und Prüfungen | Unterschiedliche ältere Stände; jeweils in den Abdeckungsnotizen des [Arbeitsberichts](review-2026-12.md) angegeben |
| Abgleich aller zwischen den Lesungen und dem obigen Stand geänderten Prüfbereiche | Grundlage der Bereichslesungen ist 357fef3b9 (15.12.2026). Alle danach bis zum ausgelieferten Stand 9b7999898 (20.12.2026) geänderten Teile wurden am 20.12.2026 je Prüfbereich B1 bis B15 abgeglichen (Claude): 116 Pull Requests mit Änderungen an Code, Betrieb, Workflows oder Werkzeugen. Für 109 liegt ein unabhängiges Review mit positiver Empfehlung am gemergten Stand vor; die übrigen sieben wurden beim Abgleich durchgesehen. Für die Zeit zwischen den ersten Lesungen (ab 07.12.2026) und dem Basisstand wurde das Vorliegen der Reviews geprüft: 206 Pull Requests, 173 mit positiver Empfehlung am gemergten Stand; von den übrigen wurden 13 nur nach Titel oder Umfang gesehen, vor allem Versionsupdates, Budgetwerte und CI. Keine neuen Befunde ab Stufe tief; zwei neue Hinweise (SR-B6-08, SR-B6-09) werden nach dem Start bearbeitet. Der Abgleich ersetzt weder die Prüfung der Bereiche B10 und B15 noch den externen Penetrationstest. |

Der Basis-Commit bezeichnet den ausgewerteten Dokumenten- und Quellstand, nicht eine erneute
Prüfung sämtlicher Änderungen oder den Commit dieses Berichts.

## Umfang und Methode

Massstab sind Spec 13, das [Bedrohungsmodell](bedrohungsmodell.md), das Endpunktinventar und
OWASP ASVS 5.0 Level 2; für die betroffenen Kapitel in B1 und B8 zusätzlich Level 3. Vorgesehen
sind insbesondere manuelle Erst- und unabhängige Zweitlesungen, Konfigurations- und
Inventarprüfung, automatische Analyse, lokale dynamische Prüfung und Angriffs-Tests sowie
Fabians Betriebsprüfung. Ergänzende Massstäbe gelten für API, KI und Plattform gemäss Spec 13.

Die Erstlesungen B7, B11, B12, B13 und B14 sind durchgeführt und öffentlich erfasst (PR #1258 und
Vorarbeiten); für SR-B7-Z2 bis Z6 ist keine passende ASVS-Anforderung zugeordnet. B10 und der öffentliche Chat folgen in
Priorität 2, B15 in Priorität 3. Die automatische Analyse (42.6) ist ausgewertet.
Die [Betriebsprüfliste](pruefliste-betrieb.md) ist erstellt und am 20.12.2026 durch Fabian abgenommen; alle Punkte sind belegt oder durch Entscheid gedeckt, die passive Staging-Baseline ist dokumentiert. Aktive Angriffs-Tests erfolgen
nicht mit echten Dokumenten. Betriebswerte und vertrauliche Nachweise gehören nicht in diesen
Bericht.

Der Basisstand enthält den B14-Nachtrag aus #1260 und die Kurzformen aus B7, B12 und B14 (#1258).

## Befundliste

Stand der öffentlichen Kurzformen zum 20.12.2026. Pro abgeglichenem
Befund eine Zeile; Kennungen der Zweitlesung, die im Arbeitsbericht einem Hauptbefund
zugeordnet sind, werden nicht doppelt gezählt. SR-B8-Z12 ist dort ausdrücklich kein eigener
Eintrag und wird nicht mitgezählt. Die Kurzformen B7, B11, B12, B13 und B14 sind seit dem 15.12.2026
enthalten; ihre Statuswerte folgen dem Arbeitsbericht. «Teilweise» bedeutet, dass ein Rest offen bleibt. Ein bestandenes
Nachprüfungsergebnis ist nicht gleichbedeutend mit dem Abschluss einer noch offenen
Gesamtaufgabe.

Die Ergebnisse der Nachprüfung 44.6 vom 20.12.2026 (Claude) sind nachgeführt.

| Kennung | Neutraler Titel | Stufe | Status |
| --- | --- | --- | --- |
| SR-B1-01 | Mandantenregister | tief | nachgeprüft |
| SR-B1-02 | Zusätzliche Mandantentrennung | Hinweis | offen |
| SR-B1-03 | Architekturprüfung Mandantenkontext | Hinweis | nachgeprüft |
| SR-B1-Z2 | Mandantenbezug beim Export | tief | nachgeprüft, bestanden |
| SR-B1-Z3 | Herkunft des Mandantenattributs | tief | offen |
| SR-B1-Z4 | Regeln für Datenbankzugriffe | Hinweis | teilweise nachgeprüft, bestanden mit Rest |
| SR-B1-Z5 | Cache-Konfiguration | Hinweis | umgesetzt, Nachprüfung offen |
| SR-B1-Z6 | Tests zur Mandantentrennung | Hinweis | umgesetzt, Nachprüfung offen |
| SR-B1-Z7 | Begrenzung des öffentlichen Chats | Hinweis | geschlossen; nachgeprüft 27.12.2026, bestanden mit Rest (verknüpft mit SR-B7-13) |
| SR-B2-01 | Sitzung und Token-Widerruf | hoch | nachgeprüft und ausgeliefert |
| SR-B2-02 | Verwaltung von Zugangsdaten | mittel | nachgeprüft |
| SR-B2-03 | An- und Abmeldeziele | tief | offen |
| SR-B2-04 | Sitzungsdauer | tief | offen |
| SR-B2-05 | Passwort-Richtlinie | tief | offen |
| SR-B2-06 | Anmeldeereignisse | Hinweis | offen |
| SR-B2-07 | Realm-Abgleich | Hinweis | offen |
| SR-B2-08 | Anforderungen von Level 3 | Hinweis | offen |
| SR-B3-01 | Protokollierung der Stapelvorschau | hoch | nachgeprüft |
| SR-B3-02 | Sichtregeln der Steuermappe | mittel | nachgeprüft |
| SR-B3-03 | Sichtregeln des Chat-Verlaufs | mittel | nachgeprüft |
| SR-B3-04 | Sichtregeln im Eingangskorb | Hinweis | nachgeprüft, bestanden |
| SR-B3-05 | Rechteprüfung der Webseitenfreigabe | tief | teilweise nachgeprüft, bestanden mit Rest |
| SR-B3-06 | Einheitliche Antworten bei ID-Abfragen | tief | nachgeprüft am 19.12.2026 (Claude), bestanden |
| SR-B3-07 | Protokollierung des Tabellenexports | tief | angenommen |
| SR-B3-08 | Zuordnung der Laufzeittests | tief | nachgeprüft, bestanden |
| SR-B3-09 | Prüfung beim Bestätigen | Hinweis | offen |
| SR-B3-10 | Prüfung der Steuerkategorien | Hinweis | offen |
| SR-B3-Z1 | Sichtumfang des Erfassungsschlüssels | mittel | nachgeprüft |
| SR-B3-Z2 | Rechteprüfung von Importentwürfen | tief | nachgeprüft, bestanden |
| SR-B4-01 | Verfügbarkeit der Schlüsselprüfung | mittel | nachgeprüft |
| SR-B4-02 | Quellangaben im Protokoll | tief | nachgeprüft, bestanden |
| SR-B4-03 | Vertrauensnetz | tief | angenommen bis zur Umsetzung im nächsten Infra-Wartungsfenster; Nachprüfung nicht bestanden |
| SR-B4-04 | Schlüsselereignisse | tief | teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen |
| SR-B4-05 | Absenderregel für Webseiten-Schlüssel | tief | offen |
| SR-B4-06 | Protokollierung der Prüfsummen-Abfrage | Hinweis | offen |
| SR-B4-Z1 | Löschschutz-Prüfung beim Wechsel | mittel | umgesetzt (PR #1242), unabhängig reviewt am 12.12.2026; nachgeprüft am 20.12.2026 (Claude), bestanden |
| SR-B5-01 | Abschottung der Datei-Werkzeuge | hoch | nachgeprüft |
| SR-B5-02 | Ressourcengrenzen der Verarbeitung | mittel | nachgeprüft |
| SR-B5-03 | Verarbeitung eingehender Mails | mittel | nachgeprüft |
| SR-B5-04 | Erkennung der Trennblätter | tief | angenommen |
| SR-B5-05 | Grenzen der Stapelvorschau | tief | nachgeprüft, bestanden |
| SR-B5-06 | Härtung der Dateiauslieferung | Hinweis | teilweise nachgeprüft |
| SR-B5-Z2 | Grenzen des Anfragekörpers | mittel | nachgeprüft (15.12.2026; PR #1219) und ausgeliefert |
| SR-B5-Z3 | Ressourcen bei Uploads | tief | teilweise nachgeprüft, bestanden mit Rest |
| SR-B5-Z7 | Regeln für Exporte | Hinweis | umgesetzt, Nachprüfung offen |
| SR-B6-01 | Absenderprüfung des E-Mail-Eingangs | hoch | nachgeprüft und ausgeliefert |
| SR-B6-02 | Schutz des Zugangs der Gmail-Quelle | hoch | nachgeprüft und ausgeliefert |
| SR-B6-03 | Zuordnung der Mail-Kanäle | tief | teilweise nachgeprüft, bestanden mit Rest |
| SR-B6-04 | Mengen und Vorrang der Eingangskanäle | tief | angenommen bis zur Umsetzung nach dem Start; Nachprüfung nicht bestanden |
| SR-B6-05 | Zuordnung von Eingangsereignissen | Hinweis | offen |
| SR-B6-06 | Herkunft von Uploads | Hinweis | offen |
| SR-B6-07 | Netzanschluss des Eingangsdienstes | Hinweis | offen |
| SR-B6-08 | Rechte im Mail-Eingang | Hinweis | offen, nach dem Start |
| SR-B6-09 | Zuordnung zugelassener Absender | Hinweis | offen, nach dem Start |
| SR-B7-01 | Erfassung: Abgrenzung aller Belegdaten im Prompt | mittel | nachgeprüft (15.12.2026) |
| SR-B7-02 | Chat: Abgrenzung gespeicherter Metadaten | mittel | nachgeprüft (Dezember 2026) |
| SR-B7-03 | Erfassung: Ausgabegrenzen | tief | teilweise nachgeprüft, bestanden mit Rest |
| SR-B7-Z1 | Chat-Kontext | Hinweis | nachgeprüft |
| SR-B7-Z2 | Hinweis zur KI | Hinweis | offen |
| SR-B7-Z3 | Hinweis zur KI | Hinweis | offen |
| SR-B7-Z4 | Hinweis zur KI | Hinweis | offen |
| SR-B7-Z5 | Hinweis zur KI | Hinweis | offen |
| SR-B7-Z6 | Hinweis zur KI | Hinweis | offen |
| SR-B8-01 | Datenbankrollen im Laufzeitbetrieb | hoch | nachgeprüft |
| SR-B8-02 | Integritätsprüfung der Protokolle | mittel | nachgeprüft |
| SR-B8-03 | Vollständigkeitsabgleich des Bestands | mittel | nachgeprüft (Claude, 15.12.2026; #1115, #1162, #1218, #1416) und ausgeliefert |
| SR-B8-04 | Aufbewahrung des Zugriffsprotokolls | hoch | nachgeprüft und ausgeliefert |
| SR-B8-05 | Schlüsselwechsel des Datenschlüssels | tief | nachgeprüft am 19.12.2026 (Claude), bestanden |
| SR-B8-06 | Zuordnung zum Manifest | Hinweis | nachgeprüft |
| SR-B8-07 | Prüfung der Speicherkonfiguration | Hinweis | offen |
| SR-B8-Z4 | Berechtigungen im Laufzeitbetrieb | tief | offen |
| SR-B8-Z5 | Tabellenregeln und Tests | tief | nachgeprüft, bestanden |
| SR-B8-Z6 | Tabellenregeln im Manifest | tief | Umsetzung in diesem PR; unabhängige Nachprüfung offen |
| SR-B8-Z8 | Schutz von Prüfergebnissen | tief | Umgesetzt (#1870); Nachprüfung offen |
| SR-B8-Z11 | Unabhängige Manifest-Prüfung | Hinweis | offen |
| SR-B8-Z14 | Testabdeckung des Löschschutzes | Hinweis | offen |
| SR-B9-01 | Zwischenspeicherung im Browser | mittel | nachgeprüft |
| SR-B9-02 | Offline-Warteschlange | mittel | nachgeprüft |
| SR-B9-03 | Zuordnung von Aufnahmen | tief | nachgeprüft, bestanden |
| SR-B9-04 | Browser-Richtlinie | tief | nachgeprüft, bestanden |
| SR-B9-05 | Skript-Richtlinie | Hinweis | angenommen |
| SR-B9-06 | Richtlinie für eingebettete Inhalte | Hinweis | nachgeprüft (27.12.2026), bestanden |
| SR-B9-07 | Vorgehen bei Geräteverlust | Hinweis | offen |
| SR-B11-01 | Netzwerkzugriff der Dienste | mittel | Restrisiko bis zur Durchsetzung angenommen (Fabian, 19.12.2026); Beobachtung seit 19.12.2026, Durchsetzung frühestens nach 14 Tagen |
| SR-B11-02 | Zugang zu Verwaltungsfunktionen | mittel | umgesetzt und ausgeliefert; im Betrieb nachgeprüft am 19.12.2026, bestanden |
| SR-B11-03 | Prozess- und Protokollgrenzen | tief | offen |
| SR-B11-04 | Begrenzung von Laufzeitdaten | tief | offen |
| SR-B11-05 | Prüfung von Netzwerkkonfigurationen | tief | offen |
| SR-B11-06 | Berechtigungen des Migrationsdienstes | tief | offen |
| SR-B11-07 | Protokollumfang des Deploys | tief | offen |
| SR-B11-08 | Schutz interner Dienstverbindungen | tief | offen |
| SR-B11-09 | Verwaltung des Administrationszugangs | tief | offen |
| SR-B11-10 | Kompatibilität eines Verbindungsverfahrens | Hinweis | offen |
| SR-B11-11 | Fehlerantworten und Pfadabdeckung | Hinweis | offen |
| SR-B11-12 | Abgrenzung von Hilfsumgebungen | Hinweis | offen |
| SR-B12-01 | Merge-Gate: Prüfung der Kommentarurheber | mittel | nachgeprüft (12.12.2026; Werkzeug-Repo) |
| SR-B12-02 | Merge-Gate: Umfang der Schutzliste | mittel | angenommen (Fabian, 15.12.2026) |
| SR-B12-03 | Deploy: Umfang der Geheimnisse je Umgebung | mittel | nachgeprüft (19.12.2026) |
| SR-B12-04 | Scan-Eingang: CI-Test und Abhängigkeitsüberwachung | mittel | nachgeprüft (15.12.2026; PR #1305) |
| SR-B12-05 | Abhängigkeitsüberwachung: weitere Ökosysteme | tief | offen |
| SR-B12-06 | Fehlermeldungs-Workflow: Herkunft der Läufe | tief | nachgeprüft, bestanden |
| SR-B12-07 | Image: Bau- und Teststand | tief | offen |
| SR-B12-08 | Agentenregeln im öffentlichen Repo | tief | offen |
| SR-B12-09 | Deploy-Nachweis: geforderte Jobs | Hinweis | offen |
| SR-B12-10 | Dokumentation Branch-Schutz | Hinweis | umgesetzt, Nachprüfung offen |
| SR-B12-11 | Rollback-Konzept | Hinweis | umgesetzt, Nachprüfung offen |
| SR-B12-12 | Skill-Prüfung: Umfang | Hinweis | offen |
| SR-B13-01 | Rollen im Wiederherstellungsverfahren | mittel | nachgeprüft (15.12.2026; PR #1286) |
| SR-B13-02 | Prüfumfang der Restore-Probe | mittel | nachgeprüft (15.12.2026; PR #1352, #1406) |
| SR-B13-03 | Löschfolgen in Sicherungskopien | mittel | angenommen bis zur ersten Löschung echter Daten (Fabian, 19.12.2026); Verfahren vorher erforderlich |
| SR-B13-04 | Konfiguration der Sicherungsüberwachung | mittel | nachgeprüft am 20.12.2026 (Claude), bestanden mit Rest; Restrisiko angenommen (Fabian, 19.12.2026) |
| SR-B13-05 | Zuordnung von Sicherungsdaten | mittel | nachgeprüft (15.12.2026; PR #1293) |
| SR-B13-06 | Bereinigung temporärer Sicherungsdaten | tief | in Arbeit |
| SR-B13-07 | Umfang des Wiederherstellungsabgleichs | tief | in Arbeit |
| SR-B13-08 | Vollständigkeitsprüfung wiederhergestellter Mandanten | tief | in Arbeit |
| SR-B13-09 | Einbindung von Sicherungstests in CI | tief | in Arbeit |
| SR-B13-10 | Lebenszyklus der Probe-Umgebung | tief | in Arbeit |
| SR-B13-11 | Nachweis der Sicherungsherkunft | Hinweis | offen |
| SR-B13-12 | Zeitpunkt des Sicherungsnachweises | Hinweis | offen |
| SR-B13-13 | Vollständigkeit der Notfallunterlagen | Hinweis | offen |
| SR-B14-01 | Keycloak-Ereignisse für Zugangsdaten-Änderungen | mittel | nachgeprüft; Betriebsnachweis 19.12.2026 |
| SR-B14-02 | Protokoll fehlgeschlagener Schlüsselprüfungen | tief | nachgeprüft, bestanden |
| SR-B14-03 | Protokoll der Anfragegrenzen | tief | teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen (46.164) |
| SR-B14-04 | Protokoll bei Schreibfehler der Verweigerung | tief | teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen (46.165) |
| SR-B14-05 | Protokollierung der Protokolleinsicht | Hinweis | offen |
| SR-B14-06 | Löschweg und Auskunft für Personendaten im Protokoll | Hinweis | offen |
| SR-B14-07 | Aufbewahrung der Container-Logs | Hinweis | offen |
| SR-B14-08 | Durchsetzung wertefreier Meldungen | Hinweis | nachgeprüft (27.12.2026), bestanden |
| SR-B14-09 | Konfigurationsänderungen im Protokoll | Hinweis | offen |
| SR-A426-01 | Robustheit des Mail-Abrufs | mittel | nachgeprüft am 20.12.2026 (Claude), bestanden |
| SR-A426-02 | Robustheit des Wissenspaket-Imports | tief | nachgeprüft am 20.12.2026 (Claude), bestanden |
| SR-A426-03 | Trennung von Bauen und Ausliefern | mittel | nachgeprüft am 20.12.2026 (Claude), bestanden; unabhängig gemäss Entscheid Fabian vom 20.12.2026 (Behebung und Nachprüfung in getrennten Sessions, Merge durch Fabian) |

## ASVS-Abdeckung

Die Ergebnisse geben die bereichsbezogenen Zuordnungen im Arbeitsbericht wieder, keine
vollständige Zertifizierung eines Kapitels. «Teilweise» umfasst geprüfte Teilbereiche und
noch offene Zuordnungen; ein genannter Befund kann inzwischen behoben oder nachgeprüft sein.

| Kapitel | Ergebnis auf Basis der vorhandenen Bereichsnotizen |
| --- | --- |
| V1 Encoding and Sanitization | teilweise: B1, B5 und B9; B7-Erstlesung erfolgt, öffentlich erfasst |
| V2 Validation and Business Logic | teilweise: B3, B4, B5, B6 und B9 |
| V3 Web Frontend Security | teilweise: B9 mit Befunden |
| V4 API and Web Service | teilweise: B3 und B4 geprüft; B10 offen |
| V5 File Handling | teilweise: B5 mit Befunden, Teil B6 geprüft |
| V6 Authentication | teilweise: B2 und B4 mit Befunden; Teil B6 geprüft |
| V7 Session Management | teilweise: B2 mit Befunden, Browser-Teil B9 geprüft |
| V8 Authorization | teilweise: B1 Level 3 und B4 geprüft, B3 mit Befunden |
| V9 Self-contained Tokens | teilweise: B2 Level 2 erfüllt; B4 nicht anwendbar |
| V10 OAuth and OIDC | teilweise: B2 mit Befunden |
| V11 Cryptography | teilweise: B4 geprüft, B8 Level 3 mit Befund; B13-Erstlesung erfolgt, öffentlich erfasst |
| V12 Secure Communication | teilweise: B7- und B11-Erstlesung erfolgt, öffentlich erfasst |
| V13 Configuration | teilweise: B2, B4, B5, B6 und B8; B11-Erstlesung erfolgt, öffentlich erfasst; B12-Erstlesung erfolgt, öffentlich erfasst, Einzelzuordnung teils ausstehend |
| V14 Data Protection | teilweise: B1 Level 3, B3, B8 und B9; B14-Erstlesung erfolgt, öffentlich erfasst, Einzelzuordnung teils ausstehend |
| V15 Secure Coding and Architecture | teilweise: B5; B12-Erstlesung erfolgt, öffentlich erfasst, Einzelzuordnung teils ausstehend |
| V16 Security Logging and Error Handling | teilweise: B2, B3, B4, B6, B8 und B9; B14-Erstlesung erfolgt, öffentlich erfasst, Einzelzuordnung teils ausstehend |
| V17 WebRTC | nicht anwendbar laut B9 |

## Angriffs-Tests

Für das Go zu echten Belegen genügt je Missbrauchsfall ein Nachweis der wichtigsten Abwehr (Entscheid Fabian, 19.12.2026). Der Abgleich in der [Testliste](review-2026-12.md#liste-der-angriffs-tests) weist diesen Nachweis für alle 46 Fälle aus (44.2 abgeschlossen); eine vollständige Abdeckung der Missbrauchsfälle belegt er nicht. Weitere Nachweise folgen nach dem Start bis 31.03.2027 in Aufgabe 45.6, zusammen mit dem Penetrationstest (45.4). KI-Tests verwenden WireMock; wo das echte Modell massgeblich ist, prüfen Menschen mit synthetischen Daten. Fehlgeschlagene Tests werden als Befunde behandelt, nicht abgeschwächt. Der Sicherheits-Workflow lief am 20.12.2026 auf `main` grün. Die Zuordnung der Regressionstests steht in [regressionstests-2026-12.md](regressionstests-2026-12.md).

Die lokale dynamische Prüfung ist auf einem älteren Stand dokumentiert (44.1). Die passive
Staging-Baseline lief am 16.12.2026 ohne FAIL und ohne neuen Sicherheitsbefund
([Review-Bericht](review-2026-12.md#dynamische-prüfung)); die Prüfliste Betrieb ist am 20.12.2026 durch Fabian abgenommen (44.4);
eine erneute Prüfung auf dem Basis-Commit ist nicht belegt.

Der aktive externe Penetrationstest (45.4) ist offen. Er folgt nach dem Start bis 31.03.2027 auf einer getrennten Testinstanz mit einem menschlichen externen Prüfer (Entscheid Fabian, 19.12.2026). Die Voraussetzung, dass alle Hoch-Befunde behoben sind, ist erfüllt, einschliesslich der beiden Hoch-Punkte des Infrastruktur-Reviews. Anbieter, Umfang und Kosten wählt Fabian; der Test liegt vor dem Gate Phase 3.

## Restrisiken

| Gegenstand | Stand |
| --- | --- |
| Unabhängige Freigabe auf `main` | Bleibt unverändert. Bewusster Entscheid Fabian, 12.12.2026; mittleres Restrisiko. |
| SR-B3-07 und SR-B5-04 | Fabian hat diese tiefen Restrisiken am 11.12.2026 angenommen. |
| SR-B3-08 | Zuordnung der Laufzeittests; tief; Nachprüfung nicht bestanden; fehlende Nachweise je Rolle und Endpunkt bis 31.03.2027 (Fabian, 20.12.2026); Aufgabe 46.161. |
| SR-B4-03 | Vertrauensnetz; tief; angenommen bis zur Umsetzung im nächsten Infra-Wartungsfenster (Fabian, 20.12.2026); Aufgabe 46.162 offen. |
| SR-B6-04 | Mengen und Vorrang der Eingangskanäle; tief; angenommen bis zur Umsetzung nach dem Start (Fabian, 20.12.2026); Aufgabe 46.163 offen. |
| SR-B9-05 | Fabian hat das Restrisiko am 08.12.2026 angenommen; Überprüfung am 08.12.2027 vorgesehen. |
| SR-B11-01 | Netzwerkzugriff der Dienste; mittel; Restrisiko bis zur Durchsetzung angenommen (Fabian, 19.12.2026); Beobachtung seit 19.12.2026, Durchsetzung frühestens nach 14 Tagen; echte Belege dürfen währenddessen beginnen. |
| SR-B13-03 | Angenommen bis zur ersten Löschung echter Daten; vorher Verfahren erstellen und keine Dokumente oder Mandanten löschen (Fabian, 19.12.2026). |
| P-B11-05 | Geheimnisdateien; Stufe nicht festgelegt; Verschlüsselung des Datenträgers nicht belegt, Restrisiko angenommen bis 31.03.2027 (Fabian, 20.12.2026). |
| P-B11-06 | Identitätsverwaltung; Stufe nicht festgelegt; bestanden 20.12.2026; Schutz gegen Durchprobieren eingeschaltet; zweiter Faktor befristet angenommen bis 31.03.2027 (Fabian, 19.12.2026); Neubeurteilung beim Penetrationstest. |
| SR-B13-04 | Konfiguration der Sicherungsüberwachung; mittel; nachgeprüft am 20.12.2026 (Claude), bestanden mit Rest; Restrisiko angenommen (Fabian, 19.12.2026). |
| A08 | Object-Storage-Berechtigungen; Stufe nicht festgelegt; laut Fabian geprüft und am 20.12.2026 lesend bestätigt; Restrisiko befristet angenommen (Fabian, 19.12.2026) bis 31.03.2027; Anbieter-Auskunft folgt nach dem Start. |
| B13-P5 | Zugangsumfang der Probe; Stufe nicht festgelegt; geprüft 20.12.2026, Restrisiko gemäss Entscheid vom 03.12.2026 angenommen, siehe ADR-008. |
| SR-B12-02 | Merge-Gate: Umfang der Schutzliste; mittel; angenommen (Fabian, 15.12.2026). |
| SR-B14-03 und SR-B14-04 | tief; Teil im Archiv nachgeprüft; Überwachung nach dem Start (Fabian, 20.12.2026); Aufgaben 46.164 und 46.165. |
| A13 | Wiederaufbau auf neuer VPS; Stufe nicht festgelegt; lokale Probe mit synthetischen Daten bestanden und für das Go ausreichend (Fabian, 20.12.2026); Beschreibung des Wegs bis 31.01.2027, Probe auf einer neuen VPS bis 31.03.2027. |
| Automatische Analyse (42.6) | Nicht behebbare oder nicht erreichbare Meldungen der Images; befristet angenommen (Fabian, 19. und 20.12.2026); Liste nur privat; Überprüfung bei jedem Lauf, spätestens 31.03.2027. |
| SR-B6-01 | Eine Ausnahme in der Zulassungsliste des privaten Mandanten; angenommen (Fabian, 19.12.2026); Absenderprüfung unverändert. |
| Stile im Browser, lokale ZAP-Meldung | Fabian hat das Restrisiko am 05.12.2026 angenommen; auf Staging am 16.12.2026 unverändert gemeldet, keine neue Stufe. |

Die befristeten Annahmen zu SR-B13-02 und SR-B13-05 sind mit den Nachprüfungen vom
15.12.2026 entfallen. SR-B12-03 und SR-B14-01 sind am 19.12. nachgeprüft.

Weitere offene Befunde sind nicht allein durch diesen Bericht als Restrisiko angenommen.
Die Annahme eines Befunds erfordert Fabians Entscheid mit Datum und Begründung.

## Nacharbeiten mit Frist

**Bis 31.01.2027:**
- Weg für den Wiederaufbau auf einer neuen VPS beschreiben (A13).
- Externes Gegenlesen der Verfahrensbeschreibung.

**Bis 31.03.2027:**
- Externer Penetrationstest (45.4).
- Weitere Nachweise zu den Missbrauchsfällen (45.6).
- SR-B3-08 (46.161).
- Probe des Wiederaufbaus auf einer neuen VPS (A13).
- Überprüfung der angenommenen Scanner-Meldungen.
- P-B11-05: Verschlüsselung des Datenträgers beim Anbieter klären.
- P-B11-06: zweiter Faktor.
- A08: Auskunft des Anbieters.

**Nach dem Start, ohne festes Datum:**
- SR-B11-01: Durchsetzung frühestens nach 14 Tagen Beobachtung.
- SR-B4-03: im nächsten Infra-Wartungsfenster (46.162).
- SR-B6-04 (46.163).
- SR-B14-03 und SR-B14-04: Überwachung (46.164, 46.165).
- SR-B6-08 und SR-B6-09.
- Rest von SR-B7-03 (46.160).

**Vor der ersten Löschung echter Daten:** Verfahren zu SR-B13-03.

**08.12.2027:** Überprüfung SR-B9-05.

**Vor Gate Phase 3:** B10, öffentlicher Chat und Abnahme Priorität 2 (45.1 bis 45.3), danach B15.

## Empfehlung für das Go/No-go

**Empfehlung:** Die Bedingungen der Abnahme nach Requirement 8.2 sind erfüllt oder durch Entscheide Fabians gedeckt. Aus Sicht der Prüfung spricht nach Freigabe dieses Berichts nichts gegen das Go 31.8. Die befristet angenommenen Restrisiken und die Nacharbeiten bis 31.01.2027 und 31.03.2027 sind in den Abschnitten «Restrisiken» und «Nacharbeiten mit Frist» aufgeführt.

## Freigabe

Fabian hat diesen Bericht am 21.12.2026 freigegeben und die Security-Abnahme 44.7 erteilt.

Nicht Teil dieser Abnahme, aber vor echten Belegen nötig: die übrigen Punkte der [Checkliste](../betrieb/start-echtbelege.md), darunter Spec 01, Req 16.18, und Fabians gesonderter Entscheid 31.8.

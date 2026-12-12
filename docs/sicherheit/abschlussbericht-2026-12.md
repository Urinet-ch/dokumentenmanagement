# Sicherheitsabnahme Dezember 2026 – öffentlicher Berichtsentwurf

## Zusammenfassung

**Stand 12.12.2026: Entwurf, keine Abnahme.** Die Erstlesungen für B1 bis B6, B8 und B9 sowie die
Zweitlesungen für B1, B3, B5 und B8 sind dokumentiert. Weitere Bereiche der Priorität 1, die
automatische Analyse, Teile der Angriffs-Tests und die Betriebsprüfung sind offen. Die unten
aufgeführten Befunde sind deshalb kein vollständiges Ergebnis des gesamten Reviews.

Die abgeglichene Liste enthält 72 Einträge: keine kritisch, sieben hoch, zwölf mittel,
27 tief und 26 Hinweise. Diese Zahlen sind eine Momentaufnahme der dokumentierten Befunde,
nicht der noch ausstehenden Prüfungen. Davon sind 20 nachgeprüft (bei vier bleiben
Gesamtaufgabe oder Teilpunkt offen), 31 offen, 13 in Arbeit, drei angenommen und drei
behoben (bei zweien ist die Nachprüfung offen); je einer ist teilweise nachgeprüft
beziehungsweise teilweise behoben.

Für das Go/No-go wird vorläufig **No-go** empfohlen. Fabian entscheidet über die Abnahme und das
Go/No-go; dieser Entwurf nimmt keinen Entscheid vorweg.

## Quellstand

| Gegenstand | Stand |
| --- | --- |
| Grundlage dieses Entwurfs: `main` | `0d4a6fec7aaf569ad7ef4e5c38b1c7f507b05f0c`, 12.12.2026 |
| Backend-Version auf diesem Stand | `0.1.0-SNAPSHOT` |
| Frontend-Version auf diesem Stand | `0.0.0` |
| Einzelne Lesungen und Prüfungen | Unterschiedliche ältere Stände; jeweils in den Abdeckungsnotizen des [Arbeitsberichts](review-2026-12.md) angegeben |
| Abgleich aller zwischen den Lesungen und dem obigen Stand geänderten Prüfbereiche | offen |

Der Basis-Commit bezeichnet den ausgewerteten Dokumenten- und Quellstand, nicht eine erneute
Prüfung sämtlicher Änderungen oder den Commit dieses Entwurfs.

## Umfang und Methode

Massstab sind Spec 13, das [Bedrohungsmodell](bedrohungsmodell.md), das Endpunktinventar und
OWASP ASVS 5.0 Level 2; für die betroffenen Kapitel in B1 und B8 zusätzlich Level 3. Vorgesehen
sind insbesondere manuelle Erst- und unabhängige Zweitlesungen, Konfigurations- und
Inventarprüfung, automatische Analyse, lokale dynamische Prüfung und Angriffs-Tests sowie
Fabians Betriebsprüfung. Ergänzende Massstäbe gelten für API, KI und Plattform gemäss Spec 13.

Die Erstlesungen für B7 und B11 bis B14 sind offen. B10 und der öffentliche Chat folgen in
Priorität 2, B15 in Priorität 3. Die erste Auswertung der geplanten automatischen Analyse
(42.6) ist offen. Die [Betriebsprüfliste](pruefliste-betrieb.md) ist erstellt, aber nur
teilweise ausgefüllt; die passive Staging-Baseline ist offen. Es werden nur synthetische
Testdaten verwendet; Betriebswerte und vertrauliche Nachweise gehören nicht in diesen Bericht.

## Befundliste

Stand der vorhandenen öffentlichen Kurzformen auf dem obigen Basis-Commit. Pro abgeglichenem
Befund eine Zeile; Kennungen der Zweitlesung, die im Arbeitsbericht einem Hauptbefund
zugeordnet sind, werden nicht doppelt gezählt. «Teilweise» bedeutet, dass ein Rest offen
bleibt. Ein bestandenes Nachprüfungsergebnis ist nicht gleichbedeutend mit dem Abschluss einer
noch offenen Gesamtaufgabe.

| Kennung | Neutraler Titel | Stufe | Status |
| --- | --- | --- | --- |
| SR-B1-01 | Mandantenregister | tief | nachgeprüft |
| SR-B1-02 | Zusätzliche Mandantentrennung | Hinweis | offen |
| SR-B1-03 | Architekturprüfung Mandantenkontext | Hinweis | nachgeprüft |
| SR-B1-Z2 | Mandantenbezug beim Export | tief | in Arbeit |
| SR-B1-Z3 | Herkunft des Mandantenattributs | tief | offen |
| SR-B1-Z4 | Regeln für Datenbankzugriffe | Hinweis | in Arbeit |
| SR-B1-Z5 | Cache-Konfiguration | Hinweis | offen |
| SR-B1-Z6 | Tests zur Mandantentrennung | Hinweis | offen |
| SR-B1-Z7 | Begrenzung des öffentlichen Chats | Hinweis | offen |
| SR-B2-01 | Sitzung und Token-Widerruf | hoch | nachgeprüft; Gesamtaufgabe offen |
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
| SR-B3-04 | Sichtregeln im Eingangskorb | Hinweis | in Arbeit |
| SR-B3-05 | Rechteprüfung der Webseitenfreigabe | tief | in Arbeit |
| SR-B3-06 | Einheitliche Antworten bei ID-Abfragen | tief | offen |
| SR-B3-07 | Protokollierung des Tabellenexports | tief | angenommen |
| SR-B3-08 | Zuordnung der Laufzeittests | tief | in Arbeit |
| SR-B3-09 | Prüfung beim Bestätigen | Hinweis | offen |
| SR-B3-10 | Prüfung der Steuerkategorien | Hinweis | offen |
| SR-B3-Z1 | Sichtumfang des Erfassungsschlüssels | mittel | nachgeprüft |
| SR-B3-Z2 | Rechteprüfung von Importentwürfen | tief | in Arbeit |
| SR-B4-01 | Verfügbarkeit der Schlüsselprüfung | mittel | nachgeprüft |
| SR-B4-02 | Quellangaben im Protokoll | tief | in Arbeit |
| SR-B4-03 | Vertrauensnetz | tief | in Arbeit |
| SR-B4-04 | Schlüsselereignisse | tief | in Arbeit |
| SR-B4-05 | Absenderregel für Webseiten-Schlüssel | tief | offen |
| SR-B4-06 | Protokollierung der Prüfsummen-Abfrage | Hinweis | offen |
| SR-B5-01 | Abschottung der Datei-Werkzeuge | hoch | nachgeprüft |
| SR-B5-02 | Ressourcengrenzen der Verarbeitung | mittel | nachgeprüft |
| SR-B5-03 | Verarbeitung eingehender Mails | mittel | nachgeprüft |
| SR-B5-04 | Erkennung der Trennblätter | tief | angenommen |
| SR-B5-05 | Grenzen der Stapelvorschau | tief | in Arbeit |
| SR-B5-06 | Härtung der Dateiauslieferung | Hinweis | teilweise nachgeprüft |
| SR-B5-Z2 | Grenzen des Anfragekörpers | mittel | behoben; Nachprüfung offen |
| SR-B5-Z3 | Ressourcen bei Uploads | tief | teilweise behoben |
| SR-B5-Z7 | Regeln für Exporte | Hinweis | offen |
| SR-B6-01 | Absenderprüfung des E-Mail-Eingangs | hoch | nachgeprüft; Gesamtaufgabe offen |
| SR-B6-02 | Schutz des Zugangs der Gmail-Quelle | hoch | nachgeprüft; Teilpunkt offen |
| SR-B6-03 | Zuordnung der Mail-Kanäle | tief | in Arbeit |
| SR-B6-04 | Mengen und Vorrang der Eingangskanäle | tief | offen |
| SR-B6-05 | Zuordnung von Eingangsereignissen | Hinweis | offen |
| SR-B6-06 | Herkunft von Uploads | Hinweis | offen |
| SR-B6-07 | Netzanschluss des Eingangsdienstes | Hinweis | offen |
| SR-B8-01 | Datenbankrollen im Laufzeitbetrieb | hoch | nachgeprüft |
| SR-B8-02 | Integritätsprüfung der Protokolle | mittel | nachgeprüft |
| SR-B8-03 | Vollständigkeitsabgleich des Bestands | mittel | behoben; Nachprüfung offen |
| SR-B8-04 | Aufbewahrung des Zugriffsprotokolls | hoch | nachgeprüft; Gesamtaufgabe offen |
| SR-B8-05 | Schlüsselwechsel | tief | offen |
| SR-B8-06 | Zuordnung zum Manifest | Hinweis | nachgeprüft |
| SR-B8-07 | Prüfung der Speicherkonfiguration | Hinweis | offen |
| SR-B8-Z4 | Berechtigungen im Laufzeitbetrieb | tief | offen |
| SR-B8-Z5 | Tabellenregeln und Tests | tief | in Arbeit |
| SR-B8-Z6 | Tabellenregeln im Manifest | tief | offen |
| SR-B8-Z8 | Schutz von Prüfergebnissen | tief | offen |
| SR-B8-Z11 | Unabhängige Manifest-Prüfung | Hinweis | offen |
| SR-B8-Z12 | Konfiguration beim Stufenwechsel | Hinweis | offen (Stufenwechsel) |
| SR-B8-Z14 | Testabdeckung des Löschschutzes | Hinweis | offen |
| SR-B9-01 | Zwischenspeicherung im Browser | mittel | nachgeprüft |
| SR-B9-02 | Offline-Warteschlange | mittel | nachgeprüft |
| SR-B9-03 | Zuordnung von Aufnahmen | tief | behoben |
| SR-B9-04 | Browser-Richtlinie | tief | in Arbeit |
| SR-B9-05 | Skript-Richtlinie | Hinweis | angenommen |
| SR-B9-06 | Richtlinie für eingebettete Inhalte | Hinweis | offen |
| SR-B9-07 | Vorgehen bei Geräteverlust | Hinweis | offen |

## ASVS-Abdeckung

Die Ergebnisse geben die bereichsbezogenen Zuordnungen im Arbeitsbericht wieder, keine
vollständige Zertifizierung eines Kapitels. «Teilweise» umfasst geprüfte Teilbereiche und
noch offene Zuordnungen; ein genannter Befund kann inzwischen behoben oder nachgeprüft sein.

| Kapitel | Ergebnis auf Basis der vorhandenen Bereichsnotizen |
| --- | --- |
| V1 Encoding and Sanitization | teilweise: B1 und B9 geprüft, B5 mit Befund; B7 offen |
| V2 Validation and Business Logic | teilweise: B3 geprüft, B4, B5, B6 und B9 mit Befunden |
| V3 Web Frontend Security | teilweise: B9 mit Befunden |
| V4 API and Web Service | teilweise: B3 und B4 geprüft; B10 offen |
| V5 File Handling | teilweise: B5 mit Befunden, Teil B6 geprüft |
| V6 Authentication | teilweise: B2 und B4 mit Befunden; Teil B6 geprüft |
| V7 Session Management | teilweise: B2 mit Befunden, Browser-Teil B9 geprüft |
| V8 Authorization | teilweise: B1 Level 3 und B4 geprüft, B3 mit Befunden |
| V9 Self-contained Tokens | teilweise: B2 Level 2 erfüllt; B4 nicht anwendbar |
| V10 OAuth and OIDC | teilweise: B2 mit Befunden |
| V11 Cryptography | teilweise: B4 geprüft, B8 Level 3 mit Befund; B13 offen |
| V12 Secure Communication | offen: B7 und B11 |
| V13 Configuration | teilweise: B2, B4, B5, B6 und B8 mit Befunden; B11 und B12 offen |
| V14 Data Protection | teilweise: B1 Level 3 geprüft, B3, B8 und B9 mit Befunden; B14 offen |
| V15 Secure Coding and Architecture | teilweise: B5 mit Befunden; B12 offen |
| V16 Security Logging and Error Handling | teilweise: B2, B3, B4, B6, B8 und B9 mit Befunden; B14 offen |
| V17 WebRTC | nicht anwendbar laut B9 |

## Angriffs-Tests

Die [Testliste im Arbeitsbericht](review-2026-12.md#liste-der-angriffs-tests) weist Teilnachweise
für B1 bis B15 aus; sie belegen nicht die vollständigen Missbrauchsfälle. Der dort genannte
grüne CI-Lauf betrifft einen älteren Quellstand und ist kein Nachweis für den Basis-Commit
dieses Entwurfs. Die Zuordnung der Regressionstests steht separat in
[regressionstests-2026-12.md](regressionstests-2026-12.md).

Geplant sind die vollständigen automatisierten Tests zu den Missbrauchsfällen, einschliesslich
Mandanten- und Rollenabgrenzung, Dateiverarbeitung und KI-Fällen. KI-Tests verwenden WireMock;
wo das echte Modell massgeblich ist, sind manuelle Prüfungen mit synthetischen Belegen beim
vorgesehenen Anbieter nötig. Laut Arbeitsbericht sind elf Missbrauchsfälle noch ohne eigenen
Angriffs-Test; der Abgleich der neuen Tests ist offen (44.2). Fehlgeschlagene Tests werden als
Befunde behandelt, nicht abgeschwächt.

Die lokale dynamische Prüfung ist auf einem älteren Stand dokumentiert (44.1). Eine passive
Staging-Baseline und die übrige Betriebsprüfung sind durch Fabian noch auszuführen (44.4);
eine erneute Prüfung auf dem Basis-Commit ist nicht belegt.

Der externe Penetrationstest (45.4) ist **offen**: erst nach Go und Behebung der Hoch-Befunde,
auf einer getrennten Testinstanz und durch einen menschlichen externen Tester. Anbieter,
Umfang, Zielumgebung, Kosten und Termin sind offen. Er ersetzt weder die vorherige Abnahme
der Priorität 1 noch die bis dahin erforderlichen Prüfungen; er ist vor dem Gate Phase 3
vorgesehen.

## Restrisiken

| Gegenstand | Stand |
| --- | --- |
| Unabhängige Freigabe auf `main` | Bleibt wie sie ist; mittleres Restrisiko. Entscheid Fabian, 12.12.2026. |
| SR-B3-07 und SR-B5-04 | Fabian hat diese tiefen Restrisiken am 11.12.2026 angenommen. |
| SR-B9-05 | Fabian hat das Restrisiko am 08.12.2026 angenommen; Überprüfung am 08.12.2027 vorgesehen. |
| Stile im Browser, lokale ZAP-Meldung | Fabian hat das Restrisiko am 05.12.2026 angenommen; die Staging-Prüfung bleibt unabhängig offen. |

Weitere offene Befunde sind nicht allein durch diesen Entwurf als Restrisiko angenommen.
Die Annahme eines Befunds erfordert Fabians Entscheid mit Datum und Begründung.

## Empfehlung für das Go/No-go

**Entwurf: No-go.** Für die Abnahme der Priorität 1 fehlen noch Abdeckungsnotizen, die
vollständige Betriebsprüfung und der Abschluss der übrigen offenen Nachweise. Insbesondere
sind bei Befunden der Stufen hoch und mittel noch Gesamtaufgaben, Teilpunkte oder unabhängige
Nachprüfungen offen. Ein Haken bei einer Behebungsaufgabe ersetzt diese Nachprüfung nicht.

Vor der Freigabe sind die Voraussetzungen nach Spec 13, Requirement 8.2, einschliesslich
Fabians Annahme allfälliger Restrisiken, zu erfüllen. Die Abnahme ist bis 15.12.2026
vorgesehen; ohne sie bleibt das Go am 18.12.2026 gesperrt. Fabian entscheidet und gibt den
Bericht in Aufgabe 44.7 frei.

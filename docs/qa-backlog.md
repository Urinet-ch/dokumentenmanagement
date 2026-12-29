# QA-Backlog

Offene Soll- und Kann-Punkte aus den Reviews vom 26. und 27.11.2026 sowie bestätigte CI-Flakes,
abgeglichen mit `origin/main`. Stand: 29.12.2026.

Die Ergebnisse der Nachprüfung 44.6 vom 20.12.2026 (Claude) sind nachgeführt.
Die Ergebnisse der Nachprüfung J vom 26.12.2026 (Claude) sind nachgeführt.

SR-B3-06, Einheitliche Antworten bei ID-Abfragen, Stufe `tief`: nachgeprüft am 19.12.2026 (Claude), bestanden.

| PR | Datei | Vorschlag | Status |
| --- | --- | --- | --- |
| Auftrag b18-werkzeugstart | `backend/src/main/resources/application.properties`; `docs/betrieb/lokale-vorschlaege-mac.md` | Gepacktes Mac-Werkzeug: Startkonfiguration und lokale Schnittstellen. | Umgesetzt; Nachprüfung offen. |
| Auftrag b18-probelauf | `docs/betrieb/lokale-vorschlaege-mac.md` | Start des gepackten Mac-Werkzeugs mit synthetischen Belegen und lokaler Listener-Bindung. | Am 28.12.2026 mit synthetischen Belegen nachgewiesen; einziger Listener auf `127.0.0.1`. Test mit zwei macOS-Konten offen. |
| Spec 15, 51.4 | Bericht B16 | SR-B16-01 (`tief`): Einheitliche Antwort des öffentlichen Zugangswegs. | Antwortgleichheit umgesetzt; Restpunkt der Empfehlung von Fabian am 24.12.2026 angenommen. |
| Spec 15, 51.4 | Bericht B16 | SR-B16-05 (`Hinweis`): Nachweis Zugangsweg im Betrieb. | Offen (51.5). |
| Spec 15, 51.4 | Bericht B16 | SR-B16-07 (`Hinweis`): Laufende Übertragung nach Widerruf. | Umgesetzt (#1803); Nachprüfung offen. |
| Spec 15, 51.4 | Bericht B16 | SR-B16-08 (`Hinweis`): Begrenzung abgewiesener Anfragen. | Umgesetzt (#1797); Nachprüfung offen. |
| Spec 15, 51.4 | Bericht B16 | SR-B16-09 (`Hinweis`): Ablage des Tokens auf dem Mac. | Offen. |
| Spec 15, 51.4 | Bericht B16 | SR-B16-10 (`Hinweis`): Vollständigkeit der Proxy-Policy. | Offen. |
| Spec 15, 51.4 | Bericht B16 | SR-B16-06 (`tief`): Benachrichtigung bei Ausstellung eines Lese-Tokens. | Nachgeprüft, bestanden. |
| Spec 15, 51.4 | Bericht B16 | SR-B16-04 (`tief`): Zuordnung von Tailnet-Abrufen. | Repo-Teil nachgeprüft, bestanden; Infra-Anteil offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-01 (`hoch` nach Abgleich, erste Lesung `mittel`): Betriebsart des Mac-Werkzeugs. | Umgesetzt (#1876); Nachprüfung offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-02 (`mittel`): Absicherung des lokalen Modellendpunkts. | Umgesetzt (#1876); Nachprüfung offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-03 (`mittel`): Begrenzung und Erkennung von Abholungen. | Umgesetzt (#1876); Nachprüfung offen. |
| Spec 09, 29.14 | Bericht B18 | Auswertung im lokalen Werkzeug. | Gepacktes JAR und gemeinsame Start-/Modellport-Prüfungen umgesetzt; unabhängige Nachprüfung offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-04 (`tief`): Pfadprüfung der Klassifizierungsendpunkte. | Umgesetzt (#1854); Nachprüfung offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-05 (`tief`): Protokollierung abgewiesener Klassifizierungszugriffe. | Teilweise umgesetzt (#1854); Eintrag im Zugriffsprotokoll offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-06 (`tief`): Mandantenabgleich im Mac-Werkzeug. | Umgesetzt (#1854); Nachprüfung offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-07 (`Hinweis`): Reihenfolge von Sperre und Abholantwort. | Offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-08 (`Hinweis`): Temporäre Daten auf dem Mac. | Offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-09 (`Hinweis`): Prüfhinweise bei lokalen Vorschlägen. | Offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-10 (`Hinweis`): Datenumfang im Bedrohungsmodell. | Offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-11 (`mittel`): Fortschritt der Warteschlange bei scheiternden Dokumenten. | Behebung mit PR #1854 eingereicht. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-12 (`tief`): Sperrfrist je Dokument im Mac-Werkzeug. | Umgesetzt (#1854); Nachprüfung offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-13 (`mittel`): Feldschutz des Partners beim lokalen Vorschlag. | Umgesetzt (#1854); Nachprüfung offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-14 (`tief`): Protokollierung abgelehnter Rückschreibungen und abgelaufener Sperren. | Umgesetzt (#1854); Nachprüfung offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-15 (`tief`): Schutzwirkung des Schlüsselbunds im Werkzeugkonto. | Offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-16 (`tief`): Begrenzung des Datenumfangs zum Mac. | Behebung mit PR #1854 eingereicht. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-17 (`Hinweis`): Zeichensatz der Modellangabe. | Offen. |
| Spec 09, 18.18 | Bericht B18 | SR-B18-18 (`Hinweis`): Prüfung der Archivadresse im Mac-Werkzeug. | Offen. |
| M13FLAKYAUSSTELLUNG | – | Reihenfolgeunabhängiger Feature-Lauf | Erledigt. |
| #1881, #1885, #1896, #1899, #1903 | `backend/src/test/resources/features/integration/oeffentlicher-chat.feature` | CI-Flake `@req-6.4`, erneut in #1896 und #1899. In beiden roten Läufen scheiterte «Zwei Besucher desselben Mandanten fragen gleichzeitig und erhalten beide eine Antwort» (`oeffentlicher-chat.feature:613`, Assertion Zeile 619): beide Modellanfragen wurden mit HTTP 200 angenommen, ein SSE-Stream endete mit «Der Chat ist im Moment nicht verfügbar», im API-Log `HttpClosedException`. #1896 Gruppe 5 Attempt 1: 19:22:16–19:39:32 UTC, Fehler 19:25:12; Attempt 2: 19:46:02–19:59:06 grün. #1899 Attempt 1: 20:12:04–20:25:23 UTC, Fehler 20:14:16; Attempt 2: 20:34:22–20:52:54 grün. Der frühere lokale Versuch mit 30 Runden und 1-s-WireMock-Verzögerung blieb grün, erklärte die Ursache aber nicht. Im ersten lokalen 1-s-Stresstest mit `-XX:ActiveProcessorCount=2` endeten 47 von 50 Runden; Runde 48 wurde durch das Testprofil-Limit des Webseiten-Schlüssels mit `429 ANFRAGEN` abgelehnt. Mit 3-s-Verzögerung liefen zwei isolierte Läufe mit je 50 Runden, 100 Modellanfragen und 12'000 Tokens erfolgreich; diese Verzögerung entsprach nicht der CI-Bedingung und ist entfernt. Das reguläre `@req-6.4`-Szenario ist wieder eine Runde mit sofortiger Modellantwort und denselben Prüfschritten wie auf `main`. Der Dauerlauf läuft nur explizit mit `-Dchat.parallel-stress=true` (z. B. `mvn -f backend/pom.xml -Dtest=OeffentlicherChatParallelStressTest -Dchat.parallel-stress=true test`); sein eigenes Testprofil hebt nur die Lesegrenzen und das Schlüsselkontingent an. Bei begrenzter CPU (`JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=2'`) scheiterte der sofort antwortende, zustandslose Mock-Lauf in Runde 3: fünf Modellanfragen in rund 105 ms, API-Log `HttpClosedException`. Die Gegenprobe mit `Connection: close` nach jeder Modellantwort bestand 200 Runden, 400 Modellanfragen und 48'000 Tokens. Der Fehler besteht unabhängig von der zustandsbehafteten Mock-Antwortfolge; die Close-Gegenprobe verhinderte ihn in diesem Lauf. Das legt Keep-alive-/Verbindungswiederverwendung nahe, beweist aber weder eine wiederverwendete Socket-Verbindung noch, dass der Mock sie geschlossen hat: das Request-Journal enthält keine Socket-ID oder TCP-Verbindungsdauer. Die Anwendung protokolliert hier nur die Ursachenklasse; die tiefe Transport-Ausnahmekette ist im Szenario nicht verfügbar. Paketbau sowie `EinstellungsInventarTest`, `ReqAbdeckungTest` und `SzenarienShardTest` (35 Tests) bestanden; zusätzlich liefen 657 Szenarien des `SzenarienRest2Test` vollständig grün. | Offen: Ursache von `HttpClosedException` bei sofortigen Antworten; Keep-alive-/Verbindungswiederverwendung ist eine Vermutung, nicht belegt. Keine Produktionsänderung ohne greifbare Transportursache; nächste Diagnose braucht Socket-/Client-Trace. |
| #1275 | `docs/betrieb/workflow-patches.md` | Drei offene Workflow-Patches: Betriebsendpunkte, Lasttests und Docker-Hub-Spiegel. | Offen: als eine gemeinsame Aufgabe die Vorschläge gegen den aktuellen Stand prüfen, Entscheid dokumentieren und bei Freigabe die vollständigen CI-Läufe nachweisen. |
| #1172 | `docs/betrieb/messprojekt-workflow.diff` | Workflow-Vorschlag für das Messprojekt vervollständigen, prüfen und separat anwenden. | Offen; nicht angewendet. |
| #1275 | `docs/ci-optimierung/deploy-diagnose-gate.md` | Deploy-Diagnose-Gate vorbereiten und den veralteten Workflow-Patch bei Bedarf neu erstellen. | Offen; abhängig vom Gate, keine Umsetzung ohne erneute Prüfung des aktuellen Stands. |
| Spec 13, 43.11 | Bericht B12 | SR-B12-05 (`tief`, ASVS V15): Abhängigkeitsüberwachung: weitere Ökosysteme. | Umgesetzt (#1822); Nachprüfung offen. |
| Spec 13, 43.11 | Bericht B12 | SR-B12-06 (`tief`): Fehlermeldungs-Workflow: Herkunft der Läufe. | Nachgeprüft, bestanden. |
| Spec 13, 43.11 | Bericht B12 | SR-B12-07 (`tief`, ASVS V15): Image: Bau- und Teststand. | Offen. |
| Spec 13, 43.11 | Bericht B12 | SR-B12-08 (`tief`, ASVS V15): Agentenregeln im öffentlichen Repo. | Offen. |
| Spec 13, 43.11 | Bericht B12 | SR-B12-09 (`Hinweis`, ASVS V15): Deploy-Nachweis: geforderte Jobs. | Offen. |
| Spec 13, 43.11 | Bericht B12 | SR-B12-10 (`Hinweis`, ASVS V15): Dokumentation Branch-Schutz. | Nachgeprüft, bestanden mit Rest: zwei Spec-Texte und ein Hook-Kommentar nennen noch die alte Annahme. |
| Spec 13, 43.11 | Bericht B12 | SR-B12-11 (`Hinweis`, ASVS V13): Rollback-Konzept. | Rest behoben (Prüfliste, #1793). |
| Spec 13, 43.11 | Bericht B12 | SR-B12-12 (`Hinweis`, ASVS V15): Skill-Prüfung: Umfang. | Offen. |
| Spec 13, 43.13 | Bericht B14 | SR-B14-02 (`tief`): Protokoll fehlgeschlagener Schlüsselprüfungen. | Nachgeprüft, bestanden. |
| Spec 13, 43.13 | Bericht B14 | SR-B14-03 (`tief`): Protokoll der Anfragegrenzen. | Teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen (46.164). |
| Spec 13, 43.13 | Bericht B14 | SR-B14-04 (`tief`): Protokoll bei Schreibfehler der Verweigerung. | Teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen (46.165). |
| Spec 13, 43.13 | Bericht B14 | SR-B14-05 (`Hinweis`, ASVS V16): Protokollierung der Protokolleinsicht. | Nachgeprüft, bestanden. |
| Spec 13, 43.13 | Bericht B14 | SR-B14-06 (`Hinweis`, ASVS V14): Löschweg und Auskunft für Personendaten im Protokoll. | Teilweise erledigt: Auskunftsexport für den Inhaber umgesetzt und getestet; Pseudonymisierung nach Frist bleibt wegen offener Entscheide in Spec 08 offen (`docs/betrieb/protokoll-personendaten.md`). |
| Spec 13, 43.13 | Bericht B14 | SR-B14-07 (`Hinweis`, ASVS V16): Aufbewahrung der Container-Logs. | Offen. |
| Spec 13, 43.13 | Bericht B14 | SR-B14-08 (`Hinweis`, ASVS V16): Durchsetzung wertefreier Meldungen. | Umgesetzt (#1790); nachgeprüft (27.12.2026), bestanden. |
| Spec 13, 43.13 | Bericht B14 | SR-B14-09 (`Hinweis`, ASVS V16): Konfigurationsänderungen im Protokoll. | Nachgeprüft, bestanden. |
| Spec 13, 43.7 | Bericht B7 | SR-B7-03 (`tief`): Erfassung: Ausgabegrenzen. | Teilweise nachgeprüft, bestanden mit Rest; nach dem Start, kein Gate für das Go. |
| Spec 13, 43.7 | Bericht B7 | SR-B7-Z1 (`Hinweis`, ASVS V8): Chat-Kontext. | Nachgeprüft: #1243. |
| Spec 13, 43.7 | Bericht B7 | SR-B7-Z2 (`Hinweis`): Hinweis zur KI; keine passende ASVS-Anforderung anhand der öffentlichen Kurzform. | Offen. |
| Spec 13, 43.7 | Bericht B7 | SR-B7-Z3 (`Hinweis`): Hinweis zur KI; keine passende ASVS-Anforderung anhand der öffentlichen Kurzform. | Offen. |
| Spec 13, 43.7 | Bericht B7 | SR-B7-Z4 (`Hinweis`): Hinweis zur KI; keine passende ASVS-Anforderung anhand der öffentlichen Kurzform. | Offen. |
| Spec 13, 43.7 | Bericht B7 | SR-B7-Z5 (`Hinweis`): Hinweis zur KI; keine passende ASVS-Anforderung anhand der öffentlichen Kurzform. | Offen. |
| Spec 13, 43.7 | Bericht B7 | SR-B7-Z6 (`Hinweis`): Hinweis zur KI; keine passende ASVS-Anforderung anhand der öffentlichen Kurzform. | Offen. |
| Spec 13, 45.2 | Bericht B7 | SR-B7-Z9 (`Hinweis`, ASVS V14): Öffentlicher Chat: Bereinigung der Frage. | Umgesetzt (#1801); nachgeprüft (27.12.2026), bestanden. |
| Spec 13, 45.2 | Bericht B7 | SR-B7-10 (`mittel` nach Abgleich 45.2, ASVS V2.4): Öffentlicher Chat: Verfügbarkeit und Budget gegenüber automatisierten Anfragen. | Umgesetzt (#1806, #1818, #1821); Nachprüfung offen. |
| Spec 13, 45.2 | Bericht B7 | SR-B7-11 (`tief`, ASVS V2.3): Öffentlicher Chat: Themenbindung der Antwort. | Angenommen von Fabian am 27.12.2026: keine eigene Ausgabegrenze. |
| Spec 13, 45.2 | Bericht B7 | SR-B7-Z7 (`Hinweis`): Öffentlicher Chat: Zeitgrenzen Plugin und Archiv. | Umgesetzt (#1802); nachgeprüft (27.12.2026), bestanden. |
| Spec 13, 45.2 | Bericht B7 | SR-B7-Z8 (`Hinweis`, ASVS V8): Öffentlicher Chat: Zugriffsstufe im Plugin. | Angenommen von Fabian am 27.12.2026: Chat bleibt öffentlich, kein Nonce. |
| Spec 13, 45.2 | Bericht B7 | SR-B7-12 (`mittel`): Öffentlicher Chat: Inhalt des Suchauszugs für das Modell. | Umgesetzt (#1814, #1820); nachgeprüft (27.12.2026), bestanden. |
| Spec 13, 45.2 | Bericht B7 | SR-B7-13 (`mittel`, ASVS V2.4): Öffentlicher Chat: Verfügbarkeit bei gleichzeitigen Fragen je Mandant. | Umgesetzt (#1815); Nachprüfung offen. |
| Spec 13, 45.2 | Bericht B7 | SR-B7-14 (`tief`): Öffentlicher Chat: Kontaktangaben im Antworttext. | Restrisiko angenommen (Fabian, 27.12.2026). |
| Spec 13, 45.2 | Bericht B7 | SR-B7-Z10 (`Hinweis`, ASVS V14): Öffentlicher Chat: Restrisiko bei gespeicherten Fragen. | Restrisiko angenommen (Fabian, 27.12.2026); Kennzahl umgesetzt (#1818). |
| Spec 13, 45.1 | Bericht B10 | SR-B10-01 (`tief`, ASVS V2.4): Plugin: Verfügbarkeit der gemeinsamen Lese- und Suchgrenzen. | Umgesetzt (#1816); nachgeprüft (27.12.2026), bestanden. |
| Spec 13, 45.1 | Bericht B10 | SR-B10-02 (`tief`, ASVS V13.3): Plugin: Bindung der Schlüssel an die Archiv-Adresse. | Umgesetzt (#1816); nachgeprüft (27.12.2026), bestanden. |
| Spec 13, 45.1 | Bericht B10 | SR-B10-Z1 (`Hinweis`, ASVS V3.4): Plugin: Härtung der öffentlichen Datei-Route. | Umgesetzt (#1816); nachgeprüft (27.12.2026), bestanden mit Rest: Liste der erlaubten Download-Hosts je Installation vor dem Einsatz setzen. |
| Spec 13, 45.1 | Bericht B10 | SR-B10-Z2 (`Hinweis`, ASVS V1.3): Plugin: Prüfung der Dokument-IDs und des Download-Aufrufs. | Umgesetzt (#1816); nachgeprüft (27.12.2026), bestanden. |
| Spec 13, 45.1 | Bericht B10 | SR-B10-Z3 (`Hinweis`, ASVS V14.2): Plugin: Zwischenspeicher von Seiten mit höheren Stufen. | Umgesetzt (#1816); nachgeprüft (27.12.2026), bestanden mit Rest: Seiten-Cache auf der echten Installation betrieblich zu prüfen. |
| Spec 13, 45.1 | Bericht B10 | SR-B10-Z4 (`Hinweis`, ASVS V16): Erfassung: Zuschreibung an Bearbeiter der Webseite. | Offen. |
| Spec 13, 45.1 | Bericht B10 | SR-B10-Z5 (`Hinweis`, ASVS V13): Betrieb: Absenderadresse der Webseite. | Umgesetzt (#1816); nachgeprüft (27.12.2026), bestanden mit Rest: Ausgangsadresse des Hostings betrieblich zu belegen. |
| Spec 13, 44.6 | Bericht | SR-B13-04 (`mittel`): Konfiguration der Sicherungsüberwachung. | Nachgeprüft am 20.12.2026 (Claude), bestanden mit Rest; Restrisiko angenommen (Fabian, 19.12.2026). |
| Spec 13, 44.6 | Bericht | SR-A426-01 (`mittel`): Robustheit des Mail-Abrufs. | Nachgeprüft am 20.12.2026 (Claude), bestanden. |
| Spec 13, 44.6 | Bericht | SR-A426-02 (`tief`): Robustheit des Wissenspaket-Imports. | Nachgeprüft am 20.12.2026 (Claude), bestanden. |
| Spec 13, 44.6 | Bericht | SR-A426-03 (`mittel`): Trennung von Bauen und Ausliefern. | Nachgeprüft am 20.12.2026 (Claude), bestanden. |
| Spec 13, 44.6 | Bericht B6 | SR-B6-08 (`Hinweis`): Rechte im Mail-Eingang. | Offen, nach dem Start. |
| Spec 13, 44.6 | Bericht B6 | SR-B6-09 (`Hinweis`): Zuordnung zugelassener Absender. | Offen, nach dem Start. |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-01 (`tief`, B1, ASVS V8): Abgleich von Schemaname und Mandant-Code im Mandantenregister. | Erledigt: behoben in #1028 und #1050, nachgeprüft 08.12.2026. |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-02 (`Hinweis`, B1, ASVS V8): Zweite Trennschicht in Datenbank und Ablage; vor Gate Phase 3 entscheiden. | Offen (Security Review 2026-12). |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-03 (`Hinweis`, B1, ASVS V8): Architekturtest für die Herkunft des Mandanten in Eingangsadaptern. | Erledigt: behoben in #1028 und #1050, nachgeprüft 08.12.2026. |
| #654 | `docs/verfahrensbeschreibung.md`; `.kiro/specs/01-archiv-kern/tasks.md` | Die freigegebene Fassung vom Treuhänder gegenlesen lassen und als PDF/A ablegen. | Fassung vom 19.12.2026 durch Fabian am 20.12.2026 freigegeben; Gegenlesen bis 31.01.2027 und Ablage als PDF/A stehen aus (Aufgabe 5.7). |
| #661 | `frontend/package.json`; `frontend/cucumber.mjs` | Falls ein Szenario mit `@flaky` markiert wird, den separaten Lauf automatisiert ausführen und seinen Status sichtbar machen. | Bedingt offen: `e2e:flaky` ist ein manueller Befehl; auf `origin/main` ist aktuell kein Szenario mit `@flaky` markiert. |
| Spec 13, 43.5 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-04 (`tief`, B5, ASVS V2): Erkennung der Trennblätter härten. | Angenommen von Fabian am 11.12.2026. |
| Spec 13, 43.5 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-05 (`tief`): Grenzen der Stapelvorschau. | Nachgeprüft, bestanden. |
| Spec 13, 43.5 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-06 (`Hinweis`, B5, ASVS V5): zusätzliche Härtung der Dateiauslieferung. | Teilnachweis (KBB506FIX): `Content-Type`, `nosniff` und `Content-Disposition` sind getestet; CSP/Sandbox für ausgelieferte Dateien ist in `backend/src/test` nicht nachgewiesen. |
| Spec 13, 43.8 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-05, Schlüsselwechsel des Datenschlüssels, Stufe `tief` (B8, ASVS V11). | Nachgeprüft am 19.12.2026 (Claude), bestanden. |
| Spec 13, 43.8 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-06 (`Hinweis`, B8, ASVS V16): Zuordnung spät festgeschriebener Zeilen zum Manifest-Fenster. | Nachgeprüft (KBB506FIX): Abweichung im festgehaltenen Fenster und Gegenprobe ohne späte Zeile getestet; keine Aussage zu späteren Manifest-Fenstern. |
| Spec 13, 43.8 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-07 (`Hinweis`, B8, ASVS V13): Laufende Prüfung der Bucket-Konfiguration. | Offen (Security Review 2026-12). |
| — | — | SR-B2-03: PWA-Client: Rücksprungadressen (`tief`). | Nachgeprüft, bestanden mit Rest: Abgleich des bestehenden Realms betrieblich zu belegen. |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-04 (`tief`, B2, ASVS V7): Sitzungsdauer und Leerlauf der Anmeldung. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-05 (`tief`, B2, ASVS V6): Passwort-Richtlinie ohne Liste häufiger Passwörter. | Nachgeprüft, bestanden (24.12.2026). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-06 (`Hinweis`, B2, ASVS V6, V16): Ereignistypen des Realms für erfolgreiche Anmeldungen. | Nachgeprüft, bestanden mit Rest: Abgleich des bestehenden Realms betrieblich zu belegen. |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-07 (`Hinweis`, B2, ASVS V13): Abgleich des laufenden Realms mit dem Export. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-08 (`Hinweis`, B2, ASVS V9, V10): Abweichungen nur von ASVS Level 3. | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-02 (`tief`): Quellangaben im Protokoll. | Nachgeprüft, bestanden. |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-03 (`tief`): Vertrauensnetz. | Restrisiko bis zur Umsetzung im nächsten Infra-Wartungsfenster angenommen (Fabian, 20.12.2026; 46.162 offen). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-04 (`tief`): Schlüsselereignisse. | Teilweise nachgeprüft; Teil im Archiv bestanden, Überwachung nach dem Start offen. |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-05 (`tief`, B4, ASVS V6): Absender-Einschränkung der Webseiten-Schlüssel; Stufe im Abgleich 43.14 angehoben (= SR-B1-Z1). | Offen; Entscheid zur zusätzlichen Herkunfts-/Origin-Einschränkung ausstehend. |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-06: Spur der Prüfsummen-Abfrage des Import-Tokens. | Nachgeprüft, bestanden. |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-04 (`Hinweis`): Sichtregeln im Eingangskorb. | Nachgeprüft, bestanden. |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-05 (`tief`): Rechteprüfung der Webseitenfreigabe. | Teilweise nachgeprüft, bestanden mit Rest. |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-06 (`tief`, B3, ASVS V8): Einheitliche Antworten bei ID-Abfragen. | Nachgeprüft am 19.12.2026 (Claude), bestanden; Aufgabe 46.124. |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-07 (`tief`, B3, ASVS V16): Betroffene IDs im Protokoll des Steuer-Tabellenexports. | Angenommen von Fabian am 11.12.2026. |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-08 (`tief`): Zuordnung der Laufzeittests. | Nachgeprüft, bestanden (26.12.2026, 211/211; 46.161). |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-09 (`Hinweis`, B3, ASVS V8): A8-Prüfung beim Bestätigen. | Nachgeprüft, bestanden. |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-10 (`Hinweis`, B3, ASVS V8): Eigene Prüfung der Aktion A36 (Steuerkategorien). | Umgesetzt (#1788); Nachprüfung offen. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-Z2 (`tief`): Rechteprüfung von Importentwürfen. | Nachgeprüft, bestanden. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-Z3 (`tief`): Ressourcen bei Uploads. | Teilweise nachgeprüft, bestanden mit Rest. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-Z7 (`Hinweis`, B5, ASVS V1): Gemeinsame Regel für Formelschutz in Exporten. | Nachgeprüft, bestanden mit Rest: drei getrennte Umsetzungen statt einer gemeinsamen Funktion, durch Tests abgesichert. |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-03 (`tief`): Zuordnung der Mail-Kanäle. | Teilweise nachgeprüft, bestanden mit Rest. |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-04 (`tief`): Mengen und Vorrang der Eingangskanäle. | Nachgeprüft, bestanden mit Rest: Platzsperre greift bei der Übernahme, nicht schon bei der SFTP-Annahme. Rest angenommen (Fabian, 26.12.2026). |
| Spec 13, 44.8 | Bericht B12 | MF-38: Umgebungsnachprüfung, Stufe nicht festgelegt. | Lesend nachgeprüft am 20.12.2026 (Claude), bestanden; Abgleich 44.2 abgeschlossen. |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-05 (`Hinweis`, B6, ASVS V16): Verknüpfung von SFTP-Ereignis und Stapel. | Nachgeprüft, bestanden mit Rest: Aufbewahrung der SFTP-Protokolle betrieblich zu belegen. |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-06 (`Hinweis`, B6, ASVS V16): Quelle der Uploads mit Import-Token. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-07 (`Hinweis`, B6, ASVS V13): Netzanschluss des Dienstes `sftp`; ändert Spec 01, 16.28, Entscheid Fabian. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z2 (`tief`): Mandantenbezug beim Export. | Nachgeprüft, bestanden. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z3 (`tief`, B1, ASVS V8): Herkunft des Identitätsattributs Mandant. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z4 (`Hinweis`): Regeln für Datenbankzugriffe. | Teilweise nachgeprüft, bestanden mit Rest. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z5 (`Hinweis`, B1, ASVS V8): Konfiguration des Second-Level-Cache. | Nachgeprüft, bestanden. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z6 (`Hinweis`, B1, ASVS V8): Tests zur Mandantentrennung ergänzen. | Rest behoben (Komponententest #1791). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z7 (`Hinweis`, B1, ASVS V2): Gesamtgrenze des öffentlichen Chats (Übergabe an B7). | Nachgeprüft 27.12.2026, bestanden mit Rest: Je Mandant eine gleichzeitige Frage verhindert Verdrängung, solange es weniger Mandanten als Plätze gibt; Bedingung nicht geprüft/dokumentiert. Nach Abgleich 45.2 verknüpft mit SR-B7-13: Seit #1815 begrenzt eine Zahl je Mandant die gleichzeitigen Fragen; das Archiv kürzt sie beim Start und jede Minute, damit die Summe unter der Gesamtgrenze bleibt, und meldet das in Log und Kennzahl; Nachprüfung zusammen mit SR-B7-13. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z4 (`tief`, B8, ASVS V13): Rechte der Laufzeitrolle auf archivierte Dokumentzeilen. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z5 (`tief`): Tabellenregeln und Tests. | Nachgeprüft, bestanden. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z6 (`tief`, B8, ASVS V16): Nur-Einfügen-Tabellen im Manifest. | Umgesetzt (#1866); unabhängige Nachprüfung offen. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z8 (`tief`, B8, ASVS V16): Schutz der Ergebnisse von Prüflauf und Abbau-Angaben. | Umgesetzt (#1870); Nachprüfung offen. |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z11 (`Hinweis`, B8, ASVS V16): Manifest-Prüfung ausserhalb des Servers. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z14 (`Hinweis`, B8, ASVS V16): Testabdeckung des Löschschutzes. | Umgesetzt (#1842); Nachprüfung offen. |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-03 (`tief`): Zuordnung von Aufnahmen. | Nachgeprüft, bestanden. |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-04 (`tief`): Browser-Richtlinie. | Nachgeprüft, bestanden. |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-05 (`Hinweis`, B9, ASVS V3): Ausnahme der Skript-Richtlinie nur für den Scanner-Worker. | Angenommen: Fabian, 08.12.2026; nötig für die Bilderkennung im Browser, Bedingung: bleibt auf den Worker beschränkt; Prüftermin 08.12.2027. |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-06 (`Hinweis`, B9, ASVS V3): Richtlinie für eingebettete Inhalte weiter als nötig. | Umgesetzt (#1843); nachgeprüft (27.12.2026), bestanden. |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-07 (`Hinweis`, B9, ASVS V14): Vorgehen bei verlorenem Gerät ohne Angaben zu Daten auf dem Gerät. | Umgesetzt (#1845); Nachprüfung offen. |
| Spec 15, 51.4 | B16 | SR-B16-03 (`tief`): Herkunftsprüfung des Zugangsweg-Merkmals. | Repo-Teil nachgeprüft, bestanden; Infrastruktur offen. |
| CI-Lauf 47779298586 | `backend/src/test/java/ch/urinet/archiv/suche/SucheLeistungTest.java` | Drei p95-Messungen lagen im ersten Versuch knapp über 1'000 ms (1'045–1'074 ms); der zweite Versuch desselben Heads war grün. | Erledigt: Zeitmessung beginnt im Worker direkt vor dem Anwendungsfall statt vor Übergabe und Scheduling; Grenzwert und Messumfang unverändert. 20 lokale Läufe grün. |
| CI-Läufe 47711199138, 47675875962 (2) | `backend/src/test/java/ch/urinet/archiv/gemeinsam/adapter/in/kennzahlen/LastHistogrammeHttpTest.java` | Im Job Backend-Gruppe (gruppe-2) fehlte das erwartete `http_server_requests_seconds_bucket`-Histogramm nach fünf Sekunden Polling; beide zweiten Versuche desselben Heads waren grün. | Erledigt: Test in Gruppe 3 ausserhalb des vorangehenden Cucumber-Laufs isoliert; eine Suchanfrage und ein Scrape, ohne Polling oder Wiederholungen. 20 lokale Läufe grün. |
| CI-Lauf 47664191167 | `features/chat/chat-auswertung.feature`, Szenario «Export mit genau 5000 Bewertungen bleibt innerhalb der Grenze» | Im Job Backend-Gruppe (gruppe-1) lief der Export-Aufruf im ersten Versuch in einen `Read timed out`; der zweite Versuch desselben Heads war grün. | Erledigt 08.12.2026: Das 5'000er-Fixture enthielt keine Benutzerfrage. Die korrelierte Exportabfrage suchte deshalb für jede Antwort rückwärts durch die vorherigen Nachrichten derselben Unterhaltung. Eine synthetische Frage vor den Antworten erhält die 5'000 Bewertungen und bildet den realen Datenfluss ab, ohne einen künstlichen quadratischen Suchpfad. |
| CI-Lauf 47693943024 | `features/verwaltung/benutzer-verwalten.feature`, Szenario «Ein Benutzername bleibt nach vollständigem Mandantenabbau gesperrt» | Die zufällige Mandantenkennung kam im UUID-Teil des `instance`-Felds vor und löste einen Fehlalarm in der Prüfung auf Datenleck aus; der zweite Versuch desselben Heads war grün. | Erledigt 08.12.2026: `instance` ist eine zufällige Fehler-UUID und kein Feld für Benutzerdaten. Der Test prüft die tatsächliche frühere Mandantenkennung und Benutzerdaten nur in `type`, `title`, `detail` und `fehlercode`, nicht in `instance`. |
| CI-Lauf 47681150371 | `backend/src/test/java/ch/urinet/archiv/steuer/adapter/in/rest/SteuerExportResourceTest.java` | Der Zugriffsprotokoll-Test erwartete die synthetische Client-IP `192.0.2.17/32`, erhielt im ersten Versuch aber `null`; der zweite Versuch desselben Heads war grün. | Erledigt 08.12.2026: Die Suche allein nach der zufälligen Jahreszahl konnte ältere append-only Auditzeilen anderer Tests treffen, die keine Client-IP hatten. Die Abfrage ist jetzt auf neue Protokoll-IDs und den Datenbank-Zeitpunkt des Teststarts sowie den aktuellen Benutzer und das Jahr begrenzt; die IP-Assertion bleibt bestehen. |

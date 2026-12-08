# QA-Backlog

Offene Soll- und Kann-Punkte aus den Reviews vom 26. und 27.11.2026 sowie bestätigte CI-Flakes,
abgeglichen mit `origin/main`. Stand: 08.12.2026. Nur Punkte, die auf dem aktuellen Stand noch offen sind,
werden aufgeführt.

| PR | Datei | Vorschlag | Status |
| --- | --- | --- | --- |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-01 (`tief`, B1, ASVS V8): Abgleich von Schemaname und Mandant-Code im Mandantenregister. | Erledigt: behoben in #1028 und #1050, nachgeprüft 08.12.2026. |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-02 (`Hinweis`, B1, ASVS V8): Zweite Trennschicht in Datenbank und Ablage; vor Gate Phase 3 entscheiden. | Offen (Security Review 2026-12). |
| Spec 13, 43.1 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-03 (`Hinweis`, B1, ASVS V8): Architekturtest für die Herkunft des Mandanten in Eingangsadaptern. | Erledigt: behoben in #1028 und #1050, nachgeprüft 08.12.2026. |
| #654 | `docs/verfahrensbeschreibung.md`; `.kiro/specs/01-archiv-kern/tasks.md` | Die Fassung vom Treuhänder gegenlesen lassen, freigeben und als PDF/A ablegen. | Von Fabian am 03.12.2026 freigegeben; Gegenlesen durch den Treuhänder und Ablage als PDF/A stehen weiterhin aus (Aufgabe 5.7). |
| #661 | `frontend/package.json`; `frontend/cucumber.mjs` | Falls ein Szenario mit `@flaky` markiert wird, den separaten Lauf automatisiert ausführen und seinen Status sichtbar machen. | Bedingt offen: `e2e:flaky` ist ein manueller Befehl; auf `origin/main` ist aktuell kein Szenario mit `@flaky` markiert. |
| Spec 13, 43.5 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-04 (`tief`, B5, ASVS V2): Erkennung der Trennblätter härten. | Offen (Security Review 2026-12). |
| Spec 13, 43.5 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-05 (`tief`, B5, ASVS V5): Grenzen der Stapel-Vorschau angleichen (= SR-B5-Z4). | Offen (Security Review 2026-12). |
| Spec 13, 43.5 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-06 (`Hinweis`, B5, ASVS V5): zusätzliche Härtung der Dateiauslieferung. | Offen (Security Review 2026-12). |
| Spec 13, 43.8 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-05 (`tief`, B8, ASVS V11): Schlüsselwechsel des Datenschlüssels. | Offen (Security Review 2026-12). |
| Spec 13, 43.8 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-06 (`Hinweis`, B8, ASVS V16): Zuordnung spät festgeschriebener Zeilen zum Manifest-Fenster. | Offen (Security Review 2026-12). |
| Spec 13, 43.8 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-07 (`Hinweis`, B8, ASVS V13): Laufende Prüfung der Bucket-Konfiguration. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-03 (`tief`, B2, ASVS V10): Redirect- und Post-Logout-URIs des PWA-Clients nicht exakt. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-04 (`tief`, B2, ASVS V7): Sitzungsdauer und Leerlauf der Anmeldung. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-05 (`tief`, B2, ASVS V6): Passwort-Richtlinie ohne Liste häufiger Passwörter. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-06 (`Hinweis`, B2, ASVS V6, V16): Ereignistypen des Realms für erfolgreiche Anmeldungen. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-07 (`Hinweis`, B2, ASVS V13): Abgleich des laufenden Realms mit dem Export. | Offen (Security Review 2026-12). |
| Spec 13, 43.2 | `docs/sicherheit/review-2026-12.md`, Abschnitt B2 | SR-B2-08 (`Hinweis`, B2, ASVS V9, V10): Abweichungen nur von ASVS Level 3. | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-02 (`tief`, B4, ASVS V16): Quelladresse in Protokollen ohne einheitliche Auflösung. | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-03 (`tief`, B4, ASVS V13): Vertrauensnetz der Quelladresse; Punkt für die Prüfliste Betrieb (44.3). | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-04 (`tief`, B4, ASVS V16): Nachvollziehbarkeit von Schlüsselereignissen. | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-05 (`tief`, B4, ASVS V6): Absender-Einschränkung der Webseiten-Schlüssel; Stufe im Abgleich 43.14 angehoben (= SR-B1-Z1). | Offen (Security Review 2026-12). |
| Spec 13, 43.4 | `docs/sicherheit/review-2026-12.md`, Abschnitt B4 | SR-B4-06 (`Hinweis`, B4, ASVS V16): Spur der Prüfsummen-Abfrage des Import-Tokens. | Offen (Security Review 2026-12). |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-04 (`Hinweis`, B3, ASVS V8): Einheitliche Sicht des Treuhänders auf unbestätigte Dokumente; Entscheid Fabian zur Auslegung (= SR-B3-Z5). | Offen (Security Review 2026-12). |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-05 (`tief`, B3, ASVS V8, V16): Rechteprüfung der Webseitenfreigabe einer Wissensseite; ergänzt um eine Regel im Endpunkt-Wächter (= SR-B3-Z3, 43.14). | Offen (Security Review 2026-12). |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-06 (`tief`, B3, ASVS V8): Antworten auf fremde und unbekannte IDs bei Steuermappe und Jahresexport (= SR-B3-Z4). | Offen (Security Review 2026-12). |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-07 (`tief`, B3, ASVS V16): Betroffene IDs im Protokoll des Steuer-Tabellenexports. | Offen (Security Review 2026-12). |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-08 (`tief`, B3, ASVS V8): Zuordnung der Laufzeittests im Inventar der Endpunkte (mit 44.2). | Offen (Security Review 2026-12). |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-09 (`Hinweis`, B3, ASVS V8): A8-Prüfung beim Bestätigen. | Offen (Security Review 2026-12). |
| Spec 13, 43.3 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-10 (`Hinweis`, B3, ASVS V8): Eigene Prüfung der Aktion A36 (Steuerkategorien). | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B3 | SR-B3-Z2 (`tief`, B3, ASVS V8): Reihenfolge der Rechteprüfung bei der Neuprüfung von Importentwürfen. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-Z3 (`tief`, B5, ASVS V5, V15): Plattenplatz bei gleichzeitigen Uploads. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B5 | SR-B5-Z7 (`Hinweis`, B5, ASVS V1): Gemeinsame Regel für Formelschutz in Exporten. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-03 (`tief`, B6, ASVS V2): Message-ID als gemeinsamer Schlüssel der Mail-Kanäle. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-04 (`tief`, B6, ASVS V2): Mengengrenzen und Vorrang im Mail- und Scan-Eingang. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-05 (`Hinweis`, B6, ASVS V16): Verknüpfung von SFTP-Ereignis und Stapel. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-06 (`Hinweis`, B6, ASVS V16): Quelle der Uploads mit Import-Token. | Offen (Security Review 2026-12). |
| Spec 13, 43.6 | `docs/sicherheit/review-2026-12.md`, Abschnitt B6 | SR-B6-07 (`Hinweis`, B6, ASVS V13): Netzanschluss des Dienstes `sftp`; ändert Spec 01, 16.28, Entscheid Fabian. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z2 (`tief`, B1, ASVS V8): Tabellenqualifizierung im Belegexport. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z3 (`tief`, B1, ASVS V8): Herkunft des Identitätsattributs Mandant. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z4 (`Hinweis`, B1, ASVS V15): Automatische Regel für rohes JDBC ausserhalb der REST-Schicht. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z5 (`Hinweis`, B1, ASVS V8): Konfiguration des Second-Level-Cache. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z6 (`Hinweis`, B1, ASVS V8): Tests zur Mandantentrennung ergänzen. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B1 | SR-B1-Z7 (`Hinweis`, B1, ASVS V2): Gesamtgrenze des öffentlichen Chats (Übergabe an B7). | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z4 (`tief`, B8, ASVS V13): Rechte der Laufzeitrolle auf archivierte Dokumentzeilen. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z5 (`tief`, B8, ASVS V16, V13): Liste der Nur-Einfügen-Tabellen und ihr Test. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z6 (`tief`, B8, ASVS V16): Nur-Einfügen-Tabellen im Manifest. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z8 (`tief`, B8, ASVS V16): Schutz der Ergebnisse von Prüflauf und Abbau-Angaben. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z11 (`Hinweis`, B8, ASVS V16): Manifest-Prüfung ausserhalb des Servers. | Offen (Security Review 2026-12). |
| Spec 13, 43.14 | `docs/sicherheit/review-2026-12.md`, Abschnitt B8 | SR-B8-Z14 (`Hinweis`, B8, ASVS V16): Testabdeckung des Löschschutzes. | Offen (Security Review 2026-12). |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-03 (`tief`, B9, ASVS V2, V16): Zuordnung von Aufnahmen ohne Anmeldung. | Offen (Security Review 2026-12). |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-04 (`tief`, B9, ASVS V3): Referrer-Richtlinie nicht ausdrücklich gesetzt. | Offen (Security Review 2026-12). |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-05 (`Hinweis`, B9, ASVS V3): Ausnahme der Skript-Richtlinie für den Scanner-Worker; datierte Annahme durch Fabian empfohlen. | Offen (Security Review 2026-12). |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-06 (`Hinweis`, B9, ASVS V3): Richtlinie für eingebettete Inhalte weiter als nötig. | Offen (Security Review 2026-12). |
| Spec 13, 43.9 | `docs/sicherheit/review-2026-12.md`, Abschnitt B9 | SR-B9-07 (`Hinweis`, B9, ASVS V14): Vorgehen bei verlorenem Gerät ohne Angaben zu Daten auf dem Gerät. | Offen (Security Review 2026-12). |
| CI-Lauf 47779298586 | `backend/src/test/java/ch/urinet/archiv/suche/SucheLeistungTest.java` | Drei p95-Messungen lagen im ersten Versuch knapp über 1'000 ms (1'045–1'074 ms); der zweite Versuch desselben Heads war grün. | Offen: Ursache der schwankenden CI-Messung untersuchen; Grenzwert und Testumfang bleiben unverändert. |
| CI-Läufe 47711199138, 47675875962 (2) | `backend/src/test/java/ch/urinet/archiv/gemeinsam/adapter/in/kennzahlen/LastHistogrammeHttpTest.java` | Im Job Backend-Gruppe (gruppe-2) fehlte das erwartete `http_server_requests_seconds_bucket`-Histogramm nach fünf Sekunden Polling; beide zweiten Versuche desselben Heads waren grün. | Offen: Ursache der zeitweise fehlenden Metrik untersuchen; keine längeren Timeouts oder zusätzlichen Wiederholungen. |
| CI-Lauf 47664191167 | `features/chat/chat-auswertung.feature`, Szenario «Export mit genau 5000 Bewertungen bleibt innerhalb der Grenze» | Im Job Backend-Gruppe (gruppe-1) lief der Export-Aufruf im ersten Versuch in einen `Read timed out`; der zweite Versuch desselben Heads war grün. | Offen: Ursache der schwankenden Laufzeit des Exports untersuchen; kein längerer Timeout. |
| CI-Lauf 47693943024 | `features/verwaltung/benutzer-verwalten.feature`, Szenario «Ein Benutzername bleibt nach vollständigem Mandantenabbau gesperrt» | Die zufällige Mandantenkennung kam im UUID-Teil des `instance`-Felds vor und löste einen Fehlalarm in der Prüfung auf Datenleck aus; der zweite Versuch desselben Heads war grün. | Offen: nur Antwortfelder prüfen, in denen frühere Benutzerdaten offengelegt werden könnten. |
| CI-Lauf 47681150371 | `backend/src/test/java/ch/urinet/archiv/steuer/adapter/in/rest/SteuerExportResourceTest.java` | Der Zugriffsprotokoll-Test erwartete die synthetische Client-IP `192.0.2.17/32`, erhielt im ersten Versuch aber `null`; der zweite Versuch desselben Heads war grün. | Offen: Ursache der zeitweise fehlenden IP-Weitergabe im Test untersuchen. |

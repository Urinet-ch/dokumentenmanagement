# OWASP API Security Top 10 (2023): codebasierte Prüfliste

## Umfang und Ergebnis

Statische Prüfung des Quellstands `2ccc3ecf` (`origin/main` am 17.11.2026; Zeilenangaben zu Backend-Quellen in den Abschnitten API1 bis API10 sind Stand `2ccc3ecf` und seither teils verschoben, da `main` weiterlief, besonders `WebseitenGrenzen.java`; massgeblich sind die genannten Methoden- und Szenarionamen) gegen Req 9.2 sowie die Anforderungen 11–15 von Spec 03. Geprüft wurden die vorhandenen Endpunkte der Webseiten-Schnittstelle und die zugehörigen Tests. Es wurden weder Staging noch produktive Systeme angesprochen; die ZAP-Baseline gegen Staging bleibt offen.

Ergänzung F1 am 17.11.2026 (Aufgabe 12.3 Teil 2, aufbauend auf #253 und #263; eigener Quellstand für diese Ergänzung: `origin/main` `e04bdea7` einschliesslich #263 und #258, die Erfassungsnachweise sind per Szenario- und Klassenname belegt, nicht per Zeile des Backends): Die Erfassung ist implementiert. Die folgenden aktualisierten Abschnitte API1, API3, API4, API5, API7 und API9 beziehen ihre Erfassungsnachweise aus `features/sicherheit/mandanten-isolation.feature` (Szenarien «Der echte Erfassungs-Upload begrenzt Datei und gesamte Multipart-Anfrage», «Beide Schlüsselarten sind an jedem automatisch ermittelten Endpunkt getrennt», «Fremde und unbekannte IDs sind bei jeder Dokumentaktion ununterscheidbar», «Hilfslisten und Formulararten bleiben im Mandanten», «Dieselbe Referenz ist je Mandant und Webseite unabhängig belegt», «Referenzen sind auf Status, Liste und Details nur der eigenen Webseite bekannt», «Gleiche Bearbeiterkennungen sind je Mandant und Webseite getrennt»), `features/integration/webseiten-erfassung.feature` und `features/integration/webseiten-pflege.feature` sowie den dort genannten JUnit-Tests. F2–F4 stehen unverändert nach dem Stand von #258.

«Lücke» bezeichnet hier eine fehlende Sicherheitsabdeckung oder eine nicht umgesetzte Funktion. Sie ist nicht gleichbedeutend mit einer bestätigten ausnutzbaren Schwachstelle. In den vorhandenen Lese-, Datei-, Feed- und Chat-Endpunkten wurde kein hoch oder kritisch eingestufter, bestätigter Befund festgestellt.

## Nachtrag: Stand `main` und WordPress-Plugin (27.12.2026)

Nachführung nach Spec 13, Aufgabe 45.1 (Prüfbereich B10), Quellstand `origin/main` `73dac18df`. Statische Prüfung
und lokale Unit-Tests; weder Staging noch produktive Systeme noch ein echtes WordPress wurden angesprochen. Die
Abschnitte API1 bis API10 unten bleiben als Stand 17.11.2026 stehen; wo sich etwas geändert hat, gilt diese Tabelle.
Befundkennungen und Status stehen in `docs/sicherheit/review-2026-12.md`, Abschnitt B10.

| Thema | Stand 27.12.2026 |
|---|---|
| Endpunkte | `docs/schnittstelle/public-v1.yaml` führt zusätzlich `/public/v1/wissen/chat` (öffentlicher Wissenschat, geprüft in B7, Aufgabe 45.2). `PublicVertragTest` und `EndpunktWaechterTest` gleichen Code, Vertrag und Zugangsannotationen weiterhin ab. |
| API1, Mandant und Stufe | Unverändert: Mandant nur aus dem Schlüssel, gemeldete Stufe höchstens die des Schlüssels (`LeseZugriffFilter`), Lese-Feed mit der Stufe des Schlüssels (`FeedZugriff`). Das Plugin meldet die Stufe aus der WordPress-Rolle; nicht angemeldete Besucher und der Chat erhalten `oeffentlich`. |
| API2, Schlüssel | Unverändert (B4). Im Plugin liegen beide Schlüssel mit libsodium verschlüsselt in den WordPress-Optionen; der Schlüssel dazu steht in `wp-config.php`. Die Bindung der gespeicherten Schlüssel an die Archiv-Adresse ist Befund SR-B10-02. |
| API3, Felder | Unverändert. Das Plugin sendet nur die Felder der Allowlist; `zugriff` und `veroeffentlicht` sind aus den Zusatzfeldern ausgeschlossen. |
| API4, Grenzen | Die Drosselung je Quell-IP für `/public/` ist in `deploy/infomaniak/compose.yml` aktiv: `archiv-public-drossel` (50/s, Spitze 200), für die Suche zusätzlich `archiv-public-suche-drossel` (5/s, Spitze 20), höchstens 24 gleichzeitige Anfragen je IP (`archiv-public-gleichzeitig`). Die Aussage «nicht ausgerollt» in API2 und API4 unten ist damit überholt. Alle Besucher einer Webseite teilen den Schlüssel; das Plugin begrenzt nur Downloads je Besucher (SR-B10-01). |
| API5, Funktionen | Unverändert. Im Plugin: Einstellungen nur mit `manage_options` und Nonce; Erfassung nur für die eingestellte Geschäftsstellen-Rolle, mit Erfassungsschlüssel und Nonce je Aktion; die Datei-Ansicht der Erfassung verlangt einen Nonce je Dokument. |
| API6, Abläufe | Chat und Budget: B7 öffentlicher Chat (SR-B7-10, SR-B7-11). Die Erfassung verlangt `If-Match` bei Bestätigen, Ändern, Veröffentlichen, Zurückziehen und Wiederholen; das Plugin reicht den ETag weiter und verwirft bei 412 den lokalen Entwurf. Bearbeiterkennung und Name meldet die Webseite selbst (SR-B10-Z4). |
| API7, SSRF | Unverändert im Archiv: alte URLs werden nie abgerufen, die Erfassung nimmt nur Datei-Bytes. Im Plugin ist die Basis-URL auf `https` ohne Zugangsdaten, Query und Fragment beschränkt; Aufrufe gehen über `wp_safe_remote_*` ohne Weiterleitungen, der öffentliche Download über cURL (SR-B10-Z2). |
| API8, Konfiguration | `/public/` liegt hinter `geo-ch@file` und HSTS; der Kopf `X-Archiv-Zugangsweg` wird geleert. `Cross-Origin-Resource-Policy` gilt bewusst nicht für `/public/` (`docs/abnahme/03-12.3-sicherheit.md`). `no-store` auf jeder Antwort und keine CORS-Freigabe bleiben. Im Plugin: Ausgaben mit WordPress-Escaping, Chat nur als Text, feste Fehlertexte; Härtung der öffentlichen Datei-Route und Seiten-Cache für höhere Stufen: SR-B10-Z1, SR-B10-Z3. |
| API9, Inventar | Unverändert; das Plugin ruft nur feste Lese- und Erfassungspfade auf. |
| API10, fremde APIs | Unverändert für das Archiv. Das Plugin prüft Form und Typen der Archivantworten (Liste, Suche, Filter, Feed) vor der Verwendung. |

Lokal grün auf diesem Stand: `WebseitenRouteTest`, `ErfassungsMetadatenTest`, `WebseitenGrenzenTest`,
`AenderungFeedLogikTest`, `FesterFilterTest`, `AlteUrlTest`, `ZugriffsstufeTest`, `FeedCursorTest`,
`TokenBucketTest`, `LeseAenderungTest`, `WebseitenErfassungKnapperHeapTest` (70 Tests). Die PHPUnit- und
Cucumber-Suiten des Plugins brauchen `wp-env` und wurden nicht ausgeführt. Der Einsatz des Plugins bleibt laut
README bis zum Nachweis der Empfangsgrenzen auf einer echten WordPress-Seite gesperrt.

## Nachtrag: Import, QR-Rechnung und Korrekturquote (18.12.2026)

Abgleich von Endpunktinventar, Code und vorhandenen Tests auf `origin/main` bei `0b40e7347`.
Die folgenden Belege ergänzen die Webseiten-Prüfung; sie sind keine neue ZAP-Baseline.
Szenario-Tags gelten jeweils innerhalb der angegebenen Spec.

| Weg | Vertrag und Grenzen |
|---|---|
| Upload | `POST /api/v1/dokumente`: A1 oder Scope `import`; der Multipart-Teil `vorschlag` ist ausschliesslich mit `import`, für genau eine Datei und mit passender SHA-256-Prüfsumme zulässig. Format `urinet-vorschlag-v1`, höchstens 64 KiB; ungültig: 422 `VORSCHLAG_UNGUELTIG`. Standardgrenzen: 50 MB je Datei und 500 MB je Anfrage. |
| Quellen und Läufe | `GET /api/v1/quellen` und `GET /api/v1/quellen/{code}/laeufe`: A27; Start `POST /api/v1/quellen/{code}/laeufe` und Abschluss `POST /api/v1/quellen/laeufe/{laufId}/abschliessen`: A28 oder Scope `import`. Registerpflege benötigt A28. `POST /api/v1/dokumente/pruefsummen`: A1 oder Scope `import`, höchstens 1000 Prüfsummen. |
| QR-Rechnung | Prüfung und Dublettenregel laufen bei der Verarbeitung, nicht über einen eigenen QR-Endpunkt. Hinweise erscheinen im Dokumentvorschlag; Dubletten über `GET /api/v1/dubletten`. Die Regel `QR_KONTO_REFERENZ` ist inzwischen umgesetzt. |
| Korrekturquote | Die lokale Quote wird intern getrennt nach Mandant und Feld gezählt; es gibt dafür keinen mandantenbezogenen REST-Endpunkt. |

Das Inventar weist für Upload, Start und Abschluss den allgemeinen Authentifizierungsnachweis aus;
dieser allein belegt weder Scope noch Mandantentrennung. Die nachfolgenden Nachweise sind ergänzend
und nach ihrem jeweiligen Prüfgegenstand benannt.

| Risiko | Vorhandener Nachweis für die neuen Wege |
|---|---|
| API1 | `sicherheit/mandanten-neue-wege.feature` (Spec 03, `@req-1.4 @req-9.1`): Importvorschlag, Quelllauf und lokale Quote je Mandant; `DublettenQrIntegrationTest.codeEinesAnderenMandantenErzeugtKeineDubletteUndKeinenKandidaten`. |
| API2 | `ApiTokenPruefungTest.importTokenIstBisZumAblaufzeitpunktGueltigAberNichtDanach` und `.falschesGeheimnisOderWiderrufenErgibtLeer` prüfen die gemeinsame Tokenprüfung. |
| API3 | `LokalerVorschlagUploadTest.formatGroesseUndMehrfacheVorschlaegeWerdenAbgelehnt`; `DokumentVorschlagSicherheitTest.steuerVorschlaegeNurMitSteuerrechtInDokumentUndEingangskorb` und `WebseitenErfassungSteuerVorschlagTest.detailsGebenKeineSteuerVorschlaegeOderSicherheitenAus` prüfen auch den QR-Filter der Antworten. |
| API4 | `LokalerVorschlagUploadTest.vorschlagAnDerGrenzeBleibtAuchMitFehlendemWertGueltig` und `.formatGroesseUndMehrfacheVorschlaegeWerdenAbgelehnt`; `QrPruefungTest.grenzenVorDemZerlegen`; `quellen.feature` (Spec 09, `@req-10.6 @req-10.9`, Prüfsummen-Abfrage). |
| API5 | `LokalerVorschlagUploadTest.vorschlagNurMitImportTokenUndUploadOhneVorschlagUnveraendert`; `quellen.feature` (Spec 09, `@req-10.9`, Registerzugriff; `@req-10.8 @req-15.2`, A27/A28 je Rolle). |
| API6 | `quellen.feature` (Spec 09, `@req-10.3 @req-10.4 @req-10.7 @req-10.9`, echter Lauf; `@req-10.5 @req-10.9`, Trockenlauf); `qr-rechnung.feature` (Spec 14, `@req-5.1 @req-5.5`, Dublettenregel). |
| API7 | `VorschlagsdateiJsonTest.fehlerhafteFormateWerdenOhneInhalteAbgelehnt`; `LokalerVorschlagUploadTest.vorschlagMitAdresseBeimUpload`. |
| API8 | `MicrometerKorrekturZaehlerTest.nurFeldUndMandantAlsTags` und `.lokaleQuoteIstVonModellUndMandantGetrennt`; `LokalerVorschlagUploadTest.lokaleKorrekturquoteImInternenMonitoring` prüft HTTP intern für Rollen, Tokens und beide Mandanten. `DeployHaertungTest.jedeAnfrageTrifftHoechstensEinenRouter` prüft ergänzend die öffentliche Routing-Konfiguration. |
| API9 | `EndpunktWaechterTest.jederEndpunktFragtDieRegelAb` und `.openApiOperationenSindDurchDieRechtematrixAbgedeckt` prüfen die statischen Deklarationen; das Inventar nennt die konkreten Operationen. |
| API10 | `lokaler-vorschlag.feature` (Spec 09, `@req-17.3`, Verarbeitung ohne Modellaufruf); `ErfassungQrTest.ungueltigerCodeKommtNichtInDenPrompt`; `qr-rechnung.feature` (Spec 14, `@req-1.3 @req-1.6`, Prüfhinweis). |

Für die Anzeige der QR-Herkunft und Prüfhinweise ergänzt `qr-eingangskorb-pwa.feature`
(Spec 14, `@req-6.1 @req-6.2`) den Nachweis. Die Szenarien und Tests sind vorhandene
Belege, keine Aussage über einen erneuten Testlauf.

## Abdeckung der Punkte aus Req 9.2

| Punkt | Befund | Beleg oder Folgeaufgabe |
|---|---|---|
| Lesen, Suche, Filter, Umleitung fremder Mandanten | ok | API1; `webseiten-lesen.feature:311`, `:330` |
| Datei und Stream fremder Mandanten | ok | `webseiten-datei.feature:66` |
| Feed und Referenzen fremder Mandanten | ok | `webseiten-feed.feature:153`, `:192` |
| Chat fremder Mandanten und Stufen | ok | `oeffentlicher-chat.feature:363` |
| Stufe `vorstand` und zwei Schlüssel desselben Mandanten mit verschiedenen Stufen (Req 9.4) | ok | API1; `webseiten-lesen.feature:344`, `:363`; `zugriffsstufen.feature:47`; `webseiten-datei.feature:26`, `:40` |
| Erfassung | ok, Code- und Szenariennachweis | Aufgabe 11.10; F1 unten; `mandanten-isolation.feature` |
| Verfügbarkeit der Schlüsselprüfung unter paralleler Last | SR-B4-01 umgesetzt; Gegenprobe für gültige Prüfungen ohne Cache-Treffer | API2; `webseiten-schluessel.feature` (`@req-9.2`, `@req-12.8`), `WebseitenSchluesselPruefungLastTest` |

**Folgeaufgaben** (stehen als Vermerk in `tasks.md` unter 12.3; keine Haken gesetzt):

- **F1 – erledigt (Code-/Testnachweis):** Erfassung (Aufgabe 11.10) mit Grenzen für Requestgrösse, Dateigrösse und Rate (API4), Feld-Allowlist und Schutz vor Massenänderungen (API3), automatischer Scope-Matrix für beide Schlüsselarten und Mandanten (API5), Vertrag und Endpunktinventar (API9) sowie ausschliesslich Datei-Bytes ohne URL-Abruf (API7). Der manuelle ZAP-Nachweis bleibt getrennt offen.
- **F2 (erledigt):** Fehlgeschlagene Prüfungen nehmen nach dem Vergleich je Quellpräfix eine Marke; gültige Prüfungen ohne Cache-Treffer bleiben davon unberührt. Ein voller Quellzähler verwirft keine bestehende Quelle und weist neuen Fehlversuchen keine gemeinsame Grenze zu. Die Vertrauensgrenze für `X-Real-Ip` bleibt bei `QuellAdresse`; vorgelagerte Eingangsgrenzen bleiben unabhängig davon.
- **F3 (erledigt):** Jede laufende Chatfrage reserviert atomar einen eigenen Tokenbetrag im Monats- und Tagesbudget des Mandanten. Nur eine Frage darf das Restbudget überschreiten; weitere gleichzeitige Fragen laufen nur, wenn sie ganz ins Budget passen. Die Reservierung ist ein Lease (`laufend_seit`, `archiv.webseite.chat.reservierung-ablauf`, 3 Minuten): eine verwaiste Reservierung nach Absturz, Deploy oder Freigabefehler entfernt die nächste Frage. Fehler beim Schreiben der Nutzung bleiben bewusst fail-open, erhöhen aber `archiv_oeffentlicher_chat_nutzung_schreibfehler_total` und haben einen Alarmvorschlag in `docs/alarme.md`.
- **F4 (erledigt):** Test zum Fehlerpfad des Pro-Schlüssel-Limiters belegt fail-open und genau einen Anstieg der Kennzahl `archiv_webseite_grenze_ausgefallen_total`; der Alarmvorschlag steht in `docs/alarme.md`.

## API1: Broken Object Level Authorization (BOLA)

**Bedeutung:** Eine Objekt-ID oder ein Filter darf keine Daten ausserhalb des Mandanten oder der für den Schlüssel zulässigen Zugriffsstufe liefern.

**Belege:** `ApiTokenIdentityProvider` bindet Identität, Mandant und Scope (`backend/src/main/java/ch/urinet/archiv/sicherheit/adapter/in/auth/ApiTokenIdentityProvider.java:54-66`); `MandantAufloesung` und `MandantTenantResolver` lösen den Mandanten fail-closed auf (`backend/src/main/java/ch/urinet/archiv/mandant/application/MandantAufloesung.java:25-52`, `backend/src/main/java/ch/urinet/archiv/mandant/adapter/out/persistence/MandantTenantResolver.java:22-30`). `FesterFilter` beschränkt veröffentlichte Leseergebnisse auf die effektive Stufe (`backend/src/main/java/ch/urinet/archiv/integration/application/webseite/FesterFilter.java:26-39`); die SQL-Abfragen für Liste, Suche, Details, Filter und Umleitung binden Filter und Eingaben (`backend/src/main/java/ch/urinet/archiv/integration/adapter/out/persistence/SqlWebseitenLese.java:61-147`). Die gemeldete Stufe (`oeffentlich`, `mitglieder` oder `vorstand`) darf nicht höher als die des Schlüssels sein; die Filterprüfung weist dies zurück (`backend/src/main/java/ch/urinet/archiv/integration/adapter/in/rest/webseite/LeseZugriffFilter.java:63-88`). Stufentrennung innerhalb eines Mandanten: `webseiten-lesen.feature:344` (ein öffentlicher Schlüssel sieht keine höheren Stufen), `:363` (gemeldete Stufe über der des Schlüssels ergibt 403), `zugriffsstufen.feature:47`, `webseiten-datei.feature:26` und `:40` (Stufen `mitglieder` und `vorstand` nur als Stream, sonst 404). Mandantenübergreifende Szenarien: `webseiten-lesen.feature` (Zeilen 310-330), `webseiten-feed.feature` (152-153), `webseiten-datei.feature` (92) und `oeffentlicher-chat.feature` (362-386).

**Erfassung:** `mandanten-isolation.feature` prüft alle dokumentbezogenen Erfassungsaktionen aus dem automatisch ermittelten Inventar in beide Mandantenrichtungen: fremde ID und unbekannte ID ergeben dieselben Problem Details (nur `instance` unterscheidet sich), ohne ETag oder Location; eine eigene positive Gegenprobe schliesst einen pauschal gesperrten Endpunkt aus. Weitere Szenarien prüfen Eingangskorb, Liste, mandanteneigene Formulararten, dieselbe Referenz in zwei Mandanten und zwei Webseiten sowie getrennte Bearbeiterverzeichnisse. `webseiten-feed.feature:192` belegt getrennte Erfassungs-Feeds, `:113` die Referenzsicht je Webseite; `mandanten-isolation.feature` ergänzt Status, Details und Liste.

**Befund:** ok für die vorhandenen Lese-, Erfassungs-, Datei-, Such-, Feed- und Chat-Pfade.

**Restrisiko:** Die Webseite meldet die Zugriffsstufe ihrer Besucherin oder ihres Besuchers; das Archiv begrenzt sie auf die Höchststufe des Schlüssels, verifiziert aber keine Website-Mitgliedschaft. Ein gestohlener Schlüssel erlaubt Zugriff bis zu seiner konfigurierten Höchststufe.

## API2: Broken Authentication

**Bedeutung:** Schlüssel müssen sicher geprüft, widerrufen und abgelaufen behandelt werden; ungültige Schlüssel dürfen die Prüfung nicht unbegrenzt auslasten.

**Belege:** Bearer-Authentifizierung und HMAC-SHA-256-Prüfung mit Attrappenvergleich für unbekannte IDs (`backend/src/main/java/ch/urinet/archiv/sicherheit/adapter/in/auth/ApiTokenAuthMechanism.java`, `backend/src/main/java/ch/urinet/archiv/sicherheit/application/ApiTokenPruefung.java`). Bestehende Prüfwerte werden nach erfolgreichem Vergleich bedingt erneuert. Webseiten-Schlüssel sind an Scope, Webseite und Zugriffsstufe gebunden; Rotationsüberlappung höchstens 30 Tage (`backend/src/main/java/ch/urinet/archiv/sicherheit/application/WebseitenSchluesselVerwaltung.java`).

- **Widerruf:** `webseiten-vertrag.feature:12` (widerrufener Schlüssel ergibt 401) und `ApiTokenPruefungTest.widerrufUndAblaufWirkenTrotzPruefCacheSofort`.
- **Ablauf:** `ApiTokenPruefungTest.widerrufUndAblaufWirkenTrotzPruefCacheSofort` und `.abgelaufenerPruefCacheFuehrtNeuePruefungAus` (Ablauf des Prüf-Caches); Ablauf nach Rotation über `webseiten-schluessel.feature:44` und `:50`.
- **Rotation:** `webseiten-schluessel.feature:44` (Überlappung, beide Schlüssel gültig) und `:50` (ohne Überlappung wird der alte Schlüssel sofort 401).
- **Attrappe und Überlast:** `ApiTokenPruefungTest.unbekannteIdVergleichtTrotzdemEinmalGegenDieAttrappe`, `ApiTokenUeberlastTest.ohneFreienPlatzSofort503MitRetryAfterUndOhnePruefwert`.

**Schutzschichten gegen Erschöpfung der Schlüsselprüfung (Req 9.2):**

1. `HashSperre`: begrenzt das Anlegen von Tokens und die während der Übergangszeit nötigen Prüfungen bestehender Werte. Aktuelle HMAC-Prüfungen benötigen keinen Platz; historische Prüfwerte werden nach erfolgreicher Prüfung erneuert.
2. Prüf-Cache (Req 12.8, `ApiTokenPruefung.java:94-108`, Standard 5 Minuten, höchstens 1000 Einträge, nur für `webseite-*`): Ein warmer Webseiten-Schlüssel braucht keinen Platz. Belege: Szenario «Ein warmer Schlüssel bleibt erreichbar, wenn die HashSperre ausgelastet ist» (`webseiten-schluessel.feature:72`) und `ApiTokenPruefungTest.gueltigerWebseitenSchluesselWartetBeiAusgelasteterHashSperreNicht`.
3. Drosselung je Quell-IP in Traefik: Middleware `archiv-drossel` (10/s, Spitze 50) auf allen Pfaden des Archivs (Spec 01 design.md, Aufgabe 1.9, Restrisiko ebenda; `deploy/infomaniak/compose.yml:108-110`), solange `/public/` über den Router der App läuft (Spec 03 design.md, «Grenzen»). Eine eigene Drosselung für `/public/` (`archiv-public-drossel`, 50/s) ist nur vorgeschlagen (17.11.2026, #241, Aufgabe 11.6) und nicht ausgerollt. Diese Schicht liegt ausserhalb der Anwendung; im Repository belegt sie kein Test, sie ist Konfiguration und je IP wirksam, mehrere Quellen umgehen sie.
4. Anwendungsgrenze je Quellpräfix (`ApiTokenPruefGrenzen`): nur fehlgeschlagene Vergleiche nehmen eine Marke; IPv6 zählt je `/48`. Die Quellentabelle bleibt begrenzt, vollständig aufgefüllte Einträge werden bereinigt, und neue Quellen teilen keinen gemeinsamen Bucket. Tests: `ApiTokenPruefGrenzenTest` (Auffüllen, Wartezeit, Tabellenlimit, isolierte neue Quellen, IPv6), `ApiTokenPruefungTest` und `WebseitenSchluesselPruefungLastTest` (gültige Prüfung ohne Cache-Treffer bei voller Tabelle und parallelen Fehlversuchen), `QuellAdresseTest`, `ApiTokenAuthMechanismTest` und Szenario `webseiten-schluessel.feature` (`@req-9.2`, `@req-12.8`). `ProblemFehlerRouteTest` belegt 429 mit `Retry-After` und `grund=SCHLUESSELPRUEFUNG`.

**Befund:** SR-B4-01 ist auf Anwendungsebene behoben: Gültige Schlüssel bleiben auch ohne Cache-Treffer bei parallelen fehlgeschlagenen Prüfungen und voller Quellentabelle prüfbar. Die Grenze wird erst nach einem fehlgeschlagenen Vergleich belastet; überzählige Fehlerquellen erhalten keinen gemeinsamen Zähler. Die Quelladresse löst `QuellAdresse` auf; Prüfgrenze und Absenderprüfung der Webseiten-Schlüssel nutzen dieselbe Auflösung.

**Restrisiko:** Prüf- und Zählerzustände liegen im Prozessspeicher; eine Mehrinstanz-Ausführung benötigt gemeinsame Zähler. Während bestehende Prüfwerte erneuert werden, bleibt deren Prüfung durch die `HashSperre` begrenzt. Die vorgelagerte Traefik-Drosselung bleibt unabhängig von der Anwendungsgrenze.

## API3: Broken Object Property Level Authorization (BOPLA)

**Bedeutung:** Antworten dürfen nur freigegebene Felder enthalten; Schreibpfade müssen geschützte Felder wie Zugriffsstufe und Veröffentlichung gegen unzulässige Massenänderungen absichern.

**Belege:** Vorhandene Leseantworten werden über explizite DTO-Felder aufgebaut (`backend/src/main/java/ch/urinet/archiv/integration/adapter/in/rest/webseite/WebseitenLesenResource.java:104-188`). Verhaltensbelege der Leseseite: `webseiten-lesen.feature:166` (Felder «id,titel,reihe,ausgabe,jahr,datum,zugriff,seiten,auszug» und nur diese) und `:171-178` (nie Dateiname, Vertraulichkeit, Status, Partner oder eine URL). Die Erfassung verwendet ebenfalls eigene DTOs. `ErfassungsMetadatenTest.unerlaubteFelderTypenUndMehrdeutigesJsonSindRot` und `webseiten-pflege.feature:42` prüfen die strikte Feld-Allowlist für PATCH und Bestätigen, einschliesslich `dateiname`, `mandant`, `status`, direkter Veröffentlichung, falscher Typen, doppelter Schlüssel und nachfolgenden JSONs. `webseiten-pflege.feature:20` prüft den vollständigen Rollback bei ungültiger Bestätigung. Veröffentlichung und Rückzug sind eigene, versionsgeprüfte Aktionen (`:86`); A8 gilt für Vertraulichkeit und Personenzuordnung. `ErfassungsMetadatenTest.personenzuordnungIstNurBeimBestaetigenWieInDerWebAppErlaubt` belegt die engere PATCH-Allowlist.

**Befund:** ok für Lese- und Erfassungswege; die bisherige Prüfbarkeitslücke F1 ist geschlossen.

**Restrisiko:** Neue Schreibfelder müssen weiter ausdrücklich in Allowlist, Vertrag und Negativtests aufgenommen werden.

## API4: Unrestricted Resource Consumption

**Bedeutung:** Anfragen, Suchvorgänge, Uploads, Chats und Dateistreams müssen begrenzt werden, damit einzelne Schlüssel keine unverhältnismässigen Ressourcen verbrauchen.

**Belege:** Pro-Schlüssel-Grenzen für Lesen und Suche sowie getrennte Grenzen für Chat sind in `WebseitenGrenzen` und `OeffentlicheGrenzen` implementiert (`backend/src/main/java/ch/urinet/archiv/integration/application/webseite/WebseitenGrenzen.java:17-29,106-155`; `backend/src/main/java/ch/urinet/archiv/ki/application/oeffentlich/OeffentlicheGrenzen.java`, Methoden `annehmen` und `aufteilen`). Streams sind global und je Schlüssel begrenzt und haben Zeitlimits (`backend/src/main/java/ch/urinet/archiv/integration/application/webseite/DateiPlaetze.java:11-17,46-97`; `backend/src/main/java/ch/urinet/archiv/integration/application/webseite/StreamLauf.java:17-28,88-115`). Der Feed ist auf höchstens 500 Einträge begrenzt (`backend/src/main/java/ch/urinet/archiv/integration/application/webseite/AenderungFeed.java:29-30,54-62`). Szenarien dazu: `webseiten-grenzen.feature:12-65` und `webseiten-datei.feature:150-203`; Limiter-Fail-open ist durch `WebseitenGrenzenTest.internerFehlerLaesstAnfrageDurchUndErhoehtGenauDieAusfallkennzahl` belegt.

**Erfassung:** `mandanten-isolation.feature` prüft am echten Multipart-Endpunkt 51 MiB gegen die Dateigrenze von 50 MiB und 61 MiB gegen die Test-Anfragegrenze von 60 MiB: jeweils 413, keine Dokumente oder Referenzbindung. `webseiten-grenzen.feature:42` prüft die stündliche Uploadgrenze am echten Upload-Endpunkt (im Test 3 statt 120/h); `WebseitenGrenzenTest.uploadsSindProStundeBegrenztUndZaehlenImErfassungBucketMit` prüft den gemeinsamen Bucket. `WebseitenGrenzenTest.pruefdateienHabenEngereSpitzeUndZaehlenAuchImErfassungsbucket` belegt die zusätzliche Dateigrenze von 1/s, Spitze 2. `DateiStreamTest` prüft den tatsächlichen Erfassungs-Stream mit 50 MiB und weniger als 1 MiB Thread-Allokation; `WebseitenErfassungKnapperHeapTest` belegt nur den Hash-Pfad mit 96 MiB bei 64-MiB-Heap, ausdrücklich nicht das Multipart-Spooling.

**Befund:** Erfassungsgrenzen nachgewiesen, F1 geschlossen. Der Fehlerpfad des Pro-Schlüssel-Limiters lässt bei einem unerwarteten Laufzeitfehler bewusst fail-open; ein vom Angreifer auslösbarer Fehler wurde nicht nachgewiesen. F4 ist durch den Test zum Durchlass und zum Kennzahlanstieg abgedeckt.

**Restrisiko:** Verteilte ungültige Schlüsselanfragen können weiterhin gemeinsame Prozessressourcen belasten (F2, trotz Betriebseinstellung; die zusätzliche Traefik-Drosselung ist nicht ausgerollt). Bei einem Fehler beim Schreiben der Chat-Nutzung ist die Monatsgrenze nicht garantiert (F3, bewusst fail-open mit Kennzahl und Alarmvorschlag).

## API5: Broken Function Level Authorization

**Bedeutung:** Jeder Endpunkt muss den passenden Scope und die erforderlichen Rechte erzwingen; Lese- und Erfassungsschlüssel dürfen nicht austauschbar sein.

**Belege:** `ZugangFilter` verlangt den passenden Webseiten-Scope und weist nicht annotierte Pfade geschlossen ab (`backend/src/main/java/ch/urinet/archiv/sicherheit/adapter/in/rest/ZugangFilter.java:53-109`). `EndpunktWaechterTest.jederEndpunktFragtDieRegelAb` kontrolliert die REST-Endpunkte; der Wächter weist öffentliche Methoden ohne Zugangsannotation zurück (`backend/src/test/java/ch/urinet/archiv/sicherheit/EndpunktWaechterTest.java:86-95,168-190`). Szenarien prüfen die Trennung von Lese- und Erfassungsschlüsseln (`backend/src/test/resources/features/sicherheit/webseiten-schluessel.feature:15-23`).

**Erfassung:** `mandanten-isolation.feature` durchläuft für beide Mandanten alle produktiven REST-Endpunkte aus `WebseitenEndpunkte.alle()` mit der jeweils falschen Schlüsselart: Lese-Schlüssel gegen sämtliche Erfassungswege einschliesslich Upload, Bearbeitermeldung, Feed, Hilfslisten und aller Mutationen; Erfassungs-Schlüssel gegen sämtliche Lesewege einschliesslich Chat. Jede Anfrage erwartet 403 `NICHT_ERLAUBT`. Das Inventar entsteht aus REST- und Zugangsannotationen, nicht aus einer handgepflegten Routenliste; der Endpunktwächter erzwingt die Annotation.

**Befund:** ok für implementierte Endpunkte; Prüfbarkeitslücke F1 geschlossen.

**Restrisiko:** Die Scope-Matrix prüft die produktiven Endpunkte, nicht deaktivierte Test-Proben.

## API6: Unrestricted Access to Sensitive Business Flows

**Bedeutung:** Chat und Änderungs-Feed dürfen nicht missbraucht werden, um Kosten oder Verarbeitung ausserhalb der vorgesehenen Grenzen auszulösen.

**Belege:** Der Chat begrenzt Anfragen je Client und Webseite sowie parallele Fragen; Gesprächszustand wird an Mandant, Webseite, Client und Zugriffsstufe gebunden (`OeffentlicheGrenzen.annehmen`; `backend/src/main/java/ch/urinet/archiv/ki/application/oeffentlich/OeffentlicheGespraeche.java:64-73,109-112`). Monats- und Tagesbudget werden je Frage atomar reserviert und die Nutzung danach addiert (`OeffentlicheFragen.java`, `JdbcMandantBudget.java`; Changesets `public/250` und `public/251`). Die Szenarien «Jede Frage verbraucht Tokens …», «Reicht das Budget nur für eine Frage …», «Zwei Besucher desselben Mandanten fragen gleichzeitig …», «Ein Besucher belegt nicht alle Plätze seines Mandanten», «Sind alle Plätze eines Mandanten belegt …» und «Ein Fehler beim Schreiben des Monatsbudgets wird in einer Kennzahl erfasst» in `oeffentlicher-chat.feature` sowie `JdbcMandantBudgetPlaetzeTest` (gleichzeitige Reservierungen gegen PostgreSQL) belegen Budgetgrenze, erlaubte letzte Überschreitung und fail-open mit Kennzahl.

**Befund:** Je Mandant laufen höchstens drei Fragen gleichzeitig, je Client eine. Nur die erste darf das Budget um ihren tatsächlichen Verbrauch überziehen, weitere brauchen volle Deckung. Die Plätze aller Mandanten mit Lese-Schlüssel liegen zusammen unter der Gesamtgrenze; bei mehr Mandanten kürzt das Archiv die Zahl je Mandant (beim Start und jede Minute). Ein Mandant verdrängt also keinen anderen, solange es weniger Mandanten als Plätze gibt. Die Grenzen je Client und Webseite werden zuerst geprüft, die Reservierung danach; ein mit `LAEUFT` abgelehnter Versuch zählt im Stundenlimit des Clients. Die Reservierung verfällt nach 3 Minuten (Lease), ein Absturz sperrt den Mandanten also nicht dauerhaft. Ein Schreibfehler bleibt bewusst fail-open, damit ein bereits begonnener Stream nicht abbricht; der Adapter erhöht dann `archiv_oeffentlicher_chat_nutzung_schreibfehler_total` und `docs/alarme.md` schlägt einen Alarm vor. Im Fehlerfall ist die Budgetobergrenze nicht nachgewiesen; dies ist ein begrenztes Abrechnungsrisiko, kein Rechte- oder Mandantenbypass.

**Restrisiko:** Eine Frage kann das öffentliche Monatsbudget um ihren Verbrauch überschreiten; weitere gleichzeitig angenommene Fragen müssen zunächst durch ihre Reservierung gedeckt sein, ein abgebrochener letzter Modellaufruf wird vorsichtig geschätzt gebucht. Mit den Standardwerten und drei Plätzen kann die insgesamt gebuchte Überschreitung im ungünstigsten Fall rund 270'000 Tokens im Archivchat oder rund 510'000 im Wissenschat betragen. Diese Werte sind nicht addierbar, weil beide Modi dieselben Plätze und dasselbe öffentliche Monatsbudget je Mandant teilen. Separat davon zählt der öffentliche Wissenschat zum Monatsbudget der Wissensbasis (Standard 1'000'000 Tokens); die Vorprüfung (`WissenModellBudget.chatPruefen`) reserviert nichts. Gegenüber der schon vorher möglichen einen Frage können die zwei zusätzlichen Plätze im ungünstigsten Fall rund 370'000 gebuchte Tokens zusätzlich (37 % des Wissensbasisbudgets) verursachen; zusammen mit der schon vorher möglichen Frage sind es rund 555'000 Tokens (rund 55 %). Fabian hat beide Budgetwirkungen am 27.12.2026 angenommen; sie beziehen sich auf getrennte Budgets und werden nicht miteinander addiert. Die Nachrechnung verwendet drei Antworten zu je 4'000 Zeichen im öffentlichen Gesprächsverlauf und fünf volle Werkzeugergebnisse (Spec 03 `design.md`, «Chat-Budget-Reservierung»; Spec 04 `design.md`, «Wissenschat und Archivchat»). Dies sind überwiegend gebuchte Schätzwerte; der tatsächliche Verbrauch liegt weit darunter. Einordnung `tief`. Ein Schreibfehler macht die Grenze unbelegt. Bei knappem Restbudget läuft je Mandant wieder nur eine Frage aufs Mal. Mehrere Clients können die Plätze eines Mandanten zeitweise belegen (Stundengrenze je Webseite 600), nicht aber die eines anderen, ausser es gibt so viele Mandanten wie Plätze (Kennzahl `archiv_oeffentlicher_chat_plaetze_lage`).

## API7: Server-Side Request Forgery (SSRF)

**Bedeutung:** Vom Aufrufer gelieferte URLs dürfen den Server nicht dazu bringen, beliebige interne oder externe Ziele abzurufen.

**Belege:** Alte URLs werden normalisiert und als gebundener Datenbankwert gesucht; die URL wird nicht abgerufen (`backend/src/main/java/ch/urinet/archiv/integration/domain/webseite/AlteUrl.java:31-70`; `backend/src/main/java/ch/urinet/archiv/integration/adapter/out/persistence/SqlWebseitenLese.java:138-147`). In den geprüften öffentlichen Webseiten- und Chat-Pfaden wurde kein ausgehender HTTP-Aufruf festgestellt. Spec 03 Req 10.2 verlangt Datei-Bytes statt eines abzurufenden Datei-Links.

**Erfassung:** Das Szenario «Unzulässige Multipart-Teile und Bearbeiterkennungen werden abgelehnt und speichern nichts» in `webseiten-erfassung.feature` (Teil «datei» und Teil «url») sendet am echten Upload einen zusätzlichen Multipart-Teil `url`: 400 `ANFRAGE_UNGUELTIG`, keine Dokumente oder Referenzbindung. Der Upload nimmt genau Datei-Bytes und Referenz entgegen; die Metadaten-Allowlist bietet keinen URL-Import. Die Datei wird nie über eine vom Aufrufer angegebene Adresse geholt.

**Befund:** kein URL-Abrufpfad in den geprüften öffentlichen Routen; F1 belegt.

**Restrisiko:** Künftige Erweiterungen dürfen keinen URL-Import ohne neue Prüfung ergänzen.

## API8: Security Misconfiguration

**Bedeutung:** CORS, Cache, Sicherheitsheader und Fehlerantworten müssen so konfiguriert sein, dass keine unnötigen Daten offengelegt werden.

**Belege:** `WebseitenRoute` setzt `no-store` auch für Fehlerantworten (`backend/src/main/java/ch/urinet/archiv/integration/adapter/in/rest/webseite/WebseitenRoute.java:103-148`). Problem Details enthalten feste Texte statt interner Fehlerdetails (`backend/src/main/java/ch/urinet/archiv/gemeinsam/adapter/in/rest/ProblemAntwort.java:14-22,54-83`; `ProblemFehlerRoute.java:99-122`). Streams setzen `nosniff` und `no-store` (`WebseitenLesenResource.java:315-325`). Tests: `WebseitenRouteTest.ohneSunsetNurNoStore`, `.internerPfadIstVonAussenGesperrt` sowie Szenarien in `webseiten-vertrag.feature:18-46`. CORS: `zugriffsstufen.feature:178-180` («Die Webseiten-Schnittstelle gibt kein CORS frei», je Methode kein `Access-Control-Allow-Origin` bei gesetztem Herkunftskopf) und `webseiten-lesen.feature:392-395` («Jede Antwort ist nicht zwischenzuspeichern und ohne CORS»).

**Befund:** ok für statische Konfiguration, Cache- und Fehlerverhalten. CORS ist in der Konfiguration nicht aktiviert und durch die zwei genannten Szenarien zur Laufzeit belegt.

**Restrisiko:** Gemäss Vertrag bleibt CORS deaktiviert; Schlüssel gehören nur auf den Webseitenserver.

## API9: Improper Inventory Management

**Bedeutung:** Vertrag, implementierte Routen und deren Sicherheitsdeklarationen müssen übereinstimmen und vollständig inventarisiert sein.

**Belege:** `PublicVertragTest.codeUndDateiBeschreibenDieselbenPfade` gleicht Code und Vertrag ab (`backend/src/test/java/ch/urinet/archiv/integration/PublicVertragTest.java:61-65`); `EndpunktWaechterTest` prüft die Sicherheitsdeklarationen (`backend/src/test/java/ch/urinet/archiv/sicherheit/EndpunktWaechterTest.java:86-95`). Der Vertrag führt Lese-, Chat- und Feed-Endpunkte auf (`docs/schnittstelle/public-v1.yaml`).

**Erfassung:** Der Vertrag enthält Upload, Bearbeitermeldung, Status/Liste/Details, Hilfslisten, PATCH, Bestätigen, Veröffentlichen/Rückzug, Wiederholen und Prüfdatei sowie den Erfassungs-Feed. `PublicVertragTest` gleicht Pfade und DTO-Schemas mit dem Scanner ab. `WebseitenEndpunkte.alle()` ermittelt die produktiven Methoden automatisch; die ausführbare Scope-Matrix prüft jede Methode. Test-Fixtures werden über ArchUnits `DO_NOT_INCLUDE_TESTS` ausgeschlossen.

**Befund:** ok, bisherige Funktions-/Prüflücke F1 geschlossen.

**Restrisiko:** Neue dokumentbezogene Methoden verlangen eine eigene positive Gegenprobe in der ID-Matrix; sonst schlägt diese bewusst fehl.

## API10: Unsafe Consumption of APIs

**Bedeutung:** Aufrufe externer Dienste und Werkzeuge müssen begrenzt und kontrolliert sein; nicht vertrauenswürdige Dokument- oder Benutzereingaben dürfen keine unzulässigen Aktionen auslösen.

**Belege:** Die KI-Basis-URL wird beim Start auf Schema und Host geprüft (`backend/src/main/java/ch/urinet/archiv/ki/adapter/out/KiBasisUrlPruefung.java:93-160`; `ChatModell.java:12-21,67-78`). Der öffentliche Agent stellt nur Suche und Anzeige bereit; Treffer werden erneut gegen den Zugriffsschutz geprüft (`backend/src/main/java/ch/urinet/archiv/ki/adapter/out/langchain4j/OeffentlicherAgent.java:12-29`; `backend/src/main/java/ch/urinet/archiv/ki/adapter/in/werkzeug/OeffentlicheWerkzeuge.java:20-26,75-93`; `backend/src/main/java/ch/urinet/archiv/ki/application/oeffentlich/OeffentlicheAbfragen.java:146-163`). Dokumenttext wird vor dem Modellaufruf neutralisiert; ein Prompt-Injection-Szenario steht in `oeffentlicher-chat.feature:147-165`. Ein Mail-Aufruf im geprüften öffentlichen Pfad wurde nicht festgestellt.

**Befund:** teilweise ok; kein unzulässiger Werkzeug- oder Mailpfad festgestellt.

**Restrisiko:** Die ursprüngliche Besucherfrage wird dem Modell unverändert übermittelt; nur die gespeicherte Fassung wird bereinigt (`OeffentlicheFragen.java:110-117,211-219`). Die Bereinigung erkennt Namen ausdrücklich nicht (`backend/src/main/java/ch/urinet/archiv/ki/domain/oeffentlich/FrageBereinigung.java:5-10,29-40`). Das ist ein Datenschutz- und Abdeckungsrisiko; eine Offenlegung durch den Anbieter oder ein unzulässiger Zugriff ist damit nicht belegt.

## Offene Nachweise
- **Stand 27.12.2026 (45.1):** keine Befunde ab `mittel`; zwei `tief` und fünf Hinweise zum Plugin und Betrieb (SR-B10-01, SR-B10-02, SR-B10-Z1 bis Z5, siehe Bericht B10). Die Traefik-Drosselung für `/public/` ist inzwischen konfiguriert (Nachtrag oben).
- **Hoch/kritisch:** keine bestätigten offenen Befunde in den geprüften, vorhandenen öffentlichen Endpunkten.
- **Mittel:** Verteilte ungültige Schlüsselanfragen können weiterhin gemeinsame Prozessressourcen belasten (F2, trotz Betriebseinstellung; die zusätzliche Traefik-Drosselung ist nicht ausgerollt). Bei einem Fehler beim Schreiben der Chat-Nutzung ist die Monatsgrenze nicht garantiert (F3, bewusst fail-open mit Kennzahl und Alarmvorschlag). F1 ist durch die Erfassungsnachweise geschlossen.
- **Tief:** Unveränderte Besucherfrage an das Modell. Der Limiter-Fehlerpfad (F4) ist mit Kennzahltest belegt.
- **Offen für Fabian:** ZAP-Baseline gegen Staging (Req 9.2). Dieser Codebericht ersetzt den Staging-Test nicht.

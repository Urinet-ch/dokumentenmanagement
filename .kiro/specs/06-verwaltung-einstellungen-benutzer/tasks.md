# Implementation Plan — 06 Einstellungen, Benutzer und Berechtigungen verwalten

Voraussetzungen: Spec 06 auf `main` gemergt, die vier Entscheide aus design.md «Open Points» gefallen (Aufgabe 19.1),
Spec 01 bis einschliesslich Gate Phase 1 umgesetzt (Anmeldung 1.4, API-Tokens 1.5, Protokoll und Benutzerverzeichnis 5.1).
Welle 19 (Benutzer und Rollen) hängt nicht von Spec 05 ab und kann parallel zu den Wellen 17 und 18 laufen; Wunsch: vor
Welle 10 (Benutzer von `vhf-gsk`), nach der Entscheidung zu Spec 03, 3.5. Welle 20 (Einstellungen) setzt Spec 05, Aufgabe
17.7 voraus. Wellen, Rollen und Gates wie in `docs/umsetzungsplan.md`; Arbeitsweise (ein Branch und PR je Aufgabe) nach
`CLAUDE.md`, Branch `feature/06-<aufgabe>-<stichwort>`. Steht ein Wert noch auf «[offen: …]», wird er nicht geraten; die
Aufgabe wartet auf den Entscheid. Abhängigkeiten zu anderen Specs stehen als `Spec 0n: <Aufgabe>`. Jede Aufgabe liefert für
ihre Anforderungen Cucumber-Szenarien mit `@req-<x.y>` und `@spec-06` unter `features/verwaltung/` (ausser bei
Nachweis-Vermerk) und erfüllt die Definition of Done aus `tech.md`. Führt eine Aufgabe einen Fehlercode oder eine Aktion ein
oder erweitert sie die Rechtematrix, trägt sie das im selben PR in Spec 01 nach (design.md «Error Handling» und
«Protokoll», requirements.md 2.6; `FehlercodeSpecTest`, `RechtematrixSpecTest`). Jede Aufgabe ist höchstens etwa drei
Stunden gross. Aufgaben mit **[Fabian]** erledigt Fabian (Realm, Secrets, Deploy, Messungen), nicht der Agent; kein Zugriff
auf Server oder Secrets aus der Sitzung.

## Welle 19 — Dienstkonto, Benutzer und Rollen
- [x] 19.1 Entscheide und Spike Keycloak [Backend]
  - Die vier Entscheide aus design.md «Open Points» (vhf-gsk, Löschfrist, Wissens-Einstellungen, Alarm-Empfänger und
    Budget) sind mit dem Merge dieses PR gefallen oder stehen als Notiz im PR.
  - Spike gegen den Dev Service mit Keycloak 26.8.2 (Ergebnis als «Umsetzung 19.1» in design.md): feingranulare Admin-Rechte
    (`map-roles` nur auf die vier Archiv-Rollen) für das Dienstkonto; interner Zugang und Aussteller des
    Tokens (`KC_HOSTNAME_BACKCHANNEL_DYNAMIC`); Rotation des Client-Secrets mit Überlappung; `auth_time` im Access-Token;
    `prompt=login` gegen den Cookie-Zweig von `browser-totp-pflicht`; `execute-actions-email` für einen Benutzer ohne Passwort
    mit den drei Aktionen; Suche `q=mandant:<m>`; Rollenmitglieder (`/roles/{rolle}/users`).
  - Stand: nachgewiesen sind Suche `q=mandant:<m>`, Rollenmitglieder, Issuer, Token-Rollen und der Dienstkonto-Aufruf (401 ohne
    Standard-Scope `kc-admin-api`, 200 mit ihm, siehe design.md «Umsetzung 19.1»); `auth_time`, `prompt=login`,
    `execute-actions-email`, interne Adresse und Secret-Rotation sind mit 19.2 nachgewiesen (design.md «Umsetzung 19.2»).
    Der Entscheid zu FGAP und `manage-users` ist in design.md «Open Points» festgehalten. Betriebsnachweise folgen in 19.3.
    Nachweis 24.11.2026: Der Step-up-Endpunkt und der Test gegen Keycloak sind mit 19.10 umgesetzt (Req 7.2);
    die Betriebsnachweise zur internen Compose-Verbindung und zum Ablauf der Secret-Überlappung bleiben bei 19.3 [Fabian].
  - _Anforderungen: 5.2, 5.3, 7.2_
  - _Abhängig von: Spec 01: 1.4_

- [x] 19.2 Realm-Export und Realm-Tests [Infra]
  - Client `archiv-verwaltung` ohne Secret im Export und mit den drei Rollen des Dienstkontos und dem Standard-Scope `kc-admin-api` (Härtung nach 19.1);
    Passwort-Richtlinie; Access-Token-Lebensdauer 300 s; Lebensdauer der Aktions-Links; Ereignisse und Admin-Ereignisse mit
    400 Tagen; `auth_time`-Mapper; Test-Realm mit Dienstkonto und SMTP an Mailpit; `RealmExportTest` und `ExportKeycloak`
    erweitert (nur diese Rollen, kein Secret, kein Realm-Admin, Benutzerprofil unverändert).
  - Stand: Export, Test-Realm und Tests umgesetzt (PR #385); `adminEventsExpiration` gesetzt. Keycloak erzeugt beim
    Erstimport das Dienstkonto-Secret selbst; `start.sh` übergibt keines. `ARCHIV_BASIS_URL` schreibt `schreibe-env.sh`
    aus `HOST_ARCHIV`. Das tatsächlich verwendete Secret und seine Pflichtprüfung folgen in 19.3.
    Nachweis 4.9: Szenarien zu Rollenwechsel und Sperre in `benutzer-verwalten.feature` (19.9).
    Nachweis 25.11.2026: Die Ablaufgrenze wird pro Mandant aus derselben Gültigkeitsdauer berechnet, die beim
    erfolgreichen Versand an Keycloak übergeben wird. Liste und Detail zeigen Ablaufdatum und Status; Altbestände
    bleiben «Ablauf nicht bekannt». `EinladungZeitTest` prüft `ANLEGEN`, `REAKTIVIEREN`, erneutes Senden,
    fehlgeschlagenen Versand und Altbestand. `EinladungVersandpfadeTest` prüft Zugang zurücksetzen und E-Mail-Änderung,
    einschliesslich «Versand ok, Speichern schlägt fehl»; `@req-7.4` prüft beide Status und Altbestand bei 375/1280 px
    in hell/dunkel samt axe. Die Checkbox wird durch diese Nachweise geschlossen; Betriebsnachweise bleiben 19.3.
  - Nachgelagert [Fabian] (Entscheid 21.11.2026): Betriebsnachweis der internen Compose-Verbindung mit korrektem
    Issuer und der automatischen Ablaufzeit der Secret-Überlappung in 19.3.
  - _Anforderungen: 3.17, 4.9, 5.2, 5.3, 6.9, 7.4_
  - _Abhängig von: 19.1_

- [x] 19.3 Stufe A: Dienstkonto, SMTP, Secrets, Deploy [Fabian]
  - [Fabian] (neu 21.11.2026) Secret-Datei `namenssperre_salz` (32 zufällige Bytes, Base64-kodiert) als GitHub-Secret hinterlegen und ins Deploy-Bundle aufnehmen; dauerhaft sichern, Pflichtprüfung wie beim Dienstkonto-Secret (erst mit 19.7).
  - Realm-Änderungen einmalig per `kcadm.sh` im Wegwerf-Container (der Import wirkt nur beim ersten Start); GitHub-Secrets
    `KEYCLOAK_VERWALTUNG_SECRET` und `KEYCLOAK_SMTP_PASSWORT`, Secret-Dateien im Deploy-Bundle und Pflichtprüfung im Workflow;
    Compose: Secret für `api`; Admin-Konsole bleibt nicht öffentlich; Probe: Token des Dienstkontos holbar; Notfallunterlagen
    um das neue Secret ergänzt.
  - Hinweis (Hotfix 21.11.2026): `SecretPruefung` verlangt `keycloak_verwaltung_secret` erst, wenn
    `ARCHIV_KEYCLOAK_ADMIN_URL` gesetzt ist; Secret und Adresse in Compose darum im selben Schritt setzen.
    Umgesetzt: Anforderung 5.3 Kriterium 4, `design.md`, `SecretPruefung`, `SecretPruefungTest` (api und kommando ohne Adresse).
  - Nachgelagert [Fabian] (Entscheid 21.11.2026): bestehenden Realm einmalig aktualisieren und die Betriebsnachweise
    für interne Verbindung mit korrektem Issuer und automatische Ablaufzeit der Secret-Überlappung führen.
  - Stand 23.11.2026 (Betrieb, Fabian; Nachweise im PR #506 und im Deploy-Lauf 45178149286): `namenssperre_salz` (Standard-Base64, 32 Bytes; die Pflichtprüfung im Workflow prüft das Format, nachdem ein falsch formatiertes Secret vier Deploys am 22./23.11.2026 scheitern liess), `KEYCLOAK_VERWALTUNG_SECRET` und `KEYCLOAK_SMTP_PASSWORT` als GitHub-Secrets und im Bundle; Realm einmalig per `kcadm.sh` im Wegwerf-Container nachgerüstet (Client `archiv-verwaltung` mit Dienstkonto, SMTP über `asmtp.mail.hostpoint.ch` Port 587 STARTTLS, Passwort-Richtlinie); Deploy mit dem neuen Compose grün (api, db, kc gesund). Nachweise: Prüfsummen von Client-Secret in Keycloak und Datei auf der VPS gleich; Benutzerliste lädt (Token des Dienstkontos holbar); Testmail von Keycloak (`execute-actions-email`) zugestellt. **Offen:** Notfallunterlagen um die neuen Secrets ergänzen [Fabian] und der nachgelagerte Teil (interne Verbindung mit korrektem Issuer, automatische Ablaufzeit der Secret-Überlappung); die Checkbox bleibt bis dahin offen.
  - _Anforderungen: 5.2, 5.3, 5.4, 6.9, 7.4_
  - _Abhängig von: 19.2_

- [x] 19.4 Port `IdentitaetsDienst` und Adapter Keycloak [Backend]
  - Port, Dev-Stub, `KeycloakAdminAdapter` (JDK-HTTP-Client, Positivliste der Aufrufe, Token-Cache, Zeitgrenzen, zwei gleichzeitige
    Aufrufe, Schutzschalter, Fehlerabbildung auf 502 und 503, Filter auf `mandant`), Detail-Health; `SecretPruefung` verlangt
    `keycloak_verwaltung_secret` für `api` und Kommando; Konfiguration `archiv.verwaltung.keycloak.*`; WireMock-Tests
    (Zeitüberschreitung, 5xx, 401 des Dienstkontos, Schutzschalter, kein Wiederholungssturm).
  - Codes `IDENTITAETSDIENST_FEHLER`, `IDENTITAETSDIENST_NICHT_ERREICHBAR` in Spec 01 und Enum.
  - Folgt später: Alarm bei 502 (Req 5.6) mit 19.13, Belegung von `ARCHIV_KEYCLOAK_ADMIN_URL` in prod (Req 5.3) mit 19.3,
    Abbildung `KonfliktException` auf 409 `BENUTZER_EXISTIERT` mit 19.7.
  - _Anforderungen: 3.3, 5.1, 5.4, 5.5, 5.6, 5.8, 5.9, 5.10_
  - _Abhängig von: 19.1_

- [x] 19.5 Domain-Regeln und Rechtematrix A20 bis A23 [Backend]
  - `Vergaberegeln` (Eskalationsschutz, Satz der Rollen, letzter Inhaber, Rollen ausserhalb der vier), `Benutzerstatus` und
    Statusautomat, `Aktion` A20 bis A23 mit Zeilen der Matrix, `RechteUebersicht`; `RechtematrixSpecTest` liest die Tabelle aus
    Spec 06; Absatz unter der Tabelle in Spec 01 requirements.md 2.6; Changeset `public.mandant.verwaltung_rollen`.
  - _Anforderungen: 3.16, 4.1, 4.2, 4.3, 4.4, 4.6, 4.7, 4.10, 4.12, 9.6_
  - _Abhängig von: Spec 01: 1.4_

- [x] 19.6 Protokoll, Vorgänge und Persistenz [Backend]
  - Aktionen `BENUTZER_*`, `ROLLE_ZUWEISEN` und Check-Constraints (neue Changesets), `anlass` `ANLAGE` und `UEBERNAHME`,
    Absicht und Abschluss mit `vorgangId`, Vorgangssperre (`verwaltung_vorgang`), `benutzer_status`, `verwaltung_antrag`,
    Raten aus dem Protokoll (`archiv.verwaltung.grenzen.*`), `VerwaltungProtokollTest` (kein Klartext), `KeinLoeschpfadTest`
    erweitert; Code `ZU_VIELE_ANFRAGEN` mit `grund = VERWALTUNG`.
  - Nachweis 24.11.2026: Die seit 19.7/19.8 und 20.2 ergänzten Endpunkte, Grund-Eingaben, Verzeichniszeilen und
    Einstellungsgrenzen sind umgesetzt. `benutzer-verwalten.feature` belegt `@req-4.7`, `6.1`–`6.4` und `6.6`;
    die ergänzenden Transaktions-, Grenz-, Übernahme- und Append-only-Tests stehen im Umsetzungsvermerk in `design.md`.
  - ERGEBNIS: Vorgangsklärung in PR #1360.
  - _Anforderungen: 4.7, 6.1, 6.2, 6.3, 6.4, 6.6, 6.8_
  - _Abhängig von: 19.5, Spec 01: 5.1_

- [x] 19.7 REST Benutzer lesen, anlegen und einladen [Backend]
  - Namenssperre nach Mandantenabbau (Entscheid Fabian 21.11.2026, Weg A; Req 3.4, design.md «Mandantenabbau»): Tabelle `benutzername_sperre` im Schema `public`
    (Changeset aus dem public-Bereich, Nummer gegen `origin/main` prüfen), HMAC-Hash mit Salz `archiv.verwaltung.namenssperre-salz`, Eintrag in der Anlage-Transaktion,
    Bestandsnamen per Changeset; Szenario: Name nach vollständigem Mandantenabbau bleibt gesperrt (409 `BENUTZER_EXISTIERT`). Spec 03, 8.3 nennt die Ausnahme.
  - `GET /rollen`, `GET /benutzer`, `GET /benutzer/{id}`, `POST /benutzer` (Formregeln, Höchstzahl, `BENUTZER_EXISTIERT`,
    Namenssperre über das Verzeichnis, Kompensation), `POST /benutzer/{id}/einladung`; Sicherheits-Header und
    `Cache-Control: no-store`, nur `application/json`; `EndpunktWaechterTest` erweitert.
  - Codes `BENUTZER_EXISTIERT` und `STATUS_KONFLIKT` für die Höchstzahl.
  - Step-up verweigert geschützte Aktionen bis zur Implementierung in 19.10; Antragsentscheidung und Alarm folgen in 19.11
    bzw. 19.13.
  - _Anforderungen: 3.1, 3.2, 3.4, 3.5, 3.6, 3.7, 4.8, 5.7, 5.9, 7.5, 7.6, 7.7, 7.8_
  - _Abhängig von: 19.4, 19.6_

- [x] 19.8 REST Status, Zugang und E-Mail [Backend]
  - `sperren`, `entsperren` (inkl. Sperre durch Fehlversuche), `deaktivieren` (Zeile `AUSTRITT`), `reaktivieren`,
    `zugang-zuruecksetzen` (TOTP entfernen), `PATCH` für E-Mail mit `VERIFY_EMAIL` und Mitteilung an die alte Adresse,
    `DELETE …/google-verknuepfung` (WO O.8), `If-Match` und `ETag` des Benutzers.
  - Text der Mitteilung an die alte Adresse aus `deploy/infomaniak/keycloak/README.md` (Aufgabe 20.8) übernehmen, als
    Ressource des Archivs ablegen und mit einem Test sichern (keine Namen Dritter, Req 7.8; Abhängigkeit von 20.8).
  - Selbstaktionen (sperren, deaktivieren, löschen, Zugang zurücksetzen auf sich selbst) prüft
    `Vergaberegeln.pruefeSelbstzugriff` (403 `ESKALATION_VERBOTEN`, Req 4.6); HTTP-Nachweis je Rolle und Zeile A20 bis A23
    mit `VERWEIGERT` über `Berechtigung` kommt mit 19.7 bis 19.9 (Req 4.2).
  - _Anforderungen: 3.8, 3.9, 3.10, 3.13, 3.14, 3.15, 3.17, 3.18_
  - _Abhängig von: 19.7_

- [x] 19.9 Token-Widerruf [Backend]
  - Tabelle `token_widerruf`, `ZugangFilter` lehnt Tokens mit `iat` vor `ab` ab (Zwischenspeicher höchstens 5 s), Aufräumen im
    Worker, Setzen nach Sperren, Deaktivieren, Löschen, Zugang zurücksetzen, Google lösen und Rollenwechsel; Szenarien: Sperre
    wirkt nach höchstens 5 Sekunden; Rollenwechsel wirkt nach Erneuerung.
  - Nachweis 24.11.2026: `@req-4.9` prüft ein vor der Sperre benutztes Token nach erfolgreicher Sperre und ein altes Token
    nach Rollenwechsel; ein erneuertes Token trägt `treuhaender` und wird angenommen. `JdbcTokenWiderrufTest` prüft den Cacheablauf,
    `VerwaltungCacheHttpTest` die Sperre auch bei unklarer Teilwirkung für Deaktivierung, Google-Lösen und Zugangsrücksetzung.
    Löschung und Persistenz sind in den `@req-3.11`-Szenarien und `BenutzerVerwaltungSchritte` nachgewiesen.
  - Eine frühere einzelne Beobachtung `200` statt `401` aus PR #502 blieb im ursprünglichen Szenario nicht reproduzierbar.
    Beim ergänzten Sperrtest entstand zunächst ebenfalls `200`, weil dessen direkt angelegter Keycloak-Benutzer im Stub des
    Anwendungsfalls fehlte und die Sperre mit 404 endete. Der Test verwendet nun denselben Keycloak-Adapter wie die API und
    prüft zuerst die erfolgreiche Sperre; danach wird das alte Token mit 401 abgewiesen.
  - _Anforderungen: 4.9_
  - _Abhängig von: 19.8_

- [x] 19.10 Step-up [Backend]
  - `StepUp` mit `auth_time`, Code `STEP_UP_NOETIG` mit `WWW-Authenticate`, Liste der Aktionen nach design.md, Konfiguration
    `archiv.verwaltung.step-up-gueltigkeit`, API-Tokens und Webseiten-Schlüssel scheitern an der Verwaltung mit 403; Test
    gegen echtes Keycloak (`prompt=login` verlangt Passwort und TOTP). Unit- und Cucumber-Tests prüfen Ablauf, Claim-Grenzen,
    Antwortheader sowie Benutzer-, API-Token- und Webseiten-Zugänge.
  - _Anforderungen: 7.2, 7.3, 7.9_
  - _Abhängig von: 19.2, 19.7_

- [x] 19.11 REST Rolle, Rechte-Übersicht und Anträge [Backend]
  - `PUT /benutzer/{id}/rolle`, `GET /benutzer/{id}/rechte`, Anträge (Vier-Augen: `inhaber` vergeben und Löschen, ab zwei aktiven
    Inhabern; Verfall nach 72 Stunden), Alarm-Hook für `inhaber`, Abweisung des Rollenkonflikts, Hinweis auf API-Tokens in der
    Antwort; Codes `ESKALATION_VERBOTEN`, `LETZTER_INHABER`.
  - _Anforderungen: 3.18, 4.2, 4.5, 4.6, 4.7, 4.11, 4.12, 4.13_
  - _Abhängig von: 19.8, 19.10_

- [x] 19.12 Löschen nach Frist [Backend]
  - `GET /benutzer/{id}/loeschvorschau`, `POST /benutzer/{id}/loeschen` (Frist, Begründung, Step-up, nicht der Akteur, nicht der
    letzte Inhaber, Vier-Augen), Wirkung in Keycloak, Namenssperre bleibt, Protokoll und Verzeichnis unverändert; `KeinLoeschpfadTest`.
  - _Anforderungen: 3.11, 3.12_
  - _Abhängig von: 19.11_

- [x] 19.13 Abgleich, Alarme und Raten [Backend]
  - `Abgleich` (täglich im Worker, beim Start; Codes der Abweichungen), `BENUTZER_ABWEICHUNG`, Alarm-Mails (Muster
    `docs/alarme.md`: Vergabe `inhaber`, Häufung, Verweigerungen, Abweichung, Fehler des Dienstkontos), Tabelle der Alarme in
    `docs/alarme.md` ergänzt.
  - _Anforderungen: 6.5, 6.7, 7.6_
  - _Abhängig von: 19.6, 19.11_

## Welle 20 — Einstellungen und Oberfläche
- [x] 20.1 Einstellungskatalog und Abbild [Backend]
  - `Einstellungskatalog` (Domain), Abschnitt `einstellungen` im Abbild und in `konfiguration.schema.json` (Test
    `EinstellungskatalogSchemaTest`), Prüfung in `Konfiguration.pruefen`, Standardwerte, `EinstellungsInventarTest`,
    `EinstellungskatalogTest` (nur Klasse (a)), Konfigurationsdatei und Export mit dem erweiterten Abschnitt.
  - _Anforderungen: 1.1, 1.2, 1.3, 1.4, 1.6, 2.3, 2.4_
  - Teilweise: 1.4 nur als Katalogfunktion (Verdrahtung in 20.4); 2.3/2.4 in 20.1 über Datei und Domäne, `befunde[]` und
    Anfragekörper höchstens 16 KiB (HTTP 413) in 20.2.
  - _Abhängig von: Spec 05: 17.7_

- [x] 20.2 REST Einstellungen [Backend]
  - `GET` mit Katalog und Block `betrieb`, `PATCH` als Merge Patch mit `If-Match`, `bestaetigt`, Step-up, Vorschau und
    `Auswirkung`, Zurücksetzen (Gruppe, Version), Datei und Kommando mit Bestätigung; Rechte je Gruppe (A20, A19, A11); Code
    `BESTAETIGUNG_NOETIG`.
  - _Anforderungen: 1.8, 2.1, 2.2, 2.3, 2.4, 2.5, 2.6, 2.7, 2.8, 2.9, 2.10, 2.11, 2.14_
  - _Abhängig von: 20.1, 19.10_

- [x] 20.3 Einstellungen der Wissensbasis in die Mechanik [Backend]
  - Nach dem Entscheid in 19.1: `/wissensbasis/einstellungen` (A19) über denselben Weg; falls die Tabelle `wissens_einstellung`
    schon Werte trägt, Migration mit Quelle `MIGRATION`; sonst Wegfall der Tabelle in einem späteren Changeset.
  - _Anforderungen: 2.13_
  - _Abhängig von: 20.2, Spec 04: 13.6_

- [x] 20.4 Dienste lesen die Werte der Konfiguration, Migration [Backend]
  - Branding, Aufbewahrung der Chat-Fragen (intern und öffentlich) und die Budgets lesen über `MandantEinstellungen`; die
    Eigenschaften bleiben Standard; Migration der heute wirksamen Werte (Version, Quelle `MIGRATION`); «wirksam ab» wie im
    Katalog.
  - _Anforderungen: 1.4, 1.5, 2.12_
  - _Abhängig von: 20.2_
  - Nachweis: `KonfigurationMigrationTest` (zwei Mandanten und Rollback), `ChatAufbewahrungMandantTest`,
    `MandantEinstellungenResourceTest` und Cucumber-Szenario zum öffentlichen Branding (`@req-1.4`, `@req-2.12`).

- [x] 20.5 Oberfläche Einstellungen [Frontend]
  - Seite `/verwaltung/einstellungen`: Gruppen, Grenzen, Standard, Vorschau, Dialog bei riskanten Werten, Verlauf mit Vergleich,
    Fehlermatrix, 375 px, WCAG 2.1 AA, Texte in `texte.de-CH.ts`.
  - _Anforderungen: 8.1, 8.2, 8.3, 8.4, 8.5, 8.7_
  - _Abhängig von: 20.2_
  - Nachweis: `einstellungen-pwa.feature` (Vorschau, Bestätigung, Step-up und axe bei 375/1280 px hell/dunkel)
    sowie Angular-Tests für Rücksetzung, Versionen, Fehler und OIDC-Fortsetzung. Der manuelle Handy-Nachweis bleibt 21.6.

- [x] 20.6 Oberfläche Benutzer lesen [Frontend]
  - Seiten `/verwaltung/benutzer` und `/verwaltung/benutzer/:id`: Liste, Karten, Status, Rechte-Übersicht, Anträge, Hinweis auf API-Tokens;
    Menüpunkte nach Recht, Seite «Nicht gefunden» ohne Recht.
  - _Anforderungen: 8.1, 8.2, 8.3, 8.7_
  - _Abhängig von: 19.7, 19.11_
  - Automatisierte Nachweise für Benutzerliste, Detail und Rechte-Übersicht liegen vor; die Einstellungsseiten sind mit
    20.5 umgesetzt. Nachtrag 26.11.2026: Die Rechte-Übersicht ist je Gruppe als responsive Tabelle mit den Spalten
    «Recht», «Ergebnis» und «Hinweis» umgesetzt und automatisiert geprüft. Rest bei 21.6 [Fabian]: manueller
    Handy-Nachweis zu 8.2. Die Checkbox bleibt bis zu dieser Abnahme offen.
  - Nachweis Benutzerseite: `benutzer-lesen-pwa.feature` (`@req-8.1`, `@req-8.2`, `@req-8.3`, `@req-8.7`),
    einschliesslich axe, Tastatur, 375/1280 px hell/dunkel und Zugriff ohne A21 (#505); Angular-Tests für Fehler,
    Rechte und Blättern sowie Gestaltungsnachbesserung und Bilder (#514). Der Nachtrag ergänzt einen spezifischen
    Tabellen-Nachweis für 8.7 bei 375/1280 px hell/dunkel. #531 ergänzt Browser-Nachweise für die
    inzwischen eingebundenen Benutzeraktionen; die synthetischen REST-Antworten ersetzen keine manuelle Abnahme.

- [x] 20.7 Oberfläche Benutzer: Aktionen und Dialoge [Frontend]
  - Einladen, sperren, entsperren, deaktivieren, reaktivieren, Zugang zurücksetzen, Rolle ändern, E-Mail ändern, löschen (mit
    Eingabe des Benutzernamens und Vorschau), Google lösen; Step-up mit genau einer Wiederholung; Fehlermatrix; keine
    Passwörter oder Links in der Oberfläche; keine Offline-Warteschlange.
  - _Anforderungen: 8.4, 8.5, 8.6_
  - _Abhängig von: 19.12, 20.6_
  - Nachtrag 26.11.2026: `benutzer-loeschen.spec.ts` prüft `409 STATUS_KONFLIKT` beim Löschen als eigene Fehlermeldung
    ohne Erfolgsmeldung; die bestehende Fehlerübersetzung deckt den Fall ab.

- [x] 20.8 E-Mail-Texte und Theme von Keycloak [Infra]
  - Deutsche Texte der Einladung (Einmal-Link, Gültigkeit, Hinweis, was zu tun ist) und der Mitteilung an die alte Adresse, Theme
    `urinet-archiv` (Logo-Textmarke, Farben wie `vhf-gsk`-Muster aus Spec 03, 2.3); keine Namen Dritter in Betreffzeilen.
  - _Anforderungen: 7.4, 7.8, 8.6_
  - _Abhängig von: 19.2_
  - Einladung und Theme mit importiertem Realm, Wegwerf-Keycloak und Mailpit geprüft. Die Mitteilung an die bisherige
    Adresse ist als Text in der Keycloak-Betriebsdokumentation vorbereitet; der Versand durch das Archiv folgt mit 19.8.
    Umstellung eines bestehenden Realms und Prüfung mit echtem Postfach bleiben Betriebsnachweise.

## Welle 21 — Admin-Kommando, Migration, Tests und Abnahme
- [x] 21.1 Admin-Kommando [Backend]
  - `archiv mandant anlegen … --rollen`, `archiv mandant inhaber-einladen`, `archiv benutzer abgleichen [--pruefen]`,
    `archiv mandant benutzer-sperren <code>` für den Mandantenabbau (Exit-Codes, `--json`), Protokoll `betreiber:<name>`;
    README-Abschnitt «Admin-Kommandos auf der VPS» ergänzt.
  - _Anforderungen: 4.4, 9.1, 9.2, 9.8_
  - _Abhängig von: 19.7, 19.13_

- [x] 21.2 Migration der heutigen Benutzer [Fabian]
  - Lauf `archiv benutzer abgleichen urinet --pruefen`, dann ohne `--pruefen` auf Stufe A; Abweichungen klären (Rollen, `mandant`,
    TOTP); `fabian` bleibt Inhaber; Anmeldungen vor und nach dem Lauf prüfen; Ergebnis in `docs/abnahme/verwaltung.md`.
  - Vorbereitung: `docs/benutzer-migration-entwurf.md` und `tools/benutzer-migration-entwurf.py` sind ein Entwurf;
    bei bestehenden Inhabern ist `ROLLE_OHNE_VORGANG` vor 21.2a zu erwarten. Ausführung, Freigabe und Abnahme bleiben bei Fabian.
  - Ergänzende Vorbereitung: synthetischer Offline-Migrationsplan mit Konfliktprüfung, `docs/betrieb/benutzer-migration.md`;
    kein Keycloak-Abgleich und kein Betriebsnachweis.
  - _Anforderungen: 9.4_
  - _Abhängig von: 21.1, 21.2a, 19.3_

- [x] 21.2a Betreibervorgang für bestehende Inhaber [Backend]
  - Einmaliger protokollierter Betreibervorgang `ROLLE_ZUWEISEN` mit Anlass `UEBERNAHME` für bestehende
    Inhaber ohne Rollenvorgang; Keycloak nur lesen, Trockenlauf standardmässig, idempotent und mandantengebunden.
    Abgleich-Regel 6.5/9.4 bleibt streng (Entscheid Fabian 24.11.2026).
  - Nachweis: `inhaber-uebernahme.feature` (`@req-6.3`, `@req-6.5`, `@req-9.4`), `VerwaltungVorgangTest`
    und `BestehendenInhaberKommandoTest`; der Betriebsnachweis der Migration bleibt bei 21.2.
  - _Anforderungen: 6.3, 6.5, 9.4_
  - _Abhängig von: 21.1_

- [x] 21.3 Isolations- und Eskalationstests [QA]
  - `VerwaltungIsolationIT` (zwei Mandanten, vier Rollen, alle Endpunkte), `EskalationTest` (Matrix), `LetzterInhaberTest` mit
    gleichzeitigen Aufrufen, `RollenGrenzeTest`, Rechtematrix-Test; Beispiel-Mandant ohne Bezug zu `urinet`.
  - _Anforderungen: 4.2, 4.3, 4.6, 4.7, 4.8, 4.10, 9.5, 9.6_
  - _Abhängig von: 19.12, 19.13_

- [x] 21.4 Sicherheits- und Ausfalltests [QA]
  - Ausfall von Keycloak (kein Hängen, keine Wiederholung, Schutzschalter), Step-up, Raten, Header und Medientyp,
    Protokoll ohne Klartext, Einladung bis zum Link mit Mailpit, Konsistenz nach Abbruch zwischen Absicht und Abschluss.
  - _Anforderungen: 5.5, 5.6, 5.7, 5.8, 6.2, 6.4, 6.6, 7.2, 7.5, 7.7, 7.8, 9.5_
  - _Abhängig von: 19.13, 20.7_

- [x] 21.5 Dokumentation [Backend]
  - `docs/anleitung-verwaltung.md` (vom Entwurf zur gültigen Anleitung), Abschnitt «Geheimnisse rotieren» in `docs/` (Rotation je
    Geheimnis der Klasse (c), Dienstkonto), README «Benutzer in Keycloak anlegen» als Notweg, `docs/alarme.md`, Notfallunterlagen.
  - _Anforderungen: 1.7, 9.3_
  - _Abhängig von: 20.7, 21.1_
  - Nachweis 24.11.2026: Normalweg und Notweg sind in README und Anleitung gegen den Stand auf `main` geprüft; die
    Alarmhinweise und Rotationswege stehen in `docs/alarme.md` und `docs/geheimnisse-rotieren.md`. Die Notfallunterlagen
    enthalten nur Platzhalter für die geschützte Verwahrung. Ausführung und Betriebsbestätigung der Rotation bleiben 19.3/21.6.
  - Nachtrag 26.11.2026: `anleitung-verwaltung.md`, `geheimnisse-rotieren.md` und `notfall/notfallunterlagen.md` unterscheiden nun den auf Stufe A belegten Erstaufbau der drei Secrets vom weiterhin offenen Rotations- und Offline-Verwahrungsnachweis. Passkey-Realm und Ereignis-Probe sind als eingerichtet/belegt verlinkt; Zugangsdaten und Betriebsadressen stehen nicht im Repo.

- [ ] 21.6 Abnahme Verwaltung [Fabian]
  - `docs/abnahme/verwaltung.md` nur mit Nummern und Ergebnissen: Szenarien und Tests grün; manuell: Einladung mit echtem
    Postfach, TOTP-Einrichtung, Sperren beendet die Sitzung nach höchstens 5 Sekunden, Rolle ändern, Löschen nach Frist, Step-up,
    Messung des Speichers auf Stufe A, Rotationsprobe des Dienstkonto-Geheimnisses, 375 px am Handy, Lösen der
    Google-Verknüpfung (WO O.8).
  - _Anforderungen: 5.10, 8.2, 9.4, 9.7_
  - _Abhängig von: 21.2, 21.3, 21.4, 21.5_

## Welle 24 — Passkey als Anmeldeweg (Entscheid Fabian 21.11.2026, Requirement 10)
- [x] 24.1 Spike und Realm-Flow Passkey [Infra] [Backend]
  - Spike gegen Keycloak 26.8.2: Flow mit Passkey und Rückfall `browser-totp-pflicht`, `auth_time` bei Passkey, Einrichtung in der
    Kontoverwaltung, Direct Grant unverändert; Ergebnis in design.md «Passkey» (Marker `[offen: …]` auflösen). Realm-Export mit
    Platzhalter für die Relying-Party-ID; Realm-Tests mit virtuellem Authenticator (Einrichten, Anmelden, Step-up, Entfernen).
  - _Anforderungen: 10.1, 10.2, 10.3, 10.4, 10.8, 10.9, 10.10, 10.11_
  - _Abhängig von: 19.2, 19.10_
- [x] 24.2 Admin: Passkeys zurücksetzen und Anzeige [Backend] [Frontend]
  - Adapter liest die Zahl der Passkeys und löscht sie (nur Typ `webauthn-passwordless`); «Zugang zurücksetzen» mit Option «Passkeys»;
    Anzeige «Passkey eingerichtet: ja/nein, Anzahl» und Filter; Protokoll ohne Gerätedaten; Szenarien und Tests.
  - Req 10.7: Die Keycloak-Ereignisse `UPDATE_CREDENTIAL` und `REMOVE_CREDENTIAL` für Einrichten und Entfernen in der
    Kontoverwaltung sind aktiviert (Entscheid Fabian 25.11.2026) und auf Stufe A belegt (siehe 24.3, Nachweis Ereignis-Probe).
  - _Anforderungen: 10.5, 10.6, 10.7_
  - _Abhängig von: 24.1, 19.8, 20.7_
- [x] 24.3 Anleitung und Inbetriebnahme [Fabian]
  - Anleitung (Spec 07, `frontend/public/anleitung/`) um «Mit Passkey anmelden» ergänzen; auf Stufe A Realm einmalig aktualisieren, Relying-Party-ID
    setzen und mit iPhone und Mac prüfen; Hinweis zum Domainwechsel.
  - _Anforderungen: 10.1, 10.2, 10.8_
  - _Abhängig von: 24.1, 24.2_
  - Vorbereitung 25.11.2026 (bleibt offen, [Fabian]): Die Vorlage `deploy/infomaniak/keycloak/passkey-einrichten-vorlage.sh` und die
    kopierbare Betriebsanleitung liegen vor (design.md, «Umsetzung (Aufgabe 24.3 Vorlage, 25.11.2026)»); Ausführung auf Stufe A,
    Related Origins und Gerätetest stehen aus. Req 10.7 (Entscheid Fabian 25.11.2026): Die Ereignisse werden aktiviert, der
    Standardaufruf der Vorlage auf der VPS enthält `--ereignisse` (nur Vermerk, Requirements unverändert).
  - Nachweis 25.11.2026 (Fabian): Realm auf Stufe A eingerichtet; Rückfall, Related Origins, Passkey einrichten/anmelden/Step-up/entfernen
    (iPhone und Mac), «Passkeys löschen» und TOTP-Pflicht bei Passwortanmeldung bestätigt (design.md, «Umsetzung (Aufgabe 24.3
    Inbetriebnahme, 25.11.2026)»). Ereignisprotokoll-Probe `UPDATE_CREDENTIAL`/`REMOVE_CREDENTIAL`: später belegt (Nachweis Ereignis-Probe unten).
  - Abgenommen von Fabian am 25.11.2026; Ereignisprotokoll-Probe (UPDATE_CREDENTIAL/REMOVE_CREDENTIAL) danach belegt (siehe unten).
  - Hilfsskript Ereignis-Probe 25.11.2026: `deploy/infomaniak/keycloak/ereignisse-auflisten-vorlage.sh` listet `UPDATE_CREDENTIAL`
    und `REMOVE_CREDENTIAL` ohne Admin-Konsole (design.md, «Umsetzung (Aufgabe 24.3 Ereignis-Probe, 25.11.2026)»). Abnahme von 24.3 erfolgt;
    Aufgabe bleibt abgehakt.
  - Nachweis Ereignis-Probe 25.11.2026 (Fabian, VPS, Stufe A): `ereignisse-auflisten-vorlage.sh --typ UPDATE_CREDENTIAL --typ REMOVE_CREDENTIAL`, Exit 0; `UPDATE_CREDENTIAL` 3,
    `REMOVE_CREDENTIAL` 1 (Client `account-console`, eine Benutzerkennung). Req 10.7 auf Stufe A belegt (design.md, «Umsetzung (Aufgabe 24.3 Ereignis-Probe, 25.11.2026)»).
- [x] 24.4 Einstieg zur Kontoverwaltung (Passkey) [Frontend]
  - Die Kopfzeile zeigt jedem angemeldeten Benutzer «Passkey einrichten» (Schlüssel-Symbol, daneben «Hilfe»); der Link öffnet die
    Kontoverwaltung des Realms (`<Aussteller>/account`, Aussteller aus der OIDC-Konfiguration der App) in einem neuen Tab
    (`target="_blank" rel="noopener noreferrer"`). Die WebAuthn-Registrierung selbst bleibt in Keycloak. Anleitung
    («Mit Passkey anmelden», «Erste Schritte») und Inbetriebnahme-Checkliste nachgezogen.
  - Nachweis 25.11.2026: Komponententests (`app.spec.ts`, `kontoverwaltung.spec.ts`), Szenario `@req-10.1` in
    `passkey-einstieg-pwa.feature` (Browser: Knopf sichtbar, öffnet die Kontoverwaltung in neuem Tab, Seite bleibt, axe), `npm run pruefe:gestaltung`.
  - _Anforderungen: 10.1_
  - _Abhängig von: 24.1_
  - Nachtrag 28.11.2026 (Aufgabe 26.4): Der Einstieg liegt jetzt auf «Mein Konto» («Passkeys verwalten»), nicht mehr in der
    Kopfzeile; `passkey-einstieg-pwa.feature` prüft ihn dort.

## Welle 26 — Mein Konto (Entscheid Fabian 28.11.2026, Requirement 11)
- [x] 26.1 Seite «Mein Konto» und aufgeräumte Kopfzeile [Frontend]
  - Benutzerelement als Link, Abschnitte Angaben zur Person, Darstellung, Hilfe und Einführung, Abmelden;
    Browser-Szenarien `@req-11.x` mit axe bei 375 und 1280 px, hell und dunkel; bestehende Szenarien der Kopfzeile anpassen.
  - Nachweis 28.11.2026: `konto-seite.spec.ts`, `abmeldung.spec.ts`, `app.spec.ts`; `features/verwaltung/mein-konto-pwa.feature`
    (design.md, «Umsetzung (Aufgabe 26.1, 28.11.2026)»).
  - _Anforderungen: 11.1–11.3, 11.6, 11.7, 11.10–11.12_
- [x] 26.2 Anmeldung und Sicherheit [Frontend] [Backend] [Infra]
  - Pfade der Kontoverwaltung gegen ein Wegwerf-Keycloak prüfen, Einschränkungen im Realm-Export, Nachweis nach 11.5.
  - Nachweis 28.11.2026: Pfade geprüft und Einstiege umgesetzt (11.4, Szenario `@req-11.4`); Vor- und Nachname nur noch für
    `admin` änderbar, `idp_link` nicht aktiv, Lösen einer Google-Verknüpfung erlaubt und protokolliert (Entscheid Fabian
    28.11.2026, 11.5 und Spec 01, 2.27 angepasst), Einmalcode-Pflicht nach dem Entfernen belegt (`RealmExportKeycloakTest`,
    `kontoverwaltung-pwa.feature` mit `@req-11.5`). Offen nur der Betrieb: Lauf von `konto-einschraenken-vorlage.sh` auf
    Stufe A ([Fabian], README «Kontoverwaltung einschränken»); design.md, «Umsetzung (Aufgabe 26.2, 28.11.2026)».
  - _Anforderungen: 11.4, 11.5_
  - _Abhängig von: 26.1_
- [x] 26.3 Dieses Gerät [Frontend]
  - Nachweis 28.11.2026: `konto-seite.spec.ts`, `einfuehrung-vermerk.spec.ts`; Szenarien `@req-11.8`, `@req-11.9` in
    `mein-konto-pwa.feature` (design.md, «Umsetzung (Aufgabe 26.3, 28.11.2026)»).
  - _Anforderungen: 11.8, 11.9_
  - _Abhängig von: 26.1_
- [x] 26.4 Folgeänderungen und Anleitung [Frontend]
  - Tabelle «Folgeänderungen» in design.md abarbeiten.
  - Nachweis 28.11.2026: design.md, «Umsetzung (Aufgabe 26.4, 28.11.2026)»; Anleitung `erste-schritte-konto.md`,
    `anleitung-abschnitte.spec.ts`, angepasste Szenarien der Kopfzeile.
  - _Anforderungen: 11.1, 11.2_
  - _Abhängig von: 26.1–26.3_
- [ ] 26.5 Abnahme auf iPhone und Mac [QA] [Fabian]
  - _Anforderungen: 11.4, 11.12_
  - _Abhängig von: 26.4_

## Welle 27 — Betreiberklärung unklarer Verwaltungsvorgänge (Entscheid Fabian 14.12.2026)
- [x] 27.1 Vorgang prüfen und sicher klären [Backend] [Docs]
  - Betreiberkommando mit lesender Keycloak-Zielprüfung, atomarer append-only Protokollierung und Freigabe, Alarmhinweis,
    Anleitung, Spec-Kriterium und Tests.
  - ERGEBNIS: Umsetzung und Nachweise in PR #1364; siehe dortige CI-Prüfung.
  - _Anforderungen: 6.10_

## Welle 28 — Zugang gesperrter Konten zurücksetzen (Entscheid Fabian 27.12.2026)
- [x] 28.1 «Zugang zurücksetzen» auch bei `GESPERRT` [Backend] [Frontend]
  - Sperre erst mit dem erfolgreichen Abschluss aufheben, bei jedem Fehler deaktiviert und `GESPERRT` lassen, frühere Sperre im
    Protokoll zeigen, Knopf und Hinweis im Dialog, `If-Match` gegen das Aufheben einer inzwischen gesetzten Sperre.
  - Nachweis: design.md, «Umsetzung (Aufgabe 28.1, 27.12.2026)».
  - _Anforderungen: 3.13, 3.16, 3.19_

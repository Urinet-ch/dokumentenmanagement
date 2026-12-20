# Implementation Plan — 04 Wissensbasis

Voraussetzungen: Gate Phase 2 (Entscheid 09.11.2026: Spec 04 nach Spec 02), Gate Phase 3 (Spec 04 nach Spec 03,
entschieden von Fabian am 09.11.2026), Spec 04 und ADR-013 auf `main` gemergt. Das Feld `dokument.titel` gibt es in Spec 01 bereits
(Requirement 7.2); seine Präzisierungen im eigenen PR sind keine Voraussetzung. Weil Spec 03 vorher umgesetzt ist, sind
auch die Teile für den Mandanten `vhf-gsk` (Seed-Felder nach 13.2, Freigabe durch die Geschäftsstelle nach 13.5,
Szenarien mit `geschaeftsstelle`) mit Spec 03, Aufgabe 10.2 erfüllt. Wellen, Rollen und Gates wie in `docs/umsetzungsplan.md`; Arbeitsweise (ein Branch und PR je Aufgabe)
nach `CLAUDE.md`, Branch `feature/04-<aufgabe>-<stichwort>`. Die Wellen 13–16 folgen auf die Nummern von Spec 03. Steht ein
Wert noch auf «[offen: …]», wird er nicht geraten; die Aufgabe wartet auf den Entscheid (Aufgabe 13.1; bei 15.5 auf die Spec zur Löschfunktion – 14.4 setzt 15.5 bis dahin nur mit der Kennzeichnung «Quelle prüfen» um). Abhängigkeiten zu anderen Specs stehen als `Spec 0n: <Aufgabe>`.
Jede Aufgabe liefert für ihre Anforderungen Cucumber-Szenarien mit `@req-<x.y>` unter `features/wissen/` (ausser bei
Nachweis-Vermerk) und erfüllt die Definition of Done aus `tech.md`.

## Welle 13 — Grundlagen der Wissensbasis (Voraussetzung: Gate Phase 2 und Gate Phase 3)

- [ ] 13.1 Entscheide und Folgeänderungen [Fabian]
  - Alle zwölf Entscheide vom 09.11.2026 eingetragen (entschieden von Fabian am 09.11.2026; design.md, Open Points)
  - Offen bleibt nur der Umgang mit Seitenversionen gelöschter Dokumente (revDSG), Entscheid in der Spec zur Löschfunktion (Requirement 15.5)
  - ADR-013 per Merge freigeben; die Folgeänderungen nach design.md, Abschnitt «Folgeänderungen in anderen Dokumenten» (Spec 01/02/03, `product.md`, `structure.md`, `tech.md`, `umsetzungsplan.md`, `docs/adr/README.md`, Nachträge zu ADR-006, ADR-009 und ADR-011) nach dem Merge von PR #15 als eigenen PR veranlassen (PR #16 ist gemergt); darin auch die neuen Fehlercodes in die abschliessende Code-Liste von Spec 01
  - _Anforderungen: 2.3, 5.7, 12.1, 13.4, 13.6, 18.1_

- [x] 13.2 Dokumentart Wissensquelle [Backend]
  - Seed-Teil `seed/_alle/dokumentarten-wissen.json` nach design.md, beim Anlegen jedes Mandanten eingelesen, nur anlegen, wenn der Code fehlt; für `vhf-gsk` mit `zugriff` und `veroeffentlicht` (Spec 03, Aufgabe 10.2); `KonfigurationWissensquelleSeedTest`; `DokumentartSeedTest` aus Spec 01 unverändert
  - Art nicht in der Artenliste des KI-Vorschlags (Test: Prompt aus Spec 01 unverändert); Szenarien: Art im Eingangskorb von Hand gewählt, Upload bis `ARCHIVIERT` ohne Sperre, Datei im Manifest, Titel aus `dokument.titel`, Jahresexport ohne Wissensquelle
  - Satz zu GeBüV in der Verfahrensbeschreibung (Nachweis Dokument, zusammen mit der Folgeänderung zu Spec 01, 16.6)
  - Spec 05 ergänzt: Die Ergänzung für `vhf-gsk` (`zugriff`, `veroeffentlicht`) kommt aus der Konfiguration von `vhf-gsk`, nicht aus dem Seed-Teil; `WISSENSQUELLE` trägt fest `ki_vorschlag = nein` (Spec 05, Req 2.6; Aufgabe 17.3)
  - Erledigt (PR #297): Seed-Teil, Art in `seed/vhf-gsk/dokumentarten.json` mit `zugriff` und `veroeffentlicht`, Prüfung der festen Eigenschaften beim Anlegen, Changeset `044-wissensquelle-bestand` für bestehende Mandanten, Archivierung ohne Sperre, Manifest, Jahresexport ohne Wissensquelle, Verfahrensbeschreibung (Req 1.1–1.3, 1.5, 1.6; design.md, «Umsetzung 13.2»). Nachprüfung 20.11.2026: Ingest und Freigabe sind gemergt. Req 1.4 (Quelle bleibt unverändert) ist für alle drei Wege belegt: Lint (PR #376, `lint.feature`, vergleicht Dokumentmetadaten, Volltext, Dateizeilen sowie S3-Versionen und Bytes von Original, Arbeitsfassung und PDF/A), Ingest (`ingest.feature`, «Alle vier Ingest-Teilaufträge erstellen einen Entwurf», vergleicht Dokumentzeile und Dateizeilen vorher/nachher; PERSONAL-Fall: Hinweis und Version) und Freigabe (`quelldokumente.feature`, «Die Freigabe einer Seitenänderung verändert das Quelldokument nicht», vergleicht Dokumentzeile und Dateizeilen). Die Szenarien von Ingest und Freigabe prüfen die Datenbankzeilen (inkl. S3-Schlüssel und Versionskennungen), nicht die Bytes in S3.
  - _Anforderungen: 1.1–1.6_
  - _Abhängig von: Spec 01: Feld `dokument.titel` (vorhanden, Requirement 7.2)_

- [x] 13.3 Fachbereich `wissen` und Datenmodell [Backend]
  - Paket `wissen` mit `domain`, `application`, `adapter`; ArchUnit-Regeln wie ADR-011 (kein Zugriff auf `public` ausser `auftrag`)
  - Liquibase-Changesets (`db/mandant`) für alle Tabellen aus design.md; Trigger INSERT-only auf `wissensseite_version` und `wissens_log`, `archiv_app` dort nur `INSERT`/`SELECT`
  - Manifest um Zeilen von `wissensseite_version` und `wissens_log` erweitern; lokaler Restore-Rundlauf vergleicht Anzahl Seiten und Versionen
  - Logs nur mit IDs (Test über Log-Ausgabe)
  - Erledigt (PR #295, #357, #397): Paket, Changeset `043-wissen-datenmodell`, Rechte und INSERT-only, Manifest sowie lokaler Datenbank-Restore mit je zwei synthetischen Seiten und drei Versionen pro Mandant vor und nach dem Restore. `public` nur über `auftrag` prüft die allgemeine ArchUnit-Regel `publicNurUeberAuftrag`. 13.9 weisen die Ingest- und Freigabepfade nach (14.x).
  - _Anforderungen: 4.1–4.3, 4.6, 13.9_

- [x] 13.4 Seitenmodell, Markdown und Prüfung [Backend]
  - `Wissensseite`, `Quelleneintrag`, `Seitentyp`; `WissensMarkdown` (commonmark-java, Footnotes, ohne HTML); `Seitentext` aus `\f`-getrenntem Volltext (besteht seit Spec 02, Aufgabe 6.3, als `gemeinsam/domain/Seitentext`; wiederverwenden, nicht neu bauen)
  - `WissensPruefung` mit allen Befunden aus design.md, als reine Domain-Logik mit JUnit-Tests; Links aus dem Inhalt nach `wissensseite_link`
  - _Anforderungen: 2.1–2.8, 3.5, 3.7_
  - _Abhängig von: 13.3_

- [x] 13.5 Sichtbarkeit und Rechte [Backend]
  - Hülle (`wissensseite_dokument`, rekursiv mit Zyklen) und Hülle je Version (`wissensseite_version_dokument`), wirksame Vertraulichkeit = max(Hülle, Mindeststufe), `WissenSichtbarkeit` auf Basis des `VertraulichkeitFilter` inkl. Mindeststufe
  - Aktionen A15–A19 in `Berechtigung`, 404 vor 403, A19 für `geschaeftsstelle` 403; Szenarien mit zwei Mandanten und allen vier Rollen; Seite von Hand auf `INTERN` → `mitarbeiter` erhält 404, auch nach Neuberechnung
  - _Anforderungen: 11.1–11.3, 11.5, 11.8, 11.9, 12.1–12.3_
  - _Abhängig von: 13.3_
  - Vermerk (PR #300): Die Neuberechnung bei Änderung eines Dokuments (11.1, 11.3) ist umgesetzt, wird aber erst mit 14.4 (`QuelldokumentBeobachter`) angebunden; der Befund `STUFE_UEBERBLICK` (11.8) liegt in `WissensPruefung` (13.4), die wirksame Stufe nach Annahme in `WissensGraph.wirksameStufeNachAnnahme` (13.5), der Aufruf bei jedem Annehmen kommt mit 14.2. Eine Übersicht erhält bei einer Dokumentänderung die wirksame Stufe (11.9, entschieden von Fabian am 18.11.2026). Der Endpunkt-Nachweis zu 12.2 folgt mit 14.2 am ersten schreibenden A17-Endpunkt (`POST /wissensentwuerfe`); ein Leseendpunkt aus 13.6 kann die schreibende Sperre für `treuhaender` nicht prüfen. Der Endpunkt-Nachweis zu 12.3 folgt mit dem Entwurfszugriff in 14.x.
  - Ergänzung 13.5b (PR #318, Req 11.10; erledigt, Auftrag Copilot-Runde 27 «Mindeststufe Zitate»): Mindeststufen zitierter Quellseiten rekursiv und monoton übernehmen, Zyklen und Tiefengrenze absichern; abhängige Seiten bei Freigabe unter Mandantensperre neu berechnen, historische Versionen unverändert lassen. Nachweis (Req 11.1, 11.8, 11.10): Szenario `@req-11.10` in `sichtbarkeit-rechte.feature`, `WissensGraphTest` (Zyklus, Tiefe 128/129, Nicht-Senken), `WissenHuelleDienstTest`.

- [x] 13.6 Lesen: Index, Seite, Versionen, Log [Backend]
  - REST `GET /wissensseiten…`, `/wissensbasis/log` nach design.md mit ETag; Index nach Typ gruppiert, Log aus Feldern erzeugt und gefiltert; eingehende Links inkl. Quelleneinträgen auf die Wissensquelle einer Quelle-Seite; Versionen und Diff mit Sichtbarkeit je Version (Szenario: frühere `INTERN`-Version bleibt für `mitarbeiter` 404)
  - Zugriffsprotokoll `WISSEN_ANZEIGEN` und `VERWEIGERT`, ohne Inhalte
  - Sichtbarkeit als SQL-Prädikat an den Abfragen von `wissensseite` (Zähler und Paging verraten nichts); ersetzt den Java-Filter aus 13.5 (design.md, «Umsetzung 13.5»), inkl. fail-closed bei Quellen ohne gespeicherte Hülle und bei live erreichbaren Dokumenten ausserhalb der gespeicherten Hülle (Review PR #300, ebc9d0b6, S2)
  - Wissens-Endpunkte nur für OIDC-Benutzer; API-Tokens (auch Webseiten-Schlüssel mit Rolle `geschaeftsstelle`) erhalten A15–A19 nicht über die Rolle (Review PR #300, ebc9d0b6, K4); Nachweis: Szenarien `@req-12.1` «API-Tokens …» und «Webseiten-Schlüssel erreichen die Wissensbasis nicht» (`sichtbarkeit-rechte.feature`) und `EndpunktWaechterTest` (Review PR #311)
  - Szenario `@req-12.2` über einen Endpunkt: `treuhaender` erhält 403, Datenbank und Log bleiben unverändert (Review PR #300, S4) → verschoben auf 14.2 (`POST /wissensentwuerfe`, Vermerk bei 13.5; Review PR #311, M2)
  - _Anforderungen: 3.1–3.4, 3.6, 3.8, 4.4, 4.5, 14.2, 14.4–14.6_
  - _Abhängig von: 13.4, 13.5_

- [ ] 13.7 Zählvergleich in der betrieblichen Restore-Probe [Infra] [nachgelagert]
  - Der lokale Rundlauf aus #397 weist den Vergleich in der wiederkehrenden betrieblichen Restore-Probe nicht nach. Den Vergleich der Seiten- und Versionszahl dort ergänzen und bei der Restore-Probe auf Stufe B nachweisen; ein Bucket-Restore mit Zählen derselben Datenbank reicht nicht.
  - Repo-Teil erweitert: Der Soll-Zähler wird aus dem Sicherungs-Realm gelesen und mit der wiederhergestellten Datenbank verglichen; V2 umfasst zusätzlich Dokumente. `WissenszaehlvergleichTest`, `SicherungKommandoDbTest` und `RestoreProbeKommandoTest` prüfen Gleichheit und Abweichungen.
  - Der Nachweis in der betrieblichen Restore-Probe auf Stufe B bleibt offen; siehe `docs/betrieb/restore-probe-lauf-2026-12.md`.
  - _Anforderungen: 4.7_
  - _Abhängig von: 13.3, Spec 01: 5.11_

## Welle 14 — Ingest und Freigabe

- [x] 14.1 Ingest-Aufträge [Backend]
  - Port `DokumentEreignisse` nach design.md (Ergänzung zu Spec 01, in derselben Transaktion); Auftrag `WISSEN_INGEST` nach `ARCHIVIERT` und über `POST /dokumente/{id}/wissen-ingest` (Seitenbereich); höchstens ein Ingest je Mandant `IN_ARBEIT`/`OFFEN`, weitere `WARTEND`; Vorprüfung (Art, `PERSONAL`, Volltext, PDF/A und `\f`-Seiten, laufender oder wartender Ingest, Schätzung mit Ein- und Ausgabe, Monatsbudget der Wissensbasis)
  - Teilaufträge `KERNAUSSAGEN`, `PLANUNG`, `SEITE`, `QUELLE` mit je einem Aufruf über `KiPort` und JSON-Schema, `ABSCHLUSS` ohne Aufruf; Auszugsprüfung; Ingest-Kontext nur bis zur Stufe der Wissensquelle, `ueberblick` nur bei `NORMAL`; die Stufe für 5.5 und 11.7 live über `WissensGraph` und die aktuelle Dokumentstufe, nicht aus `wissensseite.vertraulichkeit` (design.md, «Sichtbarkeit und Hülle»); belegter Pfad höherer Stufe → Befund und Hinweis; Kontextstufe je Änderung; Eingrenzung grosser Indizes über die Volltextsuche (Vektor folgt in 15.1)
  - `archiv.wissen.*` (Modell über `archiv.ki.basis-url`, kein eigener URL-Schlüssel); `ki_verbrauch` mit neuen Zwecken; Zeitgrenzen der neuen Auftragstypen
  - Szenarien mit WireMock je Schritt (gültig, ungültig mit Nachfrage je Schritt, Zeitüberschreitung, Budget erreicht, Monatsbudget erschöpft, zwei Wissensquellen nacheinander); Konfigurationstests nach 13.1 und 13.2 (JUnit, Nachweis); Startwerte `budget-tokens` 600'000 (Entscheid Fabian, 18.11.2026) und `monatsbudget-tokens` 1'000'000 (Test über die Konfiguration); Profil `lokal` zusätzlich von Hand mit LM Studio (kein Nachweis); Stufe A nur mit Testdaten
  - Prompt-Injection-PDF: Ergebnis nur als Entwurf mit Befunden
  - Teil erledigt (PR #307, 14.1a): Port `DokumentEreignisse` in der Archivierungstransaktion, `POST /dokumente/{id}/wissen-ingest` mit Seitenbereich (A16, 404 vor 403), Vorprüfung, Schätzung, Monatsbudget (Kalendermonat Zürich), Reihenfolge `WARTEND`/`IN_ARBEIT` (neuer Start `WARTEND`, solange ein Ingest-Entwurf `WARTEND`, `IN_ARBEIT` oder `OFFEN` ist), Changeset `047-wissen-ingest-indizes`, Szenarien `features/wissen/ingest.feature`, `JdbcWissenIngestTest` (design.md, «Zwischenstand 14.1a»). Entscheid Fabian vom 18.11.2026 zur Schätzformel gegen `budget-tokens`: Startwert 600'000 in PR #307 umgesetzt.
  - Teil erledigt (PR #319, 14.1b): Teilaufträge mit `KiPort` und JSON-Schema, WireMock-Szenarien, Auszugs- und Kontextstufenprüfung, Wiederaufnahme alter `HANDLER_FEHLT`-Entwürfe, budgetgeprüfte Aktivierung der ältesten wartenden Ingests, Tests in `JdbcWissenIngestTest` und `WissenIngestStartenTest`; siehe design.md, «Umsetzung 14.1b».
  - Zeitüberschreitung (Review PR #319, S3): Der Adapter liefert `WissensAusfall` (`LangChain4jKiAdapterWissenTimeoutTest`, `start-4`); der Ingest wertet das als Fehlversuch (`WissenIngestVerarbeitenTest`), nach dem dritten Versuch schliesst `WissenIngestHandler.nachLetztemFehlversuch` den Entwurf mit `FEHLER` «nach drei Versuchen» ab; kein Szenario, weil drei echte Zeitüberschreitungen mit Backoff den Szenarienlauf um Minuten verlängern würden
  - _Anforderungen: 5.1–5.13, 11.6, 11.7, 13.1–13.8, 14.3_
  - _Abhängig von: 13.2, 13.4, 13.5_

- [x] 14.2 Entwurf, Diff und Freigabe [Backend]
  - `DiffDienst` (java-diff-utils, Felddiff), `FreigabeDienst` mit `If-Match`, 412/428, `WissensPruefung` bei jedem Annehmen, Befund 422, Vertraulichkeit nicht senkbar und nur bis `INTERN` erhöhbar (Mindeststufe), kein gesammeltes Annehmen, «neu erzeugen»; Kernaussagen im Ingest-Entwurf
  - Endpunkt-Szenario `@req-12.2`: `treuhaender` erhält am `POST /wissensentwuerfe` HTTP 403; Datenbank und Zugriffsprotokoll bleiben unverändert (Auslegung: Zeilenzahlen von `wissens_entwurf`, `wissens_aenderung`, `wissens_log` und der `WISSEN_*`-Einträge im Zugriffsprotokoll sind vor und nach dem Aufruf gleich; der `VERWEIGERT`-Eintrag nach Req 14.4 ist ausdrücklich zulässig. Nachweis: `WissenManuellerEntwurfSchritte.treuhaenderAbgewiesen`; Nachbesserung Review PR #336)
  - Nachweis-Vermerk zu 6.1–6.10 (Review PR #336), Kriterium → Test: 6.10 Abschlusslog `INGEST` → `JdbcWissenIngestTest.letzterIngestEntscheidSchreibtLogUndStartetWartendenAuftragAtomar`; 6.10 Abschlusslog `ANALYSE` → `JdbcWissenIngestTest.abschlussAnalyseSchreibtLogMitVorschlagendemUndAngenommenenSeiten`; 6.8 Hinweis `STUFE_STEIGT` → `WissensPruefungTest`; 6.1 Diff und Zeilenenden → `DiffDienstTest`; 6.9 Anlass `IMPORT` gehört zu Spec 04 Aufgabe 19
  - Auslegungen (Review PR #336): Für `ueberblick` mit berechneter Stufe `INTERN` und gewünschter Stufe `NORMAL` lautet der Befund `STUFE_UEBERBLICK` statt `VERTRAULICHKEIT_ZU_TIEF` (Req 11.8 hat für die Übersicht Vorrang). «Neu erzeugen» gilt nur für die Anlässe `INGEST` und `MANUELL` (`ANALYSE` arbeitet ohne KI, `LINT` folgt mit 15.4). Die Rolle (A17) wird vor jeder Sperre geprüft; Rollen ohne A17 erhalten 403 ohne Sperre.
  - Transaktion: Seite, Version, Hülle der Version, Quelleneinträge, Links, Hüllen, Log, Zugriffsprotokoll `WISSEN_ANNEHMEN`/`WISSEN_VERWERFEN`, Auftrag `WISSEN_EMBEDDING` (nur einreihen; Handler in 15.1, bis dahin bleibt der Auftrag wartend, der Test prüft nur das Einreihen); Start des nächsten wartenden Ingest
  - manueller Entwurf `POST /wissensentwuerfe`; Felder nach 7.6 nur vom System
  - wirksame Stufe nach Annahme über `WissensGraph.wirksameStufeNachAnnahme` als `Kontext.wirksameVertraulichkeit`, Seitenstufe = Mindeststufe; zuerst `WissenHuelleDienst.sperren()`, dann Seite und Version, dann `versionFreigeben` in derselben Transaktion; Test mit zwei parallelen Freigaben (Review PR #300, S1, S2)
  - Szenario `@req-12.3` über den Entwurfszugriff: eigener Analysevorschlag ohne Fassung und Diff (Review PR #300, S4)
  - Szenario `@req-11.8` Ende zu Ende: Annehmen einer Fassung von `ueberblick`, deren wirksame Stufe über `NORMAL` liegt, ergibt 422 mit dem Befund `STUFE_UEBERBLICK` (Review PR #300, ebc9d0b6, K3); Mindeststufen zitierter Quellseiten fliessen in die wirksame Stufe ein (geklärt durch Req 11.10 / 13.5b, PR #318, Entscheid vom 18.11.2026); der Endpunkt-Test prüft 422 `STUFE_UEBERBLICK` auch mit einer Zitat-Quelle höherer Stufe
  - Szenario `@req-15.2`: Freigabe einer Seitenänderung entfernt den Hinweis «Quelle prüfen»; Endpunkt, Rollback und das Ereignis des Quelldokuments sind geprüft (Review PR #337).
  - _Anforderungen: 6.1–6.10, 7.6, 14.1_
  - _Abhängig von: 14.1_

- [x] 14.3 Widerspruchsschutz [Backend]
  - Widerspruchsblöcke erkennen und im Diff markieren, Befund `AUSSAGE_ENTFERNT`, Grund beim Auflösen (sonst 422 `PFLICHTFELD_FEHLT`, Grund gilt für die entfernten Schlüssel), Logeintrag «Widerspruch aufgelöst», Flag `widerspruch_offen`
  - Szenario: neue Quelle widerspricht bestehender Aussage → beide Fussnoten bleiben, nichts überschrieben
  - _Anforderungen: 7.1–7.5_
  - _Abhängig von: 14.2_

- [x] 14.4 Änderungen an Quelldokumenten [Backend]
  - `QuelldokumentBeobachter` auf `DokumentEreignisse.geaendert` (Metadaten-Versionen, Vertraulichkeit, Art und Status); Neuberechnung nie unter die Mindeststufe; Hinweis «Quelle prüfen» und Bestätigung (A17, Logeintrag `UPDATE`); Dokument wird `PERSONAL` → «Quelle prüfen», vom Lint ausgenommen; aktueller Dokumenttitel in Quelleneinträgen; `GET /dokumente/{id}` liefert verwendende Seiten
  - Szenario: Dokument nach A8 auf `INTERN` → `mitarbeiter` sieht die Seite ab der nächsten Anfrage nicht mehr
  - Vermerk: Lint, Chat-Werkzeug und Löschfunktion entstehen erst in 15.4, 15.2 bzw. Spec 01, 9.9; dort sind die
    Ausnahmen für `PERSONAL`, der Prüfhinweis und die Ereignismeldung beim Löschen nachzuweisen. Das Szenario zu
    15.5 simuliert bis dahin nur das Dokumentereignis vor dem Entfernen, nicht die Löschfunktion.
  - Offen aus 15.2: Der Hinweis «Quelle prüfen» entfällt auch «mit der Freigabe einer Änderung der Seite». Das
    Zurücksetzen bei Freigabe einer neuen Seitenversion gehört zu 14.2; dort ist das Szenario `@req-15.2` nachzuweisen.
  - Die Auslöser Status (verwerfen, wiederholen) und Art sind mit Szenarien in `quelldokumente.feature` belegt, die
    Mindeststufe beim Absenken der Quelle mit `@req-11.3`.
  - _Anforderungen: 11.3, 15.1–15.5_
  - _Abhängig von: 13.5, 14.1 (Port `DokumentEreignisse`)_

- [x] 14.5 Oberfläche Wissensbasis [Frontend]
  - Routen `/wissen`, `/wissen/ueberblick`, `/wissen/:ordner/:name`, `/wissen/log`; Index mit Filtern, Seite mit Quellen-Chips (öffnen `/dokument/:id?seite=n`), Hinweis-Bannern, eingehenden Links und Versionen; Abschnitt «In der Wissensbasis verwendet» und Parameter `seite` in der Dokumentansicht
  - 375 px, WCAG 2.1 AA (axe), Texte nur in `texte.de-CH.ts`; Szenarien mit Cucumber.js + Playwright
  - _Anforderungen: 3.6, 3.8, 15.4, 16.1, 16.2, 16.4, 16.5, 16.7_
  - _Abhängig von: 13.6_

- [x] 14.6 Oberfläche Entwürfe [Frontend]
  - `/wissen/entwuerfe`, `/wissen/entwuerfe/:id`: Diff nebeneinander bzw. am Handy untereinander mit `−`/`+`, Befunde, Hinweise, Kontextstufe, Widersprüche, entfernte Aussagen, Kernaussagen (nicht zugeordnete markiert); Aktionen je Änderung mit Bestätigung, kein gesammeltes Annehmen; Zähler offener Entwürfe in der Navigation
  - _Anforderungen: 6.4, 6.11, 16.3, 16.4_
  - _Abhängig von: 14.2_

## Welle 15 — Suche, Chat, Lint und Export (parallel)

- [x] 15.1 Seiten-Embeddings und Suche [Backend] [Frontend]
  - _Stand #354: Suchpipeline, Embedding-Aufträge, hybrider Ingest-Index (ODER-Verknüpfung der Kernaussagen bleibt, Req 5.4) und Suchoberfläche umgesetzt; Auftrags-/Vektornachweise, Verbrauchsbuchung, Anspruchsverlust, Budget-429 und Szenarien grün. Haken gilt für den lokalen Nachweis nach Req 9.5; **offen bleibt die Messung auf der VPS nach Spec 01, 3.2 [Fabian]**. Gesamt-Verify hatte sechs bestehende Spec-01-Testdatenfehler und elf Docker-Poolfehler; gezielter Verify und einmalige Wiederholung der betroffenen Startklassen grün._
  - `wissensseite_chunk`, Aufträge `WISSEN_EMBEDDING`/`WISSEN_EMBEDDING_ALLE`, `WissensSuche` (Volltext + Vektor + RRF + Reranker, Rückfall), `GET /wissensseiten?q=`; Abschnitt «Wissen» auf der Suchseite
  - Eingrenzung des Ingest-Index (14.1) auf Hybridsuche umstellen; Profil `lokal` nur Volltext; Lasttest 2'000 Seiten p95 ≤ 1 s
  - Lokaler Nachweis 20.11.2026 (einmaliger Lauf ausdrücklich freigegeben): `WissenssucheLeistungIT` über `tools/last/wissenssuche.sh --freigabe`, eigene Wegwerf-Datenbank, 2'000 Seiten, 200 HTTP-Hybridsuchen nach 20 Aufwärmanfragen; p50 63.365 ms, p95 69.613 ms (HTTP-Obergrenze der Serverzeit). Nur Embedding-/Reranker-Attrappen, echte Suche und Sichtfilter. Kein CI-Lastlauf; die VPS-Messung bleibt offen [Fabian].
  - Nachweis-Vermerke ohne eigenes `@req`-Szenario: 9.2 Embedding bei Freigabe → `WissensEmbeddingHandlerTest`, `WissensEmbeddingSpeichernTest`, `JdbcWissenIngestTest`; 9.3 Sichtbarkeit vor Verdichtung und Reranker → `WissensSucheTest`; ODER-Suche im Ingest-Index (5.4) → `JdbcWissenIngestTest`
  - _Anforderungen: 9.1–9.6, 13.2_
  - _Abhängig von: 14.2, Spec 02: 6.3, 6.4_

- [x] 15.2 Chat-Werkzeuge und Quellen [Backend]
  - `wissen_index` und `wissen_seite_zeigen` in `ArchivWerkzeuge` (nur lesend, Mandant/Benutzer aus Kontext, Kürzung nach `werkzeug-max-zeichen` mit `GEKUERZT`), Systemprompt-Ergänzung, SSE-Quellenform `{wissen, dokumente}`, Hinweise in der Antwort
  - Szenarien mit simulierten Tool-Calls: nur freigegebene Fassungen, `mitarbeiter` erhält keine Seite mit unsichtbarer Hülle; `OeffentlicheWerkzeuge` (Spec 03) ohne Wissenswerkzeuge
  - Nachweis-Vermerke ohne eigenes `@req`-Szenario: 8.7 gilt über die Prompt-Regel (`ChatSystemPromptTest`, Szenario `@req-8.7`); das Modellverhalten ist nicht deterministisch prüfbar; Hinweise `ABGELAUFEN`, `WIDERSPRUCH`, `VERALTET` (8.3) → `WissenWerkzeugeTest`; unbekannter oder unsichtbarer Pfad → `NICHT_GEFUNDEN` (`WissenWerkzeugeTest`); 8.2 Obergrenze 200 ohne Suchbegriff (mit Kürzungshinweis) und Suchzweig (Typfilter, Kappung auf 30, `degradiert`) → `WissenWerkzeugeTest`; 8.7 nennt auch `GEKUERZT` in der Prompt-Regel
  - _Anforderungen: 8.1–8.7, 8.9, 11.4_
  - _Abhängig von: 15.1, Spec 02: 7.1–7.3_

- [x] 15.3 Chat-Oberfläche und Analyse-Vorschlag [Frontend] [Backend]
  - Quellen-Chips für Seiten (öffnen die Seite mit Protokoll), Aktion «Als Analyse vorschlagen» für A18 nur bei zulässigen Gesprächen; `POST /wissensentwuerfe/analyse` ohne KI-Aufruf (422 `ANALYSE_NICHT_MOEGLICH` nach Aufruf von `kennzahl` u. a., Quellen ohne Seite, Kontextstufe aus allen Werkzeugergebnissen des Gesprächs), Status eigener Vorschläge ohne Fassung und Diff; Logeintrag `ANALYSE`
  - Nachweis: Backend-Szenarien, Persistenz- und Freigabetests sowie Chat- und Status-Unit-Tests. Echte Browser-Szenarien prüfen den Seitenabruf samt Protokoll und den Analysevorschlag (`@req-8.8`, `@req-16.6`); das Browser-Szenario `@req-12.4` läuft gegen eine Attrappe.
  - _Anforderungen: 6.10, 8.8, 12.3, 12.4, 16.6_
  - _Abhängig von: 15.2, 14.2, Spec 02: 7.4_

- [x] 15.4 Lint [Backend]
  - Scheduler und manueller Start (A17, Protokoll `WISSEN_LINT`); Prüfungen ohne KI inkl. fehlender Querverweise und Kandidaten «veraltet»; KI-Paare auch verschiedener Vertraulichkeit (ohne `PERSONAL`-Hülle), Änderung nur an der höher eingestuften Seite, mit `lint-paare` und Budget; Vorschläge als Entwurf `LINT`; `wissens_lint`; Logeintrag `LINT` (auch «Budget erschöpft»)
  - _Anforderungen: 10.1–10.6, 14.3_
  - _Abhängig von: 14.2, 14.3_

- [x] 15.5 OKF-Export [Backend] [Frontend]
  - Auftrag `WISSEN_EXPORT`, ZIP mit Frontmatter (SnakeYAML), `index.md`, `log.md`, URN-Verweise, Links im Inhalt auf `.md` umgeschrieben; Download 24 h; Protokoll mit SHA-256; Einstellungen `/wissensbasis/einstellungen` (A19, `geschaeftsstelle` erhält 403)
  - `OkfKonformitaetTest` (JUnit, Nachweis für 17.3, im PR verlinkt); Vollexport nach Spec 03, 8.2 (Aufgabe 12.2) um den OKF-Export ergänzen
  - Nachprüfung 20.11.2026: PR #328 ist gemergt, einschliesslich Changeset `056-wissens-export` und Changelog-Einbindung. Nachweise: `export.feature` (@req-17.1, @req-17.2, @req-17.4, @req-17.5), `OkfKonformitaetTest` (@req-17.3), `WissenExportTest` (exakte 24-Stunden-Grenze und SHA-256), `WissenEinstellungenTest`, `MandantVollexportSchreiber` mit `wissensbasis.zip`. Kein Export oder Paketformat neu gebaut.
  - Nachtrag (PR #608, 25.11.2026): Die Einstellungsseite zeigt beim OKF-Export den Hinweis zu Cloud-Modellen; `wissen.spec.ts` und `okf-export-hinweis.feature` prüfen den Text (Req 19.24). Das Backend-Rundlaufszenario für den lokalen Export ist ebenfalls damit markiert.
  - _Anforderungen: 17.1–17.5, 19.24, 14.3_
  - _Abhängig von: 13.6_

- [x] 15.6 Import eines Wissenspakets als Entwurf [Backend]
  - `WissensPaketLeser` und `PaketKopf`/`PaketSeite` in `wissen/domain/paket` (nur im Speicher lesen; Grenzen, Pfadnormalisierung, Symlinks, Zip-Bombe über gezählte Bytes; Frontmatter über den YAML-Ereignisstrom ohne Tags, Anker, Aliase; Konfiguration `archiv.wissen.import.*` und `archiv.wissen.instanz-id`); ArchUnit-Regel `wissenDomainOhneFramework`
  - `WissensImport` und `QuellenAufloeser` in `wissen/application` (Zuordnung per SHA-256 über den Lesezugriff auf `dokument/application`, nur Art `WISSENSQUELLE`, `ARCHIVIERT`, sichtbar; Ergebnis `UNBEKANNT` für unbekannt, andere Art, unsichtbar, fremder Mandant); neue Befunde `QUELLE_UNBEKANNT`, `AUSZUG_FEHLT`, `AUSZUG_NICHT_PRUEFBAR`, `CLOUD_STUFE_UNZULAESSIG` und Ergebnistyp `NICHT_PRUEFBAR` in `WissensPruefung`; Auszugsprüfung mit `Seitentext` wie beim Ingest
  - REST `POST /wissensentwuerfe/import` (multipart, 201/400/403/409/413/415/422) und `POST /wissensentwuerfe/{id}/neu-pruefen` (A17, nur OIDC); Anlass `IMPORT`, Spalten `paket_sha256` (eindeutig) und `paket_angaben`, Changeset; Akteur `extern:<erzeugt_von>`; Zugriffsprotokoll `WISSEN_IMPORT`; Logeintrag `IMPORT` beim Abschluss; «neu erzeugen» für `IMPORT` nicht angeboten
  - Fehlercode `PAKET_UNGUELTIG` (422) in Enum `Fehlercode` und in die Tabelle von Spec 01, design.md (FehlercodeSpecTest); Schlüssel in `tech.md`; OKF-Export (15.5) um `paket.yaml`, `sha256`, `seite`, `auszug`, `erzeugt_von`, `basis_version` ergänzen (Rundlauf-Test: Export einer lokalen Instanz besteht den Import-Leser)
  - Beispielpakete unter `backend/src/test/resources/wissen-pakete/` (gültig, je Befund, je Angriff nach design.md, «Sicherheit und Bedrohungsmodell») und `PaketRegelnGleichheitTest`; Szenarien `@req-19.x` unter `features/wissen/`; Isolationsszenario mit zweitem Mandanten (fremde Prüfsumme); Logs nur mit IDs (Test über Log-Ausgabe)
  - Abgrenzung: kein KI-Aufruf, keine Oberfläche (15.8), kein Prüfwerkzeug (15.7); offener Punkt 19-a (Ingest bei Quellen nur für ein Paket) ist hier nur umzusetzen, wenn Fabian ihn entschieden hat
  - _Anforderungen: 19.1–19.23, 19.26, 14.3, 17.2_
  - _Abhängig von: 14.2 (Entwurf, Diff, Freigabe, manueller Entwurf), 15.5 (OKF-Export, Paketformat)_

- [x] 15.7 Prüfwerkzeug `wissen_paket` [Backend]
  - `tools/wissen_paket` (Java 25, picocli, Shade-Jar, SpotBugs wie `tools/drive_import`), Kommandos `validate` und `bauen`, Option `--quellen`; bindet den Quelltext von `wissen/domain` und `gemeinsam/domain/Seitentext*` per `build-helper-maven-plugin` ein (design.md, «Prüfwerkzeug»); `OfflineKontext`; Bericht nur mit Befund-Codes und Pfaden (`--json`), Rückgabewert 0/1; reproduzierbares ZIP; kein Netz, keine Zugangsdaten
  - CI: eigener Schritt für `tools/wissen_paket` und Pfadfilter für Änderungen an `wissen/domain`; `README.md` des Werkzeugs
  - `PaketRegelnGleichheitTest` (JUnit, Nachweis für 19.27): dieselben Beispielpakete wie 15.6 ergeben dieselben Befund-Listen; Test, dass das Werkzeug keine Netzverbindung aufbaut und keine Datei ausser dem Ausgabe-ZIP schreibt
  - Erledigt (PR #379, #395, #396, #413): Offline-Werkzeug und Tests; `PaketRegelnGleichheitTest` vergleicht die offline prüfbaren Codes und Pfade von Werkzeug und tatsächlicher REST-Antwort für 18 Beispielpakete. Der CI-Schritt läuft bei jeder Nicht-Spec-Änderung und damit auch bei Änderungen an `wissen/domain`. Abweichung von design.md: Der Bericht enthält Befund-Codes und Pfade, aber keine Zähler (Requirement 19.27 verlangt nur Codes und Pfade). `WissenPaketNetzTest` prüft unter Linux mit `strace` zur Laufzeit `bauen` und `validate` samt Quellenprüfung und Kindprozessen; eine Loopback-Gegenprobe belegt die Erkennung. Der Test hängt von `strace` und ptrace; der CI-Schritt «strace bereitstellen» installiert es bei Bedarf, fehlt es trotzdem, schlägt der Test fehl (kein stilles Überspringen). Ein Marker der Attrappe `pdftotext` belegt, dass die Quellenprüfung wirklich lief. Zusätzlich durchsucht der bisherige Netz-Test die eigenen Klassen statisch nach Bytecode; die Paketgrenze sichert die ArchUnit-Regel im Backend.
  - Nachtrag (PR #608, 25.11.2026): `WissenPaketCliTest.req19_24PruefwerkzeugNenntRegelFuerLokalesModell` prüft den ausgegebenen Hinweis für lokale Modelle.
  - Abgrenzung: nur das Paketformat und die Domain-Regeln aus 13.4/15.6 werden gebraucht, nicht der Endpunkt; Aufgabe 15.6 und 15.7 dürfen parallel laufen, sobald `WissensPaketLeser` steht (Klasse aus 15.6, zuerst mergen)
  - _Anforderungen: 19.1–19.4, 19.6–19.8, 19.15, 19.24, 19.25, 19.27_
  - _Abhängig von: 13.4 (`WissensPruefung`), Paketformat aus 15.6 (`WissensPaketLeser`)_

- [x] 15.8 Oberfläche Import [Frontend]
  - Route `/wissen/entwuerfe/import` (Upload, Prüfbericht mit Zählern und Befunden je Seite, Link zum Entwurf); Entwurfsansicht für Anlass `IMPORT` mit Herkunft, Quellenzuordnung und Auszugsprüfung je Quelle, Hinweis zur Regel für Cloud-Modelle, Aktion «Prüfung wiederholen»; kein gesammeltes Annehmen
  - 375 px, WCAG 2.1 AA (axe), Texte nur in `texte.de-CH.ts`; Szenarien mit Cucumber.js + Playwright; `mitarbeiter` sieht die Route nicht
  - _Anforderungen: 19.28, 16.3, 16.4, 16.7_
  - _Abhängig von: 14.6 (Oberfläche Entwürfe), 15.6 (Endpunkt)_

## Welle 16 — Abnahme Phase 4

- [x] 16.1 Sicherheits- und Isolationstests [QA]
  - Szenario `@req-18.5` mit zwei Mandanten und allen Rollen über Index, Seiten, Suche, Log, Entwürfe, Chat-Werkzeuge und Export; `MandantenIsolationIT` (Spec 03) um die Wissensbasis erweitern
  - Prompt-Injection-Prüfung aus 14.1 über alle Wege wiederholen, auch über Pakete (Import, 15.6); Befunde beheben
  - Import in die Isolation einbeziehen (`@req-19.29`): zwei Mandanten, alle Rollen und API-Token; Paket mit der SHA-256 eines Dokuments des anderen Mandanten, Zip-Slip, Symlink, Zip-Bombe, YAML mit Tag und Alias, Rohhtml, externer Link und `cloud` mit `INTERN` je abgelehnt bzw. mit Befund (Beispielpakete aus 15.6)
  - _Anforderungen: 11.5, 11.6, 18.5, 19.29_
  - _Abhängig von: 15.1–15.8_
  - Isolation und Angriffswege mit synthetischen Daten automatisiert geprüft; der Lauf gegen den echten Bestand auf Stufe B
    und das Gate bleiben Aufgabe 16.2 [Fabian].
  - Prompt-Injection je Weg (Weg → Szenario): Ingest `ingest.feature` (aus 14.1); Chat-Lesewerkzeuge `sichtbarkeit-rechte.feature`
    (@req-11.6); Analysevorschlag `chat-analyse.feature` (Anweisung in der Chatantwort, ohne KI-Aufruf); Lint `lint.feature`;
    Import `import.feature` (Anweisung mit und ohne Rohhtml). Der manuelle Entwurf ruft keine KI auf; sein Text stammt vom
    Inhaber selbst und ist kein Injektionsweg. Es wurden keine Befunde gefunden, die Produktcode ändern.
  - Auslegung Import (@req-19.29): Die Angriffspakete laufen über die gemeinsamen Beispielpakete (`WissensPaketBeispiele`) und
    prüfen Paketleser und REST-Import auf gleiche Ergebnisse; der Mandant stammt immer aus der Anmeldung, die Regelgleichheit ist
    rollenunabhängig. Die Rollen- und Mandantenprüfung läuft mit einem gültigen Paket (`rechte()`); die Fremd-SHA wird in
    Richtung urinet geprüft. Offen und bewusst nicht getestet: Fremd-SHA und Angriffspakete aus Sicht von `inhaber-vhf-gsk`.
  - Entwurfsliste (`GET /wissensentwuerfe`) mit Mandant und Rolle geprüft: Inhaber und Geschäftsstelle (A17) sehen nur die Entwürfe
    des eigenen Mandanten, der Mitarbeiter (A18) nur eigene Analysevorschläge, der Treuhänder erhält 403.

- [ ] 16.2 Prüfliste und Gate [Fabian] [QA]
  - `wissen-pruefliste.yaml` (Wissensquellen, Fussnoten-Stichprobe, Fragen mit erwarteten Seiten und Quelldokumenten) nur unter `ARCHIV_GOLDEN_DIR`; im Repo nur Schema und Test `WissenPrueflisteIT`
  - Lauf manuell auf Stufe B, nie in der CI; Bericht `docs/abnahme/phase4.md` nur mit Nummern und Ergebnissen, Kennzahl «unverändert angenommen»
  - **Gate Phase 4:** Stichprobe 5 Wissensquellen; Belegtreue mindestens 47 von 50 Fussnoten, kein stilles Überschreiben, mindestens 14 von 15 Fragen korrekt mit Seite und Quelldokument beantwortet (18.1–18.4); Isolationstest grün
  - _Anforderungen: 18.1–18.4, 18.6, 18.7_
  - _Abhängig von: 16.1_

## Welle 17 — Wissensquelle als Markierung (Entscheid Fabian 21.11.2026, Requirement 20)
- [x] 17.1 Markierung, Ingest-Auslöser und Migration [Backend]
  - Tabelle `wissensquelle_markierung`, `WissensquelleMarkieren`/`-Entfernen`, REST `POST/DELETE /dokumente/{id}/wissensquelle` und
    `GET /wissen/quellen`; `WissenIngestStarten`/`-Verarbeiten` und Repository auf die Markierung umstellen; Migration: Dokumente der Art
    `WISSENSQUELLE` auf `PROJEKTDOKUMENT` umstellen und markieren, die Art löschen (Fremdschlüssel vorher prüfen), Seed für neue Mandanten ohne die Art; Spec 05: `SeedPruefung`/`Konfiguration`
    tolerieren die fehlende Art; Szenarien `@req-20.1` bis `@req-20.9`, Isolation und Negativfälle.
  - _Anforderungen: 20.1–20.9_
  - _Abhängig von: 15.x (Ingest und Entwürfe auf main)_
- [x] 17.2 Oberfläche Knopf und Liste «Wissensquellen» [Frontend]
  - Knopf «Als Wissensquelle markieren»/«Wissensquelle entfernen» in der Dokumentansicht (Recht A16, Grund bei Ablehnung), Kennzeichen am
    Dokument, Liste «Wissensquellen» auf der Seite Wissen; Anleitung (`wissen.md`, `dokument.md`) und Hilfe-Katalog nachziehen
    (Pflegeregel); Browser-Szenario, axe und `npm run pruefe:gestaltung`.
  - _Anforderungen: 20.1, 20.3, 20.10_
  - _Abhängig von: 17.1_
- [x] 17.3 Isolations- und Abnahmetests [QA]
  - Mandantentrennung, `PERSONAL`, A16, Migration (Bestand mit Art `WISSENSQUELLE`), Jahresexport unverändert; ergänzt Aufgabe 16.1.
  - Der vollständige Szenario-Nachweis 20.11 umfasst auch die Oberfläche 20.10 und ist erst nach 17.2 möglich.
  - _Anforderungen: 20.3, 20.6, 20.8, 20.11_
  - _Abhängig von: 17.1, 17.2_

## Welle 18 — Wissenschat und Archivchat (Entscheid Fabian 22.11.2026, Requirement 21; Umsetzung nach Welle 17 und Spec 02, Welle 10)
- [x] 18.1 Modus im Chat und Werkzeuge [Backend]
  - Changeset `chat_gespraech.modus`, `POST /chat/gespraeche {modus}`, Werkzeugliste und Systemprompt `wissen-chat`, Recht A15, `ki_verbrauch`-Zweck `WISSEN_CHAT`; Szenarien `@req-21.1` bis `@req-21.3`, `@req-21.5`, `@req-21.7`.
  - `@req-21.1`: 403 nur JUnit (`ChatGespraecheAnlegenTest`), da derzeit alle vier Rollen A15 besitzen.
  - _Anforderungen: 21.1, 21.2, 21.3, 21.5, 21.7_
  - _Abhängig von: 15.2, 17.1_
- [x] 18.2 Oberfläche Modusauswahl [Frontend]
  - Auswahl beim neuen Gespräch, Kennzeichen im Gespräch und in der Liste, Anleitung `chat.md` und `wissen.md` nachziehen; Feld `modus` im Bewertungsexport (Spec 02, 10.3).
  - Nachweis `@req-21.4`: `chat-modus-pwa.feature` (375/1280 px, hell/dunkel, axe) und `chat-modus-export.feature` (beide Modi, Index in beiden Mandanten); Angular-Tests zu A15, festem Modus und abgelehntem Anlegen.
  - _Anforderungen: 21.4_
  - _Abhängig von: 18.1_
- [x] 18.3 Öffentlicher Wissenschat [Backend] [Frontend]
  - Kennzeichen «für Webseite» je Seite (A16, Protokoll), `/public/v1/wissen/chat`, eigene Werkzeuge, Prüfung bei jeder Anfrage, Grenzen und Budget, Schalter je Mandant; Marker `[offen: …]` im Design auflösen; Plugin (Spec 03, 11.5) nur als Hinweis.
  - Abgeschlossen 28.11.2026 nach Entscheid Fabian: Die Belegmatrix zu 21.6, der entschiedene Datenschutzpunkt und die Abgrenzung zu 22.8 stehen in [design.md](./design.md). Der bereinigte Verlauf bleibt höchstens 30 Minuten im Arbeitsspeicher und wird unabhängig von Folgeanfragen aufgeräumt; die Webseite muss vor der Eingabe auf Personendaten hinweisen.
  - Nachweis: vorhandene `@req-21.6`-Szenarien; `OeffentlicheGespraecheTest` prüft Ablaufbereinigung, `PublicVertragTest` prüft Hinweis und Speichergrenzen im Vertrag. Plugin Spec 03, Aufgabe 11.5, bleibt ein Hinweis und wurde nicht bearbeitet; Requirement 22.8 ist Folgeaufgabe 25.2.
  - _Anforderungen: 21.6_
  - _Abhängig von: 18.1, Spec 03: 11.2_
  - Abgleich: #576 und die parallele Nacharbeit #605 sind gemergt; 18.4 ist abgehakt. 18.3 wurde am 28.11.2026 nach dem Entscheid abgeschlossen.
- [x] 18.4 Isolations- und Abnahmetests [QA]
  - Mandantentrennung, A15 (403), fester Modus, Archivwerkzeug im Modus `WISSEN` nicht aufrufbar, öffentliche Auslieferung
    nur mit Kennzeichen und Stufe `oeffentlich`, sofortiger Entzug vor dem Einreihen des SSE-Ereignisses (Entscheid Fabian
    24.11.2026), Prompt-Injection aus Seiteninhalt und inhaltsfreies Fragenprotokoll (Entscheid Fabian 24.11.2026).
  - Nachweis: Szenarien `@req-21.8` unter `features/wissen/`; A15-Verweigerung zusätzlich in den JUnit-Tests für Anlegen und Fragen.
  - Nachtrag Review PR #605: Die Szenarien ohne Webseitenfreigabe und mit Quellenstufe `mitglieder` prüfen zusätzlich
    den Nullaufruf des Modells und die Unsichtbarkeit im zweiten Mandanten.
  - _Anforderungen: 21.8_
  - _Abhängig von: 18.3_
- [x] 18.5 Kennzahl für öffentliche Fragen ohne Beleg [Backend]
  - Zählt gespeicherte Zeilen in `oeffentliche_frage` mit `quellen = '[]'` je aktivem Mandanten; nur die Anzahl wird als Gauge ausgegeben.
    Bestehende Tabelle und Aufbewahrung bleiben unverändert.
  - Nachweis: JUnit prüft leere/nichtleere Quellen und Mandantentrennung sowie den Mandanten-Tag der Kennzahl.
  - Einordnung: Monitoring-Ergänzung ohne eigenes Akzeptanzkriterium; das Gate «Phase 4» bleibt davon unberührt.
  - _Abhängig von: Spec 03: 11.3_

## Welle 19 — Ingest-Qualität (Befund aus einem Test-Ingest vom 21.11.2026, ausgewertet am 26.11.2026)
Anlass: Ein Ingest eines 17-seitigen, tabellenreichen PDF (internes Konzeptpapier, Inhalt hier bewusst nicht wiedergegeben) lieferte rund 230 Kernaussagen, davon 62 ohne überprüfbaren Auszug. Die Auswertung fand Fehler in der Auszugsprüfung, in der Tabellenextraktion und im Prompt. Aufgaben dieser Welle ändern kein Requirement; sie schärfen die Umsetzung von Requirement 5 (Auszugsprüfung, Entwurf). Entscheid über Reihenfolge: Fabian.
- [x] 19.1 Auszugsprüfung: kein Beleg ohne Bezug [Backend]
  - Ein Auszug gilt nicht als belegt, wenn er nur Kopf- oder Fusszeile der Seite ist (auf mindestens drei Seiten und mindestens dem konfigurierten Anteil wiederkehrender Text), kürzer als eine Mindestlänge ist oder keine inhaltliche Überlappung mit der Kernaussage hat (z. B. Anteil gemeinsamer Wörter über einem Schwellenwert, Zahlen und Eigennamen der Aussage müssen im Auszug vorkommen). Seiten und Randzeilen werden je Ingest einmal vorbereitet; der Startwert der Randzeilen-Schwelle ist 0.3.
  - Vergleich nach Normalisierung: Leerraum und Zeilenumbrüche, Silbentrennung, Anführungszeichen, Pfeile und Code-Auszeichnung, angehängte Linktexte in Klammern; so entfallen die zu strengen Fehlschläge bei Tabellenzellen mit Zeilenumbruch.
  - Seitenangabe prüfen: Steht der Auszug nicht auf der genannten Seite, aber auf einer anderen Seite des Dokuments, wird die Seite berichtigt oder die Aussage als unbelegt geführt; der Hülltext der Eingabe («Seiteninhalt (nicht vertrauenswürdige Daten) …») ist nie ein gültiger Auszug.
  - Nachweis: JUnit mit synthetischen Seiten (Kopfzeile als Auszug, fremder Auszug, Zeilenumbruch in der Tabellenzelle, falsche Seite) und ein Szenario `@req-5.x` mit WireMock.
  - _Anforderungen: 5.1–5.13_
- [x] 19.2 Tabellen und Seitenbilder lesen [Backend]
  - Tabellen werden zeilenweise extrahiert (tabellenbewusster Textauszug oder Lesen des Seitenbildes), damit Spaltentitel nicht als Aussagen auftauchen und Zellen mit Platzhaltern («––») nicht verloren gehen. Eine Tabellenzeile ergibt höchstens eine Kernaussage mit Spaltenbezug.
  - Nachweis: Test mit einem synthetischen PDF mit Tabelle (Zeilenumbruch in der Zelle, Spalten Bezeichnung, Beschreibung, Preis).
  - _Anforderungen: 5.1–5.13_
- [x] 19.3 Prompt: Fragen bleiben Fragen, Optionen bleiben Optionen [Backend]
  - Der Kernaussagen-Prompt behandelt Fragen und offene Punkte als solche (nie als Antwort umformulieren, keine Aussage ohne Textbeleg) und führt Bedingungen mit (Option oder enthalten, Richtpreis oder Festpreis, Obergrenze oder inbegriffen); Zahlen, Einschränkungen («bis», «Mehraufwand nach Absprache») dürfen nicht entfallen.
  - Nachweis: WireMock-Szenarien mit einem synthetischen Dokument, das eine offene Frage und eine Option mit Preis enthält; die Erwartung prüft, dass keine Antwort erfunden und die Bedingung genannt wird.
  - Prompt-Injection-Schutz aus 14.1 bleibt unverändert.
  - _Anforderungen: 5.1–5.13_
- [x] 19.4 Abschnittsfehler sichtbar und wiederholbar [Backend] [Frontend]
  - «Ungültige Kernaussage im Abschnitt n verworfen» zählt, wie viele Aussagen der Abschnitt dadurch verlor; ein Abschnitt, der ganz oder überwiegend ausfällt, erscheint als Befund im Entwurf mit Knopf «Abschnitt neu verarbeiten» (nur dieser Abschnitt, Budget und Zeitgrenze wie 14.1).
  - Die Warnungen nennen Seite und Aussage statt nur einer laufenden Nummer.
  - Nachweis: Szenario mit WireMock (eine ungültige Antwort, danach gültige Wiederholung) und Angular-Test der Anzeige.
  - _Anforderungen: 5.1–5.13_
- [x] 19.5 Granularität und Vertraulichkeit [Backend]
  - Kennzahlen-, Persona- und Positionstabellen ergeben je Tabelle höchstens eine Gruppe von Aussagen statt einer Aussage je Zelle; Obergrenze und Gruppierung als Einstellung (Startwert aus der Messung).
  - Trägt ein Dokument einen Vertraulichkeitsvermerk («intern», «nicht für Dritte»), schlägt der Ingest die Vertraulichkeit des Dokuments entsprechend vor und die Wissensseiten dürfen nicht für Webseite oder Mitglieder freigegeben werden (Req 21.x bleibt massgebend).
  - Nachweis: Szenario mit einem synthetischen Dokument mit Vermerk «intern»; Prüfung der Quellenstufe im Entwurf.
  - Umsetzung 27.11.2026: Die Tabellen-Gruppierung ist konfigurierbar; der Startwert von einer Gruppe je Tabelle
    ist mit einer synthetischen zweizeiligen Kennzahlentabelle geprüft. Ein expliziter Vermerk «intern» im Volltext
    hebt die Quellenstufe im Ingest auf `INTERN`, setzt alle Seitenvorschläge auf `INTERN` und zeigt einen Hinweis,
    ohne archivierte Dokumentmetadaten zu ändern.
    Die vorhandene Freigabeprüfung für Webseiten verlangt weiterhin Quellen der Zugriffsstufe `oeffentlich` und
    Seiten auf Stufe `NORMAL`.
  - _Anforderungen: 5.1–5.13, 20.1, 21.1_
- [ ] 19.6 Wiederholung des Test-Ingests [QA] [Fabian]
  - Nach 19.1 bis 19.5 das Quelldokument des Befunds erneut ingestieren (lokal oder Stufe A, nur durch Fabian) und mit der Auswertung vom 26.11.2026 vergleichen: erwartet sind keine Aussagen mit Kopfzeilen-Auszug, keine Antworten auf offene Fragen, die Optionentabelle als Zeilen und kein Verlust ganzer Abschnitte. Ergebnis (nur Zahlen, keine Inhalte) in `docs/abnahme/wissen.md`.
  - _Abhängig von: 19.1–19.5_


## Welle 25 — Wissen je Mandant freischalten (Entscheid Fabian 28.11.2026, Requirement 22)
- [x] 25.1 Zustand, Kommando und Funktionsabfrage [Backend]
  - Changeset `db/public` (Standard nein, `urinet` ja), Port «Wissensfreischaltung», Kommando
    `archiv mandant wissen <code> [ein|aus]` mit Protokoll, `wissenVerfuegbar` in `GET /mandant/funktionen`;
    bestehende Tests schalten Wissen in den Testdaten ausdrücklich ein.
  - _Anforderungen: 22.1–22.4_
- [x] 25.2 Sperre in API, Chat, Suche und öffentlicher Schnittstelle [Backend]
  - _Anforderungen: 22.6–22.8_
  - _Abhängig von: 25.1_
- [x] 25.3 Keine KI-Läufe, Daten bleiben erhalten [Backend]
  - _Anforderungen: 22.9, 22.10_
  - _Abhängig von: 25.1_
- [x] 25.4 Oberfläche ausblenden, Einführung und Hilfe [Frontend]
  - Browser-Szenario mit zwei Mandanten (ein, aus) und axe.
  - _Anforderungen: 22.5_
  - _Abhängig von: 25.1_
- [x] 25.5 Folgeänderungen und Betriebsanleitung [Backend] [Infra]
  - Tabelle «Folgeänderungen» in design.md abarbeiten.
  - _Anforderungen: 22.2, 22.3_
  - _Abhängig von: 25.2–25.4_
- [ ] 25.6 Abnahme: ein- und ausschalten auf Stufe A [QA] [Fabian]
  - _Anforderungen: 22.2, 22.5, 22.10_
  - _Abhängig von: 25.5_

## Welle 38 — Folgeänderungen aus Spec 11 (OD-11)
- [x] 38.1 Steuerinteraktionen vom Analyse-Vorschlag ausschliessen [Backend] [Frontend] [QA]
  - Herkunft: Folgeänderung aus Spec 11, Entscheid Fabian 04.12.2026 (OD-11)
  - Aufrufe eines Steuerwerkzeugs in der Prüfung von `POST /wissensentwuerfe/analyse` ausschliessen und die Aktion «Als Analyse vorschlagen» für solche Gespräche ausblenden; Nachweis in `chat-analyse.feature` (`@req-12.4`, `@req-16.6`) und `chat.spec.ts`. Ohne persistierte Nachricht gilt die dauerhafte Gesprächsmarkierung `verlauf_vollstaendig = false`; damit werden vorsorglich auch alle früheren Antworten ausgeschlossen.
  - _Anforderungen: 12.4, 16.6_
  - Merge vor 32.2 erlaubt (Entscheid Fabian 04.12.2026); physische Löschung erst nach 32.2/32.3.

## Optionen
Optionale Aufgaben führen die Nummern von Spec 02 (`O.1`–`O.3`) fort. O.5 ist seit dem 18.11.2026 in den Plan übernommen (15.6 bis 15.8).

- [ ]* O.4 Wissensseiten für Verbandsmitglieder VHF/GSK [Backend]
  - öffentliche Schnittstelle und Chatbot (Spec 03) um freigegebene Seiten mit Hülle nur aus veröffentlichten `NORMAL`-Dokumenten erweitern; ändert Spec 03, 6.1
  - Spec 03 ergänzt (Spec 03, 3.7; 13.11.2026): Die Zugriffsstufe einer Seite wäre die höchste Stufe ihrer Hülle (drei Stufen); die Erweiterung wäre additiv im Vertrag `public-v1` (Spec 03, 11.3)
  - Entscheid Fabian (02.12.2026): O.4 bleibt optional und wird **nach dem Stichtag** neu beurteilt.
- [ ]* O.5 Import eines OKF-Bundles als Entwurf [Backend] — **übernommen in 15.6 bis 15.8 (Entscheid Fabian 18.11.2026, Requirement 19)**; nicht als Option umsetzen
  - z. B. ein bestehendes LLM-Wiki; Quellen ohne Archivdokument werden als Befund `QUELLE_UNBEKANNT` markiert (Zuordnung über SHA-256, 19.13, 19.14)
- [ ]* O.6 Wissenswerkzeuge im MCP-Server (O.3) [Backend] — **entfällt (folgt aus Spec 02, O.3, Entscheid 18.11.2026)** (nicht umsetzen)

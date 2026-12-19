# Implementation Plan — 02 Abgleich und Chat

Voraussetzung: Gate Phase 1 erfüllt, Spec 02 auf `main` gemergt. Ausnahme: Welle 6 (6.1, 6.3–6.6; 6.6 ergänzt 14.11.2026) wird vor Gate Phase 1 entwickelt (entschieden von Fabian am 13.11.2026, Fokus auf Funktionen für die Benutzer); Gate Phase 1 bleibt Bedingung für den produktiven Betrieb mit echten Belegen (Spec 01, Req 16.17), nicht für die Entwicklung. Welle 7 (7.1–7.4) wird ebenfalls vor Gate Phase 1 entwickelt (entschieden von Fabian am 14.11.2026, Priorität Chat-Funktionen); Gate Phase 1 bleibt Bedingung für den produktiven Betrieb mit echten Belegen (Spec 01, Req 16.17). Welle 10 (10.1–10.4, Chat-Bewertung, Requirement 15) wird ebenfalls vor Gate Phase 1 entwickelt (entschieden von Fabian am 22.11.2026, wie Welle 6 und 7); Gate Phase 1 bleibt Bedingung für den produktiven Betrieb mit echten Belegen (Spec 01, Req 16.17). 9.1 bleibt an Gate Phase 1 gebunden. Vertrag und Entscheide für 7.1–7.4: design.md, «Chat-Agent (`ki/chat`)», «Vertrag Welle 7». Wellen, Rollen und Gates wie in
`docs/umsetzungsplan.md`; Arbeitsweise (ein Branch und PR je Aufgabe) nach `CLAUDE.md`.
Welle 8 (AbaNinja) **entfällt** (Konzept-Entscheid E1 = nein, vorgeschlagen 15.11.2026, entschieden mit dem Merge des Spec-PR); die
Werkzeuge melden dauerhaft «Zahlstatus unbekannt». Optionale Aufgaben sind mit `*` markiert.
Jede Aufgabe liefert für ihre Anforderungen Cucumber-Szenarien mit `@req-<x.y>` (ausser bei Nachweis-Vermerk)
und erfüllt die Definition of Done aus `tech.md`.

## Welle 6 — E-Mail, Embeddings, Export (parallel)

- [x] 6.1 E-Mail-Eingang [Backend]
  - `integration_mail`, `mail_eingang`; `MailPoller` (Angus Mail, IMAP TLS), Zulassungsliste, Ordner `Archiviert`/`Quarantaene`, Idempotenz über Message-ID
  - Mail ohne Anhang → `.eml` + PDF aus Text (PDFBox) → normale Verarbeitung bis in den Eingangskorb, Dublettenprüfung wie Upload
  - Szenarien `@req-1.x` mit GreenMail
  - Schwelle `archiv.mail.eingebettet-ab` = 100 KiB (Startwert, bestätigt von Fabian am 15.11.2026: vorgeschlagen 15.11.2026, entschieden mit dem Merge des Spec-PR; ein eingebettetes Bild ab dieser Grösse ist ein Anhang, kleinere gehören zum Text, siehe design.md «E-Mail-Eingang»)
  - _Anforderungen: 1.1–1.6_

- [ ] 6.2 Postfach `archiv@urinet.ch` einrichten [Fabian]
  - Postfach bei Infomaniak anlegen, Ordner erstellen, Zulassungsliste (eigene Adressen) pflegen
  - Stand 13.11.2026: Postfach `archiv@urinet.ch` von Fabian bei Hostpoint angelegt, nicht bei Infomaniak (entschieden von Fabian; Hostpoint ist Schweizer Anbieter, die Mails bleiben in der Schweiz, Spec 01, Req 16.7). IMAP-Server, Benutzer und Passwort sind Konfiguration bzw. Secret, nie im Repo. Offen: Ordner `Archiviert`/`Quarantaene` anlegen, Zulassungsliste, Zugangsdaten im Archiv hinterlegen (nach 6.1)
  - Zugangsdaten nie ins Repo; Ablage gemäss design.md (verschlüsselt in `integration_mail`, Schlüssel aus `/run/secrets/`)
  - _Anforderungen: 1.1, 1.4_

- [x] 6.3 Chunks und Embeddings [Backend]
  - Liquibase-Changeset (`db/mandant`) `chunk` mit `halfvec(<dim aus Spike>)` + HNSW; `Chunker`; `EmbeddingService`; Auftrag `EMBEDDING` nach Archivierung; Nachberechnung `EMBEDDING_ALLE`
  - Spec 03 ergänzt: `chunk.seite_von`/`seite_bis` aus den Seitentrennern über `Seitentext.von` (Spec 04), `null` ohne Trenner oder bei abweichender Seitenzahl (Spec 03, Req 5.7; Aufgabe 11.13)
  - Der Embedding-Port wählt Adapter oder Stub über den Schalter `archiv.ki.embedding-stub` (Standard `${archiv.ki.stub}`, im Profil `lokal` `true`; Spec 01, Aufgabe 1.11)
  - _Anforderungen: 2.1, 2.4_

- [x] 6.4 Hybridsuche [Backend]
  - Erledigt (PR #139): `HybridSuche` mit `RerankerPort` (Adapter `InfomaniakReranker`, Stub über `archiv.ki.reranker-stub`), `EmbeddingPort.einbettenFrage` und `VektorSuchePort` (`PanacheVektorSuche`, `hnsw.ef_search` 100, `iterative_scan`); Zeitgrenzen `archiv.suche.embedding-zeitgrenze` 1 s und `archiv.suche.reranker-zeitgrenze` 1.5 s; Modus `hybrid` in `GET /dokumente`, ohne `modus` Volltext; `ki_verbrauch` Zweck `SUCHE`; lokal p95 110 ms für die Datenbankteile mit 5'000 Dokumenten, Messung auf Stufe B offen; kein Changeset
  - `HybridSuche` (Volltext + Vektor + RRF + Reranker), Rückfall auf Volltext mit `degradiert`, Modus `hybrid` in `GET /dokumente`
  - Spec 03 ergänzt: `HybridSuche` gibt je Dokument den besten Chunk (Nummer und Seitenbereich) mit (Spec 03, Req 5.7; Aufgabe 11.13)
  - Der Reranker-Port wählt Adapter oder Stub über den Schalter `archiv.ki.reranker-stub` (Standard `${archiv.ki.stub}`, im Profil `lokal` `true`; Spec 01, Aufgabe 1.11)
  - Vertraulichkeits- und Mandantenszenarien nach der Rechtematrix (Spec 01, 2.6); lokaler Teil-Lasttest p95 ≤ 2 s mit 5'000 synthetischen Dokumenten, der 50'000-Dokumente-Nachweis mit echten Modellen erfolgt auf Stufe B in Aufgabe 5.11 über `tools/last/suche.py --modus hybrid --grenze 2`
  - Ergänzt 14.11.2026 (entschieden von Fabian, Req 2.7, 2.8): Modus `hybrid` mit höchstens 30 Treffern ohne Gesamtzahl und ohne Blättern, Modus `volltext` unverändert, Rückfall in derselben Form mit `degradiert` (design.md «Hybrid als Standard in der Web-App»); `ki_verbrauch` mit Zweck `SUCHE` je Aufruf von Embedding-Modell und Reranker, kein Limit; Zweck im Kommentar zu `ki_verbrauch` in Spec 01 design.md nachtragen
  - _Anforderungen: 2.2, 2.3, 2.5, 2.6, 2.7, 2.8_

- [x] 6.6 Hybridsuche als Standard in der Web-App [Frontend]
  - Erledigt (PR #152): `wirksamerModus` und Modus in jeder Anfrage, Umschalter «Volltext», Hinweis bei `degradiert`, Anzeige ohne Gesamtzahl und Blättern; Attrappe nach dem Vertrag von 6.4, `BrowserBackendTest` mit Dev-Stubs für Embedding und Reranker; Browser-Szenarien `hybridsuche-pwa.feature` und `hybridsuche-attrappe-pwa.feature` (`@req-2.7`)
  - Herkunft: Spec-Erweiterung, entschieden von Fabian am 14.11.2026 («Hybrid wird Standard»); Nummer 6.6 als nächste freie der Welle 6
  - Suchseite `/suche` (Spec 01 design.md, Frontend): jede Suche mit Suchbegriff sendet `modus=hybrid` und zeigt höchstens 30 Treffer ohne Gesamtzahl und ohne Blättern; Umschalter «Volltext» als ausdrücklicher Modus mit dem bisherigen Verhalten (Sortierung, Blättern, Gesamtzahl); ohne Suchbegriff und bei Sortierung nach Datum Volltext; bei `degradiert` Hinweis «nur Volltext» mit Wechsel in den Modus Volltext
  - Browser-Szenarien `@req-2.7` (hybrid, Volltext, Rückfall bei Ausfall des Rerankers)
  - _Anforderungen: 2.7_
  - _Abhängig von: 6.4; Spec 01: 4.10 (Suchseite und Browser-Szenarien der Suche)_

- [x] 6.5 Jahresexport [Backend] [Frontend]
  - Auftrag `EXPORT_JAHR`, ZIP stromweise (nur `ARCHIVIERT`, `pdfa_fehlt` mit Original), `belegliste.csv`, `pruefsummen.sha256`, Manifeste, Dateinamensmuster, Protokoll, E-Mail ohne Inhalte; S3-Lebenszyklus 7 Tage
  - Seite «Export» nur für `inhaber`/`treuhaender`, sonst 403
  - _Anforderungen: 7.1–7.6_

## Welle 7 — Chat-Agent

- [x] 7.1 Werkzeuge [Backend]
  - Erledigt 15.11.2026 (PR #145, #152, #161, #177): `dokumente_suchen`, `dokument_zeigen`, `fristen`, `kennzahl`, `offene_posten` und `vollstaendigkeit`; Hybridsuche mit Volltext-Rückfall und Fundstellen; Mandanten- und Sichtfilter auch in Summen, Anzahlen und Lücken. `ReqAbdeckungTest` grün; Umsetzungsvermerke in design.md «Umsetzung (Aufgabe 7.1, Teil a)» und «Umsetzung (Aufgabe 7.1, Teil c, 14.11.2026)».
  - Nachweis der Unterpunkte (15.11.2026): Werkzeuge je Datei `backend/src/test/resources/features/chat/*.feature` (u. a. `vollstaendigkeit.feature` mit zwei Mandanten und den Rollen `inhaber`, `treuhaender`, `geschaeftsstelle`, `mitarbeiter`); Sichtfilter in Summen, Anzahlen und Lücken in `vollstaendigkeit.feature` und `agent.feature`; die Spec-01-Ergänzung (Suche ohne Dateinamen) in design.md «Umsetzung 4.10».
  - `ArchivWerkzeuge` mit `dokumente_suchen`, `dokument_zeigen`, `kennzahl`, `offene_posten`, `fristen`, `vollstaendigkeit`; Mandant/Benutzer aus Kontext; Sichtbarkeitsfilter nach Rechtematrix (Spec 01, 2.6) auch in Summen, Anzahlen und Lücken
  - je Werkzeug Szenarien mit zwei Mandanten und den Rollen `inhaber`, `mitarbeiter`, `treuhaender`
  - Spec 01 ergänzt: Suche ohne Dateinamen (`mitDateiname=false`, Spec 01, Req 3.13) braucht einen Index oder Vorfilter: `ts_filter(volltext_tsv, '{a,b,c}')` nutzt den GIN-Index nicht und durchsucht sonst alle Dokumente des Mandanten (Spec 01, design.md, «Umsetzung 4.10»; Review #104); `dokumente_suchen` ist der erste Konsument dieser Variante
  - Nachtrag (PR #212, Nachprüfung Chat 16.11.): Randfälle der Werkzeug-Texte gehärtet (Rahmenmarker mit Unicode-Leerraum, Metadatenkopf im Dokumenttext, einheitliche Normalisierung der Kontaktnamen über `DokumentZeigen.einzeilig`, Vorzeichen nach Rundung, Partnerhinweis bei zu langem Namen), Tests `DokumentZeigenRandfaelleTest`, `DokumentDatenRandfaelleTest`, `WerteformatRandfaelleTest`; Details in design.md, «Vertrag Welle 7». Kürzungshinweis in `dokument_zeigen` (Entscheid Fabian 16.11.2026: ja; erledigt in PR #213): bei mehr als 4'000 Zeichen kommen `inhaltGekuerzt`, `inhaltZeichen` und `inhaltHinweis`; Details in design.md («Nachtrag Kürzungshinweis 16.11.»), Szenario `@chat-inhalt-gekuerzt` in `werkzeuge.feature`
  - _Anforderungen: 3.1–3.6, 5.1, 5.2_

- [x] 7.2 Agent und Systemprompt [Backend]
  - `ArchivAgent` (LangChain4j, Tools, Gesprächsspeicher 10 Nachrichten), Systemprompt gemäss design.md, Betragsformat, Datenbasis, «kein Beleg gefunden»
  - Prompt-Injection-Test mit präpariertem Dokument
  - Erledigt 14.11.2026 (PR #160; design.md «Umsetzung (Aufgabe 7.2, 14.11.2026)»): `ChatModell` (streamend, `archiv.ki.chat.*`), `ArchivAgent` mit `ToolProvider` je Anfrage, `ChatSystemPrompt`, Kennzeichnung der Dokumenttexte, Verbrauch `CHAT` je Modellaufruf, `LangChain4jChatAgent` statt `ChatNichtVerfuegbar`. Streaming-Weg: durchgehendes Streaming mit Tool-Calls (gegen WireMock belegt). Nicht automatisiert prüfbar und vor 9.1 manuell nachzuweisen (Fabian): Verhalten des echten Modells (Streaming mit Tool-Calls bei Mistral-Small-4, `usage` im Stream, Zeit bis zum ersten Text, Injection-Frage, Betragsformat). Das Szenario `@req-3.2` (Zahl aus `kennzahl`) ist mit dem Stand von 7.1b dabei; die Spec-05-Ergänzung von 4.2 (`vollstaendigkeit`) folgt mit 7.1c
  - _Anforderungen: 3.7, 4.2, 5.3_

- [x] 7.3 Chat-Schnittstelle [Backend]
  - `POST /chat` als SSE (`werkzeug`, `text`, `quellen`, `fertig`, `fehler`), Speicherung `chat_gespraech`/`chat_nachricht`, Löschung nach 12 Monaten, Rate-Limit 100/h
  - Erledigt 14.11.2026 gegen den Port `ChatAgentPort` mit Dev-Stub bzw. `ChatNichtVerfuegbar` (design.md «Umsetzung (Aufgabe 7.3, 14.11.2026)»); der echte Agent folgt mit 7.2 und ersetzt nur den Adapter. Nachweis 3.8 hier mit dem Streaming-Szenario, p95 ≤ 10 s mit echtem Modell in 9.1
  - _Anforderungen: 3.8, 4.1, 5.4, 5.5_

- [x] 7.4 Chat-Oberfläche [Frontend]
  - Chat-Seite mit Streaming, Werkzeug-Hinweis, Quellen-Chips (öffnen Dokument), letzte 20 Gespräche; 375 px
  - Erledigt 14./15.11.2026 (PR #147 Seite gegen Attrappe, PR #172 Menüpunkt «Chat» und Durchstich gegen das echte Archiv mit WireMock als Sprachmodell; design.md «Umsetzung (Aufgabe 7.4, Teil b, 15.11.2026)»). Offen bleibt der Nachweis mit dem echten Modell in 9.1 (Gate Phase 1)
  - _Anforderungen: 4.3, 6.1–6.3_

## Welle 8 — AbaNinja (entfällt, Entscheid 15.11.2026: kein Abo, E1 = nein)
Alle Aufgaben dieser Welle bleiben stehen, damit die Nummern stabil sind und der Entscheid nachvollziehbar ist; sie werden nicht umgesetzt und nicht abgehakt. Die Requirements 8–12 gelten damit als nicht umgesetzt (Vermerk in `requirements.md`). Die Abdeckungsprüfung (Req 16.14) zählt nur abgehakte Aufgaben und bleibt davon unberührt.

- [ ] 8.1 Entscheid E1 und Zugang [Fabian] — **entfällt, Entscheid 15.11.2026**
  - Entschieden von Fabian: Kein Abo «Basic», E1 = nein (vorgeschlagen 15.11.2026, entschieden mit dem Merge des Spec-PR); es wird kein API-Token erstellt
  - Abo «Basic» abschliessen, API-Token mit minimalen Scopes erstellen (Adressen, Dokumente lesen, Webhooks), Konto-UUID notieren; Token nie ins Repo
  - _Anforderungen: 8.1_

- [ ] 8.2 API-Spike und Client [Backend] — **entfällt, Entscheid 15.11.2026**
  - Endpunkte, Paging, Webhook-Echtheitsprüfung und Rate-Limits aus docs.abaninja.ch in `docs/spikes/abaninja-api.md`
  - `AbaNinjaClient` hinter Driven Port mit Dev-Stub, `integration_abaninja` (AES-GCM, Schlüssel aus `/run/secrets/archiv_data_key`), Verbindungstest, Backoff
  - _Anforderungen: 8.2, 8.3, 8.4_

- [ ] 8.3 Abgleich Kontakte [Backend] — **entfällt, Entscheid 15.11.2026**
  - `AbaNinjaSync` Adressen → Kontakte (UUID → E-Mail → Name+PLZ), CSV-Felder erhalten, Liste «Kontakte prüfen»
  - _Anforderungen: 9.1–9.3_

- [ ] 8.4 Rechnungen und Lieferantenbelege [Backend] — **entfällt, Entscheid 15.11.2026**
  - `belegnummer_alias` mit Startwerten; Status/`bezahlt_am` übernehmen (Systemänderung, protokolliert); fehlende PDFs in den Eingangskorb; Lieferantenbelege verknüpfen oder erfassen
  - Test: das Archiv ruft nie schreibende Zahlungs-Endpunkte auf
  - _Anforderungen: 8.5, 10.1–10.3, 11.1, 11.2_

- [ ] 8.5 Webhooks [Backend] — **entfällt, Entscheid 15.11.2026**
  - `POST /webhooks/abaninja/{mandant}`, Echtheitsprüfung, Idempotenz, 202 ≤ 1 s, Nachholen im Tagesabgleich
  - _Anforderungen: 12.1–12.4_

- [ ] 8.6 Verwaltungsseite AbaNinja [Frontend] — **entfällt, Entscheid 15.11.2026**
  - Verbindung erfassen/testen, letzter Abgleich, Fehler, Alias-Tabelle, Liste «Kontakte prüfen»
  - _Anforderungen: 8.3, 9.3, 10.1_

## Welle 9 — Abnahme Phase 2

- [ ] 9.1 Chat-Prüfliste [Fabian] [QA]
  - Gerüst erledigt (PR #156, 14.11.2026): Schema `abnahme/chat-pruefliste.schema.json` mit Schematest, `ChatPrueflisteIT` (Handlauf, nie in der CI) mit Fake-Server-Test, Vorlage `docs/abnahme/phase2.md`, Anleitung in `backend/README.md`; offen bleiben `chat-pruefliste.yaml` mit den 20 Fragen und der Lauf (Req 13.1, 13.2) bei Fabian
  - `chat-pruefliste.yaml` mit 7 Beispielfragen + ≥ 13 weiteren, erwartete Antworten und Quellen – nur unter `ARCHIV_GOLDEN_DIR`, nicht im Repo; im Repo nur Schema und Test `ChatPrueflisteIT`
  - Lauf manuell gegen den Produktivbestand, nie in der CI; Bericht in `docs/abnahme/phase2.md` nur mit Fragen-Nr. und Ergebnis, ohne Inhalte
  - Messung Req 3.8: Zeit von der Anfrage bis zum ersten `text`-Ereignis (Server-Log oder Lauf der Prüfliste), p95 ≤ 10 s mit dem echten Modell; im Bericht nur das Ergebnis, ohne Inhalte
  - **Gate Phase 2:** alle 7 Beispielfragen und ≥ 18 von 20 richtig mit Quelle
  - _Anforderungen: 3.8, 13.1, 13.2_


## Welle 10 — Bewertung von Chat-Antworten (Entscheid Fabian 21.11.2026, Requirement 15)
- [x] 10.1 Bewertung speichern und Rechtematrix A24 [Backend]
  - Changeset `chat_bewertung`, REST `PUT/DELETE/GET /chat/nachrichten/{id}/bewertung`, Grenze, Textbereinigung, Mandantentrennung, Recht A24 in der Rechtematrix; Szenarien `@req-15.2` bis `@req-15.4`.
  - _Anforderungen: 15.2, 15.3, 15.4, 15.5_
  - _Abhängig von: 7.3_
- [x] 10.2 Oberfläche Sterne und Hinweis [Frontend]
  - Sterne, Grundauswahl, Freitext, Datenschutzhinweis; Anleitung `chat.md` und Hilfe-Katalog nachziehen; Browser-Szenario, axe, `npm run pruefe:gestaltung`.
  - _Anforderungen: 15.1, 15.9_
  - _Abhängig von: 10.1, 7.4_
- [x] 10.3 Auswertung, Export und Schwärzung [Backend] [Frontend]
  - Auswertung und ZIP-Export mit `schema.json`, README, `modus`, Schwärzung und Step-up; A24-Seite, Anleitung, Protokoll `CHAT_BEWERTUNG_EXPORT` und Browser-Szenarien.
  - _Anforderungen: 15.5, 15.6, 15.7, 15.8, 15.10_
  - _Abhängig von: 10.1, Spec 06: 19.10 (Step-up)_
- [x] 10.4 Isolations- und Abnahmetests [QA]
  - Fremdes Gespräch (404), Rechte (A24, Geschäftsstelle, API-Token), Schwärzung mit allen Mustern, 5'000 Zeilen, Löschung nach 12 Monaten, Schematest; ergänzt Welle 9.
  - _Anforderungen: 15.11_
  - _Abhängig von: 10.3_
  - Nachweis 24.11.2026: `chat-schnittstelle.feature` deckt Anfrage, Verlauf und fremde Gespräche mit zwei Mandanten ab;
    `chat-auswertung.feature` prüft den Export ohne fremde Mandantendaten, die Grenze 5'000/5'001 und 403 beim Lesen/Export
    für Rollen, API-Token und Webseiten-Schlüssel. `chat-bewertungen.feature` prüft fremde Gespräche (404) und Löschung
    nach 12 Monaten. Schwärzung aller Muster und Schema sind durch `SchwaerzungTest` und `ChatBewertungAuswertungTest`
    belegt. Nachtrag 25.11.2026: Die vier Rating-/Auswertungs-Features führen zusätzlich `@req-15.11` als Zuordnung der
    Kriterienabdeckung.

## Welle 37 — Folgeänderungen aus Spec 11 (OD-5, OD-11)
- [x] 37.1 Jahresfreigabe und Schutz der Steuerinteraktionen [Backend] [QA]
  - Herkunft: Folgeänderung aus Spec 11, Entscheid Fabian 04.12.2026 (OD-5 bzw. OD-11)
  - Jahresfreigabe des Treuhänders im Privatmandanten beim Jahresexport und bei Status/Download prüfen; Steuerwerkzeug-Durchgänge nicht im Gesprächsverlauf persistieren und nicht in Bewertungsexport oder Wissensbasis-Vorschlag übernehmen; Datenschutzhinweis zu Bewertungen entsprechend präzisieren
  - Backend-Schutz vor Persistenz, Bewertungsexport und Wissensbasis-Vorschlag ist umgesetzt. Entscheid Fabian 06.12.2026 (Auftrag I371): Eine Bewertung der nicht persistierten Steuerantwort speichert nur Bewertung und Metadaten; im Export erscheinen nur Zähler und Kennzeichen. Die Jahresfreigabe ist mit 33.3 integriert und mit positiven, fehlenden und widerrufenen Freigaben getestet; der Datenschutzhinweis nennt nun ausdrücklich den Ausschluss aus Gesprächsverlauf und Bewertungsexport.
  - Entscheid Fabian 07.12.2026 (Spec 11, OD-13): Auswahl nach dem Steuerjahr der bestätigten Markierung, Zeitraum 01.01.–31.12.; Req 7.7 entsprechend geändert. Export des Treuhänders im Privatmandanten ist mit `jahresexport.feature` und `JdbcExportBelegeTest` belegt (Beleg mit Datum im Vorjahr und Steuerjahr N erscheint im Export N, nicht im Export des Vorjahres).
  - _Anforderungen: 5.4, 6.1, 7.1, 7.7, 15.3, 15.6, 15.9_
  - OD-13 ist mit `jahresexport.feature` und `JdbcExportBelegeTest` belegt. `chat-freischaltung-pwa.feature` belegt 6.1 und 15.9 gegen das echte Archiv mit simuliertem Sprachmodell; Gesprächsliste und Analysevorschläge prüfen ergänzend `chat-schnittstelle.feature` und `wissen/chat-echt.feature`.
  - Merge vor 32.2 erlaubt (Entscheid Fabian 04.12.2026); physische Löschung erst nach 32.2/32.3.

## Welle 38 — Sammelpostfach, Mandant aus dem bestätigten Absender (Requirement 16)
- [x] 38.1 Sammelpostfach und Zuordnung nach bestätigtem Absender [Backend] [QA]
  - Herkunft: Auftrag Fabian 18.12.2026; geändert 18.12.2026 (Entscheid Fabian: Absender bestimmt den Mandanten, Betreff
    nur Gegenprobe); Requirement 16.1–16.5, 16.7, 16.8 (Teil Backend)
  - Konfiguration des Sammelpostfachs und globale Zulassung `public.mail_absender` im Schema `public` (verschlüsseltes
    Passwort wie `integration_mail`), Admin-Kommando `archiv mail sammelpostfach einrichten|abschalten`; additives
    Changeset **235** vormerken, Nummer bei Umsetzung erneut prüfen. Abruf, Zuordnung über den bestätigten Absender,
    Gegenprobe Betreff, Quarantäne-Gründe, Übergabe an die bestehende Verarbeitung im Zielmandanten, Message-ID über alle
    Mandanten eindeutig. Die vorbereitete `BetreffZuordnung` aus PR #1531 dient nur noch der Gegenprobe.
  - GreenMail-Szenarien nach 16.8 (Teil Backend) mit `@spec-02 @req-16.x`; Mandantentrennung im Tag-Verbund
    `MandantenIsolationIT`.
  - _Anforderungen: 16.1, 16.2, 16.3, 16.4, 16.5, 16.7, 16.8_
  - _Abhängig von: Requirement 1 (umgesetzt)_
  - Umsetzung und Backend-Nachweis abgeschlossen; keine Oberflächen- oder REST-Endpunkte (38.2).

- [x] 38.2 Zulassungsliste in den Mandanten-Einstellungen [Backend] [Frontend] [QA]
  - Herkunft: Auftrag Fabian 18.12.2026; Requirement 16.6, 16.8 (Teil Einstellungen)
  - REST-Endpunkte für Lesen, Hinzufügen und Entfernen (nur Rolle Inhaber), Protokolleintrag; Bereich «E-Mail-Eingang» in
    den Mandanten-Einstellungen nach den Gestaltungsregeln; Benutzeranleitung nachführen.
  - Browser-Szenarien für Inhaber und Geschäftsstelle (403), Validierung der Adresse, Höchstzahl, Ablehnung einer
    fremd zugeordneten Adresse ohne Nennung des Mandanten; UI-Abnahme 375/1280 px, hell/dunkel, axe.
  - _Anforderungen: 16.6, 16.8_
  - _Abhängig von: 38.1_

- [x] 38.3 Sammelpostfach einrichten und umstellen [Fabian] [Infra]
  - Nach Deploy von 38.1/38.2: Postfach des Mandanten `urinet` abschalten, Sammelpostfach mit derselben Adresse einrichten,
    Zulassungslisten beider Mandanten in den Einstellungen pflegen. DMARC-Eintrag für `urinet.ch` anlegen, falls Absender
    dieser Domain zugelassen werden. Je Mandant eine synthetische Testmail; Ergebnis ohne Inhalte festhalten.
  - _Anforderungen: 16.1, 16.3_
  - Abgenommen von Fabian am 18.12.2026: Mandantenpostfach `urinet` abgeschaltet, Sammelpostfach eingerichtet, Absender
    beider Mandanten in den Einstellungen gepflegt, DMARC für `urinet.ch` aktiv. Je Mandant eine synthetische Testmail
    archiviert; eine Testmail mit dem Code des anderen Mandanten im Betreff landete in der Quarantäne. Nachweis
    ausserhalb des Repos.
  - Restrisiko R1531-S3 (mittel) von Fabian am 18.12.2026 angenommen, solange nur die beiden bestehenden Mandanten das
    Sammelpostfach nutzen; vor jedem weiteren Mandanten neu entscheiden.
  - _Abhängig von: 38.1, 38.2_

## Optionen
Optionale Aufgaben tragen die Nummern `O.<n>` (ohne Welle), damit sie nicht mit den Aufgaben 10.x von Spec 03 kollidieren. Spec 04 belegt die Nummern O.4–O.6.

- [ ]* O.1 Eigene Rechnungen nach AbaNinja importieren (I4) [Backend] — **entfällt, Entscheid 15.11.2026** (setzt AbaNinja voraus)
  - Generator-Dokumente der Art Ausgangsrechnung per PDF-Import an AbaNinja senden, AbaNinja-UUID speichern
- [ ]* O.2 Bankbewegungen für «bezahlt am» (I5) [Backend] — **entfällt, Entscheid 15.11.2026** (setzt AbaNinja voraus; bestätigt von Fabian am 16.11.2026)
- [ ]* O.3 MCP-Server für Claude (C3) [Backend] — **entfällt, Entscheid 18.11.2026** (nicht umsetzen)
  - Werkzeuge aus 7.1 als MCP-Server (nur lesend), Token pro Benutzer, gleiche Schutzregeln
  - Status: **entfällt (Entscheid Fabian 18.11.2026)**. Nach Entscheid 1 vom 17.11.2026 (keine Weitergabe von Archivinhalten an Cloud-Modelle) gibt es heute keinen zugelassenen MCP-Client; O.3 und Requirement 14 entfallen wie O.1/O.2, nicht umsetzen. Der Entwurf in design.md («Entwurf O.3») bleibt als Notiz für den Fall, dass ein nach `tech.md` zugelassener Modell- oder MCP-Client entschieden wird (dann neuer Entscheid und neue Aufgabe)
  - _Anforderungen: 14.1–14.11_

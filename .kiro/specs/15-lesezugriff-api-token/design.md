# Design Document — 15 Lesezugriff per API-Token
## Status und Umfang
Entwurf vom 22.12.2026 auf Auftrag von Fabian. Die Entscheide OD-1 bis OD-12 sind von
Fabian am 22.12.2026 getroffen ([Entscheidvorlage](entscheidvorlage.md), Aufgabe 49.1); dieses
Design ist danach nachgeführt. Die Folgen der Entscheide, die von der Empfehlung abweichen, stehen
im Abschnitt «Sicherheitsfolgen der Entscheide».

Ziel: Ein Token mit Scope `lesen`, je Mandant, mit Ablauf, widerrufbar, das die bestehenden lesenden
Endpunkte der App erreicht und dabei dieselben Sichtbarkeits- und Protokollregeln durchläuft wie
der Inhaber. Kein eigener Lesepfad, kein eigener Datenzugriff; KI nur in der hybriden Suche.

## Entscheide (22.12.2026)
| OD | Entscheid Fabian | gegenüber Empfehlung |
| --- | --- | --- |
| OD-1 Erreichbarkeit | nur im Tailnet | wie empfohlen |
| OD-2 Sichtbarkeit | alles wie Inhaber, einschliesslich `PERSONAL`; keine Lesestufe je Token | abweichend |
| OD-3 Umfang | Suche, Metadaten, Datei (`pdfa`/`original`), Dokumentarten über bestehende Endpunkte | wie empfohlen |
| OD-4 Suchmodus | Volltext und hybrid | abweichend |
| OD-5 Dateien | Stream über die API | wie empfohlen |
| OD-6 Ablauf | Pflicht, höchstens 1 Jahr | wie empfohlen |
| OD-7 Protokoll | wie Benutzer, dazu `SUCHEN` mit Trefferzahl ohne Suchbegriff | wie empfohlen |
| OD-8 Dokumentstatus | auch Eingangskorb, nicht nur archivierte Dokumente | abweichend |
| OD-9 Privatmandant | voll lesbar, ohne Ausblendung | abweichend |
| OD-10 Chat und Wissensbasis | ausgeschlossen | wie empfohlen |
| OD-11 Ausstellung | Betreiber-Kommando und zusätzlich Verwaltung durch den Inhaber | abweichend |
| OD-12 Grenzen | wie die Lese-Schlüssel der Webseiten-Schnittstelle (Startwerte übernehmen) | abweichend |

**Entscheid Fabian 25.12.2026:** Der Scope `lesen` erhält zusätzlich den feldbeschränkten Endpunkt
`GET /api/v1/kontakte/treffer?suche=<text>`. Er liefert ausschliesslich die Trefferfelder aus Requirement 3.7,
unter denselben Mandanten-, Tailnet-, Suchgrenzen- und Protokollregeln wie die übrigen Lese-Endpunkte.
Diese enge Freigabe ändert nicht den Ausschluss von Kontaktänderungen und sonstigen Kontakte-Endpunkten.

## Bestandsaufnahme (Ausgangsbestand vor Spec 15)
Die linke Spalte hält den Bestand vor der Umsetzung von Spec 15 fest; die beschlossene Umsetzung und der aktuelle
Codezustand stehen in den Abschnitten «Umsetzung».

| Baustein | Bestand vor Spec 15 und Fundstelle | Folge für Spec 15 |
| --- | --- | --- |
| Token-Scopes | `ApiTokenScope` kennt `GENERATOR`, `IMPORT`, `WEBSEITE_LESEN`, `WEBSEITE_ERFASSUNG`; jeder Scope trägt eine Identitätsrolle `api-token:<code>` für `@RolesAllowed`. Spec 01, 2.5 und ADR-009 (Req 2.5) legen fest: Token nur an den Endpunkten ihres Scopes, sonst 403. | Neuer Wert `LESEN` mit Rolle `api-token:lesen`. Keine Keycloak-Rolle; Sichtbarkeit wie `inhaber` (unten). |
| Scope-Freischaltung | `@ErlaubtScope` an der Methode, zusätzlich zu `@ErfordertAktion`; `EndpunktWaechterTest` erlaubt die Annotation nur an einer festen Liste von Endpunkten. `@ErlaubtScope` nimmt heute genau einen Scope an. | Liste um die Lese-Endpunkte erweitern; die Annotation muss mehrere Scopes zulassen oder eine eigene `@ErlaubtLesen` erhalten (technische Wahl in 50.1). |
| Ausstellung | `TokenKommando` (`archiv token erstellen <mandant> <name> <scope>`) gibt den Klartext einmal aus; `ApiTokenResource` (A14, nur `inhaber`) erstellt Tokens in der Verwaltung, Klartext nur in der Antwort des Anlegens, mit optionalem `gueltig_bis` (Option O.7, höchstens fünf Jahre). | Kommando und A14 für `lesen` erweitern: Ablauf Pflicht (≤ 1 Jahr), Halter, Bestätigung in der App, Protokolleintrag (OD-11). |
| Prüfung und Widerruf | HMAC-SHA-256 mit Pepper aus Secret-Datei (`docs/geheimnisse-rotieren.md`); `TokenWiderruf`, `JdbcTokenWiderruf`, `TokenWiderrufAufraeumer`; Ablauf ergibt 401 `NICHT_ANGEMELDET` (O.7). Webseiten-Schlüssel haben einen kurzen Prüf-Cache und zählen fehlgeschlagene Prüfungen je Quellpräfix (ADR-014). | Wiederverwenden. Für `lesen` kein Prüf-Cache, damit Widerruf und Ablauf sofort wirken; Fehlversuche wie bei den Webseiten-Schlüsseln zählen. |
| Suche | `SucheResource` `GET /api/v1/dokumente`, `@ErfordertAktion(A2)`; Volltext mit Filtern, `seite`/`groesse` (1–100), Modus `hybrid` mit Embedding und Reranker, höchstens 30 Treffer ohne Blättern, Verbrauch mit Zweck `SUCHE` (Spec 02, 2.8). | Für `lesen` freischalten, beide Modi (OD-4); Grenzen der Suche wie bei Lese-Schlüsseln (OD-12). |
| Metadaten | `DokumentResource` `GET /api/v1/dokumente/{id}`, A2, protokolliert `ANZEIGEN`. | Freischalten; Felder wie für den Inhaber. |
| Datei | `DokumentResource` `GET /api/v1/dokumente/{id}/datei` mit `variante` (`pdfa`, `original`, `arbeitsfassung`) und `ansicht`; Standard ist eine vorsignierte Adresse (≤ 5 Minuten, Spec 01, 14.6), für den Treuhänder im Privatmandanten ein geschützter Stream; protokolliert `HERUNTERLADEN`. | Freischalten für `pdfa` und `original` (OD-3), immer als Stream (OD-5), denselben Stream-Weg wie beim Treuhänder nutzen. |
| Webseiten-Schnittstelle | `/public/v1` (ADR-014, `docs/schnittstelle/public-v1.yaml`) liefert nur veröffentlichte Dokumente bis zur Zugriffsstufe der Webseite. | Nicht geeignet: deckt nicht das ganze Archiv ab und ist an Webseiten und Veröffentlichung gebunden. Kein Lese-Token an `/public/`. |
| Zugriffsprotokoll | Spec 01, 10.2 protokolliert Anzeigen, Herunterladen, Ändern usw. mit `token:<id>` bei Tokens; `ProtokollAktion` kennt `ANZEIGEN`, `HERUNTERLADEN`, `VERWEIGERT`, aber keine Suche. Benutzerverzeichnis nach 10.10. | Bestehende Aktionen wiederverwenden; neue Aktion `SUCHEN` nur für Tokens (OD-7), ohne Suchbegriff; Aktionen für Ausstellen, Verlängern, Widerrufen, soweit noch nicht vorhanden. Halter im Benutzerverzeichnis. |
| Grenzen | Spec 03 design.md «Grenzen»: Token-Bucket je Lese-Schlüssel, strengere Grenze der Suche, gleichzeitige Streams je Schlüssel, 429 `ZU_VIELE_ANFRAGEN` mit `Retry-After`, Zähler im Speicher der Instanz. | Dieselben Grenzen und Startwerte je Lese-Token (OD-12); keine eigene Messung. |
| Schutzkategorien | Spec 11, 8.6: besonders schützenswerte Kategorien bleiben bis zur Umsetzung des Schutzes gesperrt; Privatmandant als eigener Mandant (Spec 11, OD-1). | Keine Ausblendung für Lese-Tokens; Privatmandant zulässig (OD-9). Steuer-Endpunkte A30–A37 gehören nicht zum Umfang (OD-3). |
| Löschung | Spec 08 ist ein nicht freigegebener Entwurf; Spec 01 bewahrt bis dahin auf. | Keine eigene Regel; Lese-Token folgt später der Inhaber-Sicht (Req 5.4). |
| Lokale Clients | `tools/archiv_client.py` (Scope `generator`/`import`) liest das Token aus einer Datei mit Rechten 600 (`tech.md`, Regel 7), nur `https://`, folgt keiner Weiterleitung. | Abfrage-Skript nach demselben Muster, aber mit Schlüsselbund als Standardablage; Regel 7 ergänzen. |
| Security Review | Spec 13 prüft B4 «API-Tokens und Webseiten-Schlüssel» und B15 «lokale Werkzeuge». | Neuer Bereich B16; B4 und B15 verweisen darauf. |

## Architektur
```
Mac (Abfrage-Skript) ── HTTPS, Authorization: Bearer <Lese-Token> ──▶ Zugangsweg im Tailnet (OD-1)
    └─ Token aus dem Schlüsselbund                                        │
                                                                          ▼
                     ApiTokenIdentityProvider / ApiTokenPruefung:
                                    Token prüfen (HMAC, Ablauf, Widerruf)
                                    │  Identität: Rolle api-token:lesen, Mandant, Halter
                                    ▼
                     ZugangFilter: Zugangsweg, Methode, Scope, Sichtbarkeit
                                    │
                                    ▼
          Lese-Endpunkte der App (Dokumente, Dokumentarten, feldbeschränkte Kontakte) — dieselben Services
                                    │
              Sichtbarkeit wie inhaber (A2–A4, Eingangskorb sichtbar, verworfen unsichtbar)
                                    │
     Zugriffsprotokoll (synchron) ─── Grenzen je Token wie Lese-Schlüssel ─── ki_verbrauch (hybrid)
```

### Identität und Sichtbarkeit
- Das Token erhält keine Keycloak-Rolle. Die Sichtbarkeitsprüfung behandelt die Identität
  `api-token:lesen` wie einen Leser mit Rolle `inhaber` für A2 bis A4 (OD-2): alle Vertraulichkeiten
  einschliesslich `PERSONAL`, im Mandanten des Tokens. Weitere Rechte der Rolle `inhaber` (A5 ff.)
  erhält das Token nicht; dafür sorgt die Scope-Freischaltung, nicht die Sichtbarkeitsprüfung.
- Status (OD-8): sichtbar sind archivierte Dokumente und Dokumente im Status `EINGANGSKORB`;
  verworfene Dokumente gelten als nicht vorhanden. Die Antworten tragen den Status, damit das
  Abfrage-Skript ungeprüfte KI-Vorschläge kennzeichnen kann.
- Die Prüfung läuft an derselben Stelle wie für Benutzer (Listen, Treffer, Zähler, Facetten,
  Direktzugriff), damit kein zweiter Filter entsteht. 404 vor 403 gilt unverändert.
- Spalten in `public.api_client`: `halter` (Verweis auf das Benutzerverzeichnis), `gueltig_bis`
  Pflicht für `lesen` (Check-Constraint im neuen Changeset). Keine Lesestufe.

### Endpunkte
| Endpunkt | Für Lese-Token | Abweichung gegenüber Inhaber |
| --- | --- | --- |
| `GET /api/v1/dokumente` | ja, Volltext und hybrid | Protokoll `SUCHEN`; Grenzen je Token |
| `GET /api/v1/dokumente/{id}` | ja | keine |
| `GET /api/v1/dokumente/{id}/datei` | ja | nur `pdfa` und `original`, nur `ansicht=download`, immer Stream |
| `GET /api/v1/dokumentarten` | ja | keine |
| `GET /api/v1/kontakte/treffer?suche=<text>` | ja | nur `id`, `name`, `vorname`, `uid`, `ort`, `kategorie`; aktive Kontakte, höchstens 25 |
| alle übrigen, auch `/public/`, Eingangskorb-Liste, Chat, Wissen, Export, Steuer | nein | 403 `NICHT_ERLAUBT`; im Zugriffsprotokoll `VERWEIGERT` |

Die Kontaktabfrage verwendet die bestehende Kontakt-Suche im Mandantenschema und A6 für angemeldete Benutzer.
Antwortfelder werden über einen eigenen DTO begrenzt; sie enthalten weder E-Mail, Telefon, IBAN noch Adresse.
Das Zugriffsprotokoll erhält synchron `SUCHEN`, ohne Suchtext oder Filter, mit der gelieferten Trefferzahl.
`@ErlaubtLesen(suche = true)` bindet den Endpunkt an dieselben Token-Suchgrenzen; `EndpunktWaechterTest` führt ihn
als zusätzliche, einzige Freigabe für Kontakte auf.

Fehlercodes für ein Lese-Token (keine neuen Codes): 400 `ANFRAGE_UNGUELTIG` für `variante=arbeitsfassung`,
`ansicht=vorschau` und ungültige Parameter; 401 `NICHT_ANGEMELDET` nach Ablauf oder Widerruf; 403
`NICHT_ERLAUBT` an jedem anderen Endpunkt und mit jeder anderen Methode als `GET` (auch `HEAD`); 404
`NICHT_GEFUNDEN` für fremde, unbekannte, ungültige und verworfene IDs, ununterscheidbar; 429
`ZU_VIELE_ANFRAGEN` mit `Retry-After` und `grund` `ANFRAGEN`, `SUCHE` oder `LAEUFT` (Grenzen je Token,
seit 50.5) bzw. `SCHLUESSELPRUEFUNG` (Fehlversuche je Quelle); 500 `INTERNER_FEHLER`, wenn das Pflichtprotokoll
für einen erfolgreichen Anzeigen-, Download- oder Suchabruf nicht geschrieben werden kann. Ein Suchfilter
`status=VERWORFEN` ergibt für das Token
ein leeres Ergebnis ohne Aufruf der Modelle. Matrix-Parameter (`;x=y`) und ein Schrägstrich am Ende
erreichen an den Lese-Pfaden dieselbe Methode mit derselben Sichtprüfung (Szenario in `lesen.feature`).

### Umsetzung 50.1–50.3
- Freischaltung mit eigener Erklärung `@ErlaubtLesen` (ohne Scope; seit 50.5 nur `suche` für die Suchgrenze)
  statt `@ErlaubtScope` mit mehreren Scopes. Gründe: Die Lese-Freischaltung folgt anderen Regeln als die
  schreibenden Scopes (`GET` statt `POST`, A2 bzw. `@AlleArchivRollen` statt A1, Inhaber-Sicht und Prüfung der Dokument-ID im Filter);
  `@ErlaubtScope` bleibt einwertig, damit eine Methode nie zugleich für `lesen` und einen schreibenden Scope
  offen ist. Der `ZugangFilter` lässt `lesen` nie über `@ErlaubtScope` zu, und `EndpunktWaechterTest` führt
  die vollständige Liste der fünf Lese-Endpunkte, verlangt dort `api-token:lesen` in `@RolesAllowed` und
  verbietet es überall sonst.
- Sichtbarkeit: Die Ressourcen bilden das Token mit `LeseToken.benutzer` auf die Sichtregel der Rolle
  `inhaber` ab; Listen, Treffer, Zähler, Facetten, Auszüge und Dateinamen laufen damit durch dieselben
  Abfragen wie für Benutzer. Bei `{id}` prüft der Filter vor dem Laden den Port `LeseTokenSicht`
  (Inhaber-Sicht im Schema des Token-Mandanten, nicht verworfen); `VERWEIGERT` steht ohne Rolle im Protokoll.
  Verweise auf Wissensseiten bleiben in den Metadaten für das Token leer (OD-10).
- Datei: Für das Token immer der geschützte Stream (wie beim Treuhänder im Privatmandanten), auch bei
  `Accept: application/json`; `Cache-Control: private, no-store`, Übertragung in Blöcken. Token, Ablauf und
  Widerruf prüft die Anmeldung bei jeder Anfrage ohne Prüf-Cache, also vor jedem Stream. `ANZEIGEN` und
  `HERUNTERLADEN` schreibt der bestehende `ZugriffProtokollInterceptor` synchron mit `token:<id>` (Req 6.1).
  Der Stream trägt den gespeicherten Medientyp, sofern er genau einem Typ der Upload-Liste entspricht;
  sonst gilt `application/octet-stream`. PDF/A trägt `application/pdf`.
- Eintrag `SUCHEN`, Filter nach Token und Grenzen je Token einschliesslich der Streams kamen mit 50.4 und 50.5
  (unten).

### Umsetzung 50.4 und 50.5
- Protokoll: `SucheResource` schreibt für ein Lese-Token nach der Suche und vor der Antwort einen Eintrag
  `SUCHEN` (`SuchProtokoll`, eigene Transaktion): Benutzer `token:<id>`, ohne Rolle und Dokument, IP aus
  `X-Real-Ip` wie der `ZugriffProtokollInterceptor`, Details `modus` (`volltext` oder `hybrid`), `seite`
  (ab 0; hybrid immer 0), `treffer` (gelieferte Treffer) und gegebenenfalls `tailnetLogin` (SR-B16-04).
  `ProtokollDetails.Suche` hat für Suchbegriff und
  Filterwerte kein Feld. Scheitert Eintrag oder Commit, antwortet die Suche mit 500 ohne Treffer. Abgelehnte
  Suchen (400, 429) schreiben keinen Eintrag; Suchen von Benutzern bleiben ohne Eintrag. Die Aktion steht im
  Check `zugriff_protokoll_aktion_ck` (Changeset `mandant/243`). Filter nach Token: der bestehende Parameter
  `benutzer=token:<id>` von `GET /protokoll` (Spec 01, 10.5), kombinierbar mit `aktion=SUCHEN`.
- Grenzen: Der `LeseTokenGrenzenFilter` (nach dem `ZugangFilter`, vor der Resource) nimmt je Aufruf eines
  `@ErlaubtLesen`-Endpunkts eine Marke aus dem Bucket «Anfragen» des Tokens, die Suche
  (`@ErlaubtLesen(suche = true)`, Volltext und hybrid) zusätzlich aus dem strengeren Bucket «Suche»; er
  verwendet dieselbe Klasse wie die Webseiten (`WebseitenGrenzen`, `TokenBucket`) in einer eigenen Instanz
  mit eigenen Zählern. Einen eigenen Bucket nur für hybrid gibt es nicht: Die Webseiten-Suche, deren Werte
  übernommen sind, ist selbst hybrid, und die Suchgrenze gilt für beide Modi.
- SR-B16-08: Protokollierte 403- und 404-Verweigerungen gültiger Lese-Tokens zählen danach in einem
  unabhängigen Token-Bucket je Token; erfolgreiche Aufrufe und Inhaber-Sitzungen zählen nicht. Bei leerem
  Bucket folgt 429 mit `grund=ANFRAGEN` und `Retry-After`; auch diese Verweigerung wurde zuvor protokolliert.
  `archiv.api-token.lesen.verweigerungen-spitze` ist 10, `…verweigerungen-je-sekunde` 0.1: Zehn
  versehentliche Fehlversuche sind möglich, danach wird nur alle zehn Sekunden eine weitere Marke frei.
  Die Kennzahl `archiv_lese_token_verweigerungsgrenze_abgelehnt_total` hat keine Tags. Speichergrenze
  und Auffüllung entsprechen den übrigen Token-Grenzen; nach Neustart sind die Buckets voll. Die Grenze
  begrenzt die Antworten, nicht die Zahl der Protokolleinträge: Auch bei 429 wird jede Verweigerung erfasst.
- Streams: `LeseTokenGrenzen` reserviert vor dem Öffnen der Datei einen Platz (je Token und für alle
  Lese-Tokens), sonst 429 `grund=LAEUFT` mit `Retry-After: 5`; der zuvor geschriebene Eintrag
  `HERUNTERLADEN` wird mit der Transaktion zurückgerollt. Gesendet wird mit dem `StreamLauf` der
  Webseiten-Schnittstelle in Blöcken von 64 KiB; Platz und Speicherverbindung werden nach dem Senden, beim
  Abbruch des Clients, nach Leerlauf oder Zeitlimit und bei gescheitertem Commit frei.
- SR-B16-07: Widerruf und Ablauf beenden einen bereits laufenden Stream nicht sofort. Seine Gesamtdauer ab
  Erstellung ist auf höchstens 60 Minuten begrenzt; `…stream-zeitlimit` darf höchstens 60 Minuten betragen,
  ein höherer Wert verhindert den Start. Danach verwirft der Zeitgeber Speicher- und Client-Verbindung.
  Bereits übertragene oder gepufferte Daten bleiben beim Empfänger. Neue Anfragen werden sofort abgewiesen.
  Das Limit gilt ausschliesslich für Lese-Tokens, nicht für Downloads angemeldeter Benutzer. Es ist keine
  harte Echtzeitgarantie: Ein blockierter oder verzögert ausgeführter Zeitgeber kann den Abbruch verzögern.
- Konfiguration (Startwerte = Webseiten-Lese-Schlüssel, Spec 03 design.md «Grenzen» und «Dateiauslieferung
  und Stream»): `archiv.api-token.lesen.anfragen-je-sekunde` 20, `…anfragen-spitze` 100,
  `…suche-je-sekunde` 2, `…suche-spitze` 10, `…max-tokens` 1000, `…streams-je-token` 8, `…streams-gesamt`
  8, `…stream-leerlauf` PT30S, `…stream-zeitlimit` PT60M. Kennzahlen `archiv_lese_token_grenze_abgelehnt_total`
  (Tag `grund`: `ANFRAGEN`, `SUCHE`, `LAEUFT`) und `archiv_lese_token_grenze_ausgefallen_total`; nie Token-ID
  oder Halter als Tag. Zähler im Speicher der Instanz.
- Fehlversuche je Quelle (Req 7.4): die bestehende Prüfgrenze aller API-Tokens (`archiv.api-token.grenzen.*`,
  429 `grund=SCHLUESSELPRUEFUNG`), ohne eigene Werte.

Die Endpunkte gehören zur App-API, nicht zu einem versionierten Vertrag. Änderungen dort können das
Abfrage-Skript brechen; die Cucumber-Szenarien von Spec 15 sichern das Verhalten.

### Ausstellung in der Verwaltung (OD-11)
- Entscheid Fabian 22.12.2026: Die Ausstellung über die Verwaltung und die API verlangt eine frische
  Passkey-Anmeldung; das Backend prüft Authentisierungsstufe und Anmeldezeit im Access-Token. Ohne
  gültigen Nachweis antwortet es mit HTTP 403 `ZWEITER_FAKTOR_NOETIG`, legt nichts an und
  protokolliert `VERWEIGERT`. Dies gilt ebenso für die Scopes `generator` und `import`. Das
  Betreiber-Kommando sowie Anzeigen und Widerrufen benötigen keinen Step-up.
- Entscheid Fabian 23.12.2026: Jede Änderung des Ablaufdatums (`PUT`/`DELETE .../gueltig-bis`: Verlängern,
  Verkürzen, Entfernen) verlangt dieselbe Passkey-Prüfung; die PWA öffnet die Änderung nach dem Step-up wieder.
  Jeder neu eingerichtete Passkey löst eine Alarm-Mail aus (Spec 06, Req 6.7).
- Die Frist für den frischen Passkey-Nachweis steht in `archiv.api-token.passkey-gueltigkeit` (Startwert `PT5M`),
  höchstens 15 Minuten.
- A14 bleibt der Rolle `inhaber` vorbehalten. Beim Scope `lesen` verlangt die App eine
  ausdrückliche Bestätigung, die den Umfang nennt: alle Dokumente des Mandanten wie der Inhaber,
  auch `PERSONAL` und Eingangskorb, Ablaufdatum, nur im Tailnet nutzbar.
- Ablauf Pflicht, höchstens 1 Jahr; Halter ist der angemeldete Inhaber.
- Das Geheimnis steht nur in der Antwort des Anlegens und wird einmal angezeigt, mit Hinweis, es
  direkt in den Schlüsselbund zu übernehmen; danach zeigen Liste und Detail es nie wieder.
- Ausstellen, Verlängern und Widerrufen stehen im Zugriffsprotokoll (Benutzer, Token-ID, Halter,
  Ablauf; nie das Geheimnis). Dasselbe gilt für das Betreiber-Kommando.
- Die Alarmvormerkung für Ausstellung und Ablaufänderung wird mit der Änderung gespeichert; der bestehende
  Überwachungstakt versendet sie nach dem Commit und wiederholt fehlgeschlagene Zustellungen. Der Takt läuft
  standardmässig alle 15 Minuten. Die geprüfte Quelladresse der Ausstellung und Ablaufänderung steht im Protokoll und
  in der Alarmvormerkung; beim Betreiber-Kommando bleibt sie leer. Das Zugriffsprotokoll speichert die geprüfte
  Quelladresse ebenfalls beim Anlegen, Ändern und Widerruf eines Schlüssels.
- Ein API-Token-Alarm ohne Detailzeile wird nach einer einmaligen Warnung erledigt; Alarme mit Detailzeile bleiben
  zustellbar.
- Der globale Timeout des blockierenden Mailers beträgt 10 Sekunden und gilt auch für die übrigen Mails.
  Diese enthalten keine Anhänge; bei einem Timeout greifen die bestehenden Fehler- bzw. Wiederholungswege.

### Datei-Auslieferung
Immer als Stream in Blöcken über die API, wie beim Treuhänder im Privatmandanten. Gründe: Eine
vorsignierte Adresse wäre nach Widerruf noch bis zu 5 Minuten gültig und ohne Token weitergebbar;
der Stream prüft Token, Ablauf und Sichtbarkeit unmittelbar vor der Auslieferung. Folge: Speicher
und gleichzeitige Streams begrenzen (Requirement 7.2, ADR-010).

### Protokoll
- `ANZEIGEN` und `HERUNTERLADEN` unverändert, Benutzer `token:<id>`.
- Neu `SUCHEN` (nur für Tokens): ohne Dokument-ID, ohne Suchbegriff und ohne Filterwerte, mit Modus
  (Volltext oder hybrid), Seite und Zahl der gelieferten Treffer; gegebenenfalls mit Tailnet-Login (SR-B16-04).
- `VERWEIGERT` für jeden 403/404 nach Spec 01, 10.7.
- Ausstellen, Verlängern, Widerrufen eines Lese-Tokens (oben).
- Aufbewahrung nach Spec 01, 10.9 (b).

### Grenzen und Kosten
- Je Lese-Token dieselben Grenzen und Startwerte wie je Lese-Schlüssel der Webseiten-Schnittstelle
  (Spec 03 design.md «Grenzen»: Anfragen je Lese-Schlüssel, zusätzlich die strengere Grenze der
  Suche, Streams je Schlüssel). Konfiguration unter eigenen Schlüsseln, vorbelegt mit diesen Werten,
  damit eine spätere Anpassung die Webseiten nicht berührt. Keine eigene Messung (OD-12).
- Bestehende Seitengrenzen der Suche gelten unverändert (Volltext 100 je Seite, hybrid 30 ohne
  Blättern).
- Die hybride Suche verbucht Embedding und Reranker mit Zweck `SUCHE` in `ki_verbrauch` wie bei
  Benutzern; die Kosten sind damit in der bestehenden Auswertung sichtbar. Ein eigenes Budget je
  Token gibt es nicht.
- Die Anzahl verschiedener Dokumente mit protokolliertem `HERUNTERLADEN` wird je Lese-Token und
  UTC-Kalendertag gezählt. Ab `archiv.api-token.lesen.abrufe-warnung-schwelle` (Startwert 100) wird einmal pro Token
  und Tag ein Alarm in die bestehende Inhaber-Benachrichtigung eingereiht. Der Alarm enthält nur
  Token-Kennung und Zeitpunkt. Der Scope wird aus `public.api_client` anhand Token-ID und Mandant
  abgeleitet, nicht aus früheren Alarmdetails. Fehlt ein passender Registereintrag oder stimmt der
  Scope nicht, wird kein Abrufhinweis erzeugt (fail-closed). Für die Detailzeile des Abrufhinweises
  bleiben Benutzerkennung und IP leer.

### Erreichbarkeit (OD-1)
Lese-Tokens werden nur über einen Zugangsweg angenommen, der ausschliesslich im Tailnet erreichbar
ist. Der öffentliche Zugangsweg lehnt ein Lese-Token mit 401 ab. Umsetzung als Merkmal des
Zugangswegs, das der Reverse-Proxy setzt und die API mit Herkunftsprüfung prüft
(SR-B16-03; Entscheid Fabian 24.12.2026): Die API übernimmt das Merkmal nur, wenn die
TCP-Gegenstelle in `archiv.lese-token.vertrauenswuerdige-proxies` liegt; sonst entfernt
`ZugangswegRoute` es vor allen Lesern. Produktiv ist das genau die feste Adresse von Traefik im
Docker-Netz `web-archiv`. **Infra-Abhängigkeit:** Dafür braucht Traefik dort eine Adresse, die nur
ihm gehört. Die Dienste des Archivs haben dort feste Adressen (Compose-Policy der VPS lässt nur
diese zu), dynamische Adressen vergibt Docker nur aus einem Bereich ohne die Traefik-Adresse, auch an
Wegwerf-Container (`compose run` mit einer Ergänzung ohne feste Adresse; Infra-Repo, README «Feste
Adressen in web-archiv»). Leere Liste:
nie übernommen (fail-closed), der Start warnt.
Die konkrete Einrichtung gehört in
die Betriebsdokumentation ausserhalb dieser Spec; Hostnamen stehen nicht im Repository.
Das Merkmal ist `X-Archiv-Zugangsweg: tailnet`. Fehlt es oder hat es einen anderen Wert, antwortet der
`ZugangFilter` bei Scope `lesen` mit `NICHT_ANGEMELDET` und protokolliert `VERWEIGERT`; Benutzer und
andere Token-Scopes bleiben unverändert. Der Protokollcode für diese Verweigerung lautet `ZUGANGSWEG`;
die Client-Antwort bleibt unverändert. Ohne Merkmal ist der Zugangsweg nicht Tailnet. Der öffentliche
API-Router entfernt den Header über `archiv-api-oeffentlich`; `archiv-api-tailnet` ist für die spätere
Einrichtung des Tailnet-Routers vorbereitet, der hier nicht angelegt wird. Die Betriebsanleitung steht
unter [Zugangsweg für Lese-Token](../../../docs/betrieb/zugangsweg-tailnet.md).
Spec 16 stellt klar, dass dieser Tailnet-Zugangsweg auch bei aktiver Länder-Sperre und im Modus
«nur Tailnet» gilt; die Regelung gilt für den Zugang per Lese-Token ebenso wie für den Browser.

### Ablage auf dem Mac
- Standard: macOS-Schlüsselbund, Eintrag vom Typ «generisches Passwort» mit festem Dienstnamen und
  dem Mandanten als Konto. Ablegen interaktiv mit `security add-generic-password -U -s <dienst> -a
  <mandant> -w` (Wert am Ende weglassen, dann fragt `security` nach dem Wert; er landet so nicht in
  der Shell-Historie).
- Das Abfrage-Skript (`tools/archiv_lesen.py`, nur Standardbibliothek) liest den Wert mit
  `security find-generic-password -s <dienst> -a <mandant> -w` als Unterprozess, hält ihn nur im
  Speicher und gibt ihn nie aus. Rückfall: Datei mit Rechten 600 nach `tech.md`, Regel 7.
- Befehle: `suchen <begriff> [--hybrid] [filter]`, `zeigen <id>`, `holen <id> [--variante pdfa|original]
  --ziel <datei oder ordner> [--ueberschreiben]`. Dienstname im Schlüsselbund `urinet-archiv-lesen` (anpassbar),
  Konto = Mandant; Adresse aus `--url` oder `~/.config/urinet-archiv/lesen.json`. Anleitung: `tools/README.md`,
  «Lesezugriff vom Mac» (Umsetzung 51.2).
- Kein Token als Befehlsargument oder Umgebungsvariable, nur `https://` (ausser localhost), keine
  Weiterleitungen, Dateien mit sicherem Namen und ohne Überschreiben.

## Sicherheitsfolgen der Entscheide
Sachliche Folgen der Entscheide, die von der Empfehlung abweichen; sie sind in B16 zu prüfen.
- **OD-2 (Inhaber-Sicht):** Ein entwendetes, gültiges Token legt im Mandanten alles offen, was der
  Inhaber sieht, auch `PERSONAL`. Schranken bleiben Tailnet (OD-1), Ablauf (OD-6), sofortiger
  Widerruf und das Protokoll.
- **OD-4 (hybrid):** Jede hybride Suche verursacht Kosten für Embedding und Reranker und gibt
  Dokumenttext an diese Dienste wie bei Benutzern. Begrenzt nur durch die Suchgrenze je Token; ein
  Budget je Token gibt es nicht.
- **OD-8 (Eingangskorb):** Ungeprüfte KI-Vorschläge (Art, Partner, Betrag, Vertraulichkeit) sind
  über das Token lesbar; eine noch falsch vorgeschlagene Vertraulichkeit ändert an der Sichtbarkeit
  nichts, weil das Token ohnehin alles sieht.
- **OD-9 (Privatmandant voll lesbar):** Ein Token des Privatmandanten legt private Unterlagen
  einschliesslich besonders schützenswerter Steuerkategorien offen. Die Steuer-Endpunkte selbst
  bleiben ausserhalb des Umfangs (OD-3).
- **OD-11 (Ausstellung in der Verwaltung):** Wer eine Inhaber-Sitzung übernimmt, kann ein Token mit
  bis zu einem Jahr Laufzeit ausstellen und so Zugriff über die Sitzung hinaus behalten. Gegenmittel
  sind Bestätigung, Protokolleintrag, Liste mit letzter Verwendung, Widerruf und die Bindung an das
  Tailnet.
- **OD-12 (Grenzen wie Webseiten):** Die Werte sind auf eine Webseite mit vielen Besuchern ausgelegt.
  Ein Token kann damit den sichtbaren Bestand in kurzer Zeit abziehen; die Grenze verhindert das nicht.
  Erkennbar ist es im Protokoll und über die einmalige tägliche Inhaber-Benachrichtigung ab der
  konfigurierten Zahl verschiedener Downloads.

## Folgeänderungen an bestehenden Dokumenten (Aufgabe 49.2)
| Dokument | Änderung |
| --- | --- |
| Spec 01, 2.5 | Ergänzung «Spec 15 ergänzt dieses Kriterium»: Scope `lesen`, Pflicht-Ablauf ≤ 1 Jahr, Halter, nur Lese-Endpunkte, Ausstellung per Kommando und A14. |
| Spec 01, 2.6 | Fussnote zur Matrix: Lese-Token erhält A2–A4 wie `inhaber`, sonst nichts; A14 schliesst das Ausstellen von Lese-Tokens ein. |
| Spec 01, 10.2 | Ergänzung Aktion `SUCHEN` für Tokens und Protokoll von Ausstellen, Verlängern, Widerrufen. |
| ADR-009 | Nachtrag zu Req 2.5: Scope `lesen`. |
| ADR-014 | Hinweis: Abweichung «kein Ablauf» gilt auch für `lesen` (Ablauf Pflicht); kein Prüf-Cache für `lesen`; Grenzen der Lese-Schlüssel gelten auch je Lese-Token. |
| Spec 13, Req 3 | Neuer Prüfbereich B16; Glossar «15 Bereiche» auf 16 nachführen; Leitfragen in Spec 13 design.md. |
| `tech.md`, Regel 7 | Ablage im macOS-Schlüsselbund für das Abfrage-Skript als zulässige Ablage. |
| `docs/geheimnisse-rotieren.md` | Lese-Tokens bei Pepper-Wechsel neu ausstellen. |
| `docs/umsetzungsplan.md` | Zeile für Spec 15 (mit diesem PR). |

## Prüfbereich B16 für Spec 13 (Leitfragen)
- Erreicht ein Lese-Token irgendeinen Endpunkt ausserhalb der Liste, auch über `HEAD`, `OPTIONS`
  oder abweichende Pfadschreibweisen? Erhält es über die Inhaber-Sicht unbeabsichtigt weitere
  Inhaber-Rechte (A5 ff.)?
- Bleibt die Sicht auf den eigenen Mandanten begrenzt, und sind verworfene Dokumente überall
  verborgen (Treffer, Zähler, Facetten, Auszüge, Dateinamen)?
- Wirken Widerruf und Ablauf sofort, auch bei laufenden Streams?
- Ausstellung in der Verwaltung: Wird die Bestätigung serverseitig erzwungen, bleibt das Geheimnis
  nach der ersten Antwort unsichtbar (auch in Browser-Cache, Service Worker und Logs), und ist jede
  Ausstellung protokolliert? Was kann eine übernommene Inhaber-Sitzung damit erreichen?
- Welche Last und welche Kosten kann ein Token mit den Grenzen der Webseiten-Schlüssel erzeugen,
  besonders mit der hybriden Suche? Wie schnell liesse sich der Bestand abziehen, und wäre das im
  Protokoll erkennbar?
- Wird jeder Abruf protokolliert, und bricht die Antwort ab, wenn das Protokoll ausfällt?
- Wird der Zugangsweg im Tailnet durchgesetzt, und lässt sich das Merkmal von aussen fälschen?
- Taucht das Token in Logs, Fehlermeldungen, Metriken, Shell-Historie oder Skriptausgaben auf?

## Teststrategie
- Cucumber unter `features/sicherheit/lesezugriff/` mit `@spec-15`: je Endpunkt erlaubt/verweigert,
  je Vertraulichkeit und Status, zwei Mandanten, Privatmandant, Ablauf, Widerruf, Grenzen,
  Protokolleinträge, Ausstellung per A14 mit und ohne Bestätigung.
- `EndpunktWaechterTest`: vollständige Liste der für `lesen` freigegebenen Methoden; jede neue
  Freischaltung muss dort eingetragen werden.
- JUnit für Kommando (Pflicht-Ablauf, Höchstdauer) und Sichtbarkeitsprüfung.
- `unittest` für das Abfrage-Skript mit einem lokalen Testserver; der Schlüsselbund wird im Test
  durch eine Attrappe des Unterprozesses ersetzt.
- Alle Daten synthetisch; kein echtes Token in Tests oder CI.

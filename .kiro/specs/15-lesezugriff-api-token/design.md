# Design Document — 15 Lesezugriff per API-Token
## Status und Umfang
Entwurf vom 22.12.2026 auf Auftrag von Fabian. Dieser PR ändert ausschliesslich Dokumentation; er
führt weder Tabellen, API, Oberfläche noch Infrastruktur ein. Die offenen Entscheide OD-1 bis OD-12
stehen in der [Entscheidvorlage](entscheidvorlage.md); wo dieses Design eine Option voraussetzt, ist
es die Empfehlung der Vorlage und mit dem Entscheid in Aufgabe 49.1 nachzuführen.

Ziel: Ein Token mit Scope `lesen`, je Mandant, mit Ablauf, widerrufbar, das die bestehenden lesenden
Endpunkte der App erreicht und dabei dieselben Sichtbarkeits- und Protokollregeln durchläuft wie ein
angemeldeter Benutzer. Kein eigener Lesepfad, kein eigener Datenzugriff, keine KI.

## Bestandsaufnahme
| Baustein | Bestand und Fundstelle | Folge für Spec 15 |
| --- | --- | --- |
| Token-Scopes | `ApiTokenScope` kennt `GENERATOR`, `IMPORT`, `WEBSEITE_LESEN`, `WEBSEITE_ERFASSUNG`; jeder Scope trägt eine Identitätsrolle `api-token:<code>` für `@RolesAllowed`. Spec 01, 2.5 und ADR-009 (Req 2.5) legen fest: Token nur an den Endpunkten ihres Scopes, sonst 403. | Neuer Wert `LESEN` mit Rolle `api-token:lesen`. Keine Archiv-Rolle; Sichtbarkeit über die Lesestufe (unten). |
| Scope-Freischaltung | `@ErlaubtScope` an der Methode, zusätzlich zu `@ErfordertAktion`; `EndpunktWaechterTest` erlaubt die Annotation nur an einer festen Liste von Endpunkten. `@ErlaubtScope` nimmt heute genau einen Scope an. | Liste um die Lese-Endpunkte erweitern; die Annotation muss mehrere Scopes zulassen oder eine eigene `@ErlaubtLesen` erhalten (Entscheid in 50.1, kein Produktentscheid). |
| Ausstellung | `TokenKommando` (`archiv token erstellen <mandant> <name> <scope>`) gibt den Klartext einmal aus; `ApiTokenResource` (A14) erstellt Tokens auch in der Verwaltung, mit optionalem `gueltig_bis` (Option O.7, höchstens fünf Jahre). `WebseitenSchluesselKommando` stellt Webseiten-Schlüssel mit höchster Stufe aus. | Kommando um Pflicht-Ablauf, Lesestufe und Halter erweitern; A14 lehnt `lesen` beim Erstellen ab (OD-11), zeigt und widerruft aber. |
| Prüfung und Widerruf | HMAC-SHA-256 mit Pepper aus Secret-Datei (`docs/geheimnisse-rotieren.md`); `TokenWiderruf`, `JdbcTokenWiderruf`, `TokenWiderrufAufraeumer`; Ablauf ergibt 401 `NICHT_ANGEMELDET` (O.7). Webseiten-Schlüssel haben einen kurzen Prüf-Cache und zählen fehlgeschlagene Prüfungen je Quellpräfix (ADR-014). | Wiederverwenden. Für `lesen` kein Prüf-Cache, damit Widerruf und Ablauf sofort wirken; Fehlversuche wie bei den Webseiten-Schlüsseln zählen. |
| Suche | `SucheResource` `GET /api/v1/dokumente`, `@ErfordertAktion(A2)`; Volltext mit Filtern, `seite`/`groesse` (1–100), Modus `hybrid` mit Embedding und Reranker (Kosten, Spec 02, 2.8). | Für `lesen` freischalten, nur Volltext (OD-4); zusätzliche Obergrenze fürs Blättern (OD-12). |
| Metadaten | `DokumentResource` `GET /api/v1/dokumente/{id}`, A2, protokolliert `ANZEIGEN`. | Freischalten; Steuermarkierungen und ausgeschlossene Felder nicht liefern. |
| Datei | `DokumentResource` `GET /api/v1/dokumente/{id}/datei` mit `variante` (`pdfa`, `original`, `arbeitsfassung`) und `ansicht`; Standard ist eine vorsignierte Adresse (≤ 5 Minuten, Spec 01, 14.6), für den Treuhänder im Privatmandanten ein geschützter Stream; protokolliert `HERUNTERLADEN`. | Freischalten für `pdfa` und `original` (OD-3), immer als Stream (OD-5), denselben Stream-Weg wie beim Treuhänder nutzen. |
| Webseiten-Schnittstelle | `/public/v1` (ADR-014, `docs/schnittstelle/public-v1.yaml`) liefert nur veröffentlichte Dokumente bis zur Zugriffsstufe der Webseite. | Nicht geeignet: deckt nicht das ganze Archiv ab und ist an Webseiten und Veröffentlichung gebunden. Kein Lese-Token an `/public/`. |
| Zugriffsprotokoll | Spec 01, 10.2 protokolliert Anzeigen, Herunterladen, Ändern usw. mit `token:<id>` bei Tokens; `ProtokollAktion` kennt `ANZEIGEN`, `HERUNTERLADEN`, `VERWEIGERT`, aber keine Suche. Benutzerverzeichnis nach 10.10. | Bestehende Aktionen wiederverwenden; neue Aktion `SUCHEN` nur für Tokens (OD-7), ohne Suchbegriff. Halter im Benutzerverzeichnis. |
| Grenzen | Spec 03, 11.11: Token-Bucket je Schlüssel, 429 `ZU_VIELE_ANFRAGEN` mit `Retry-After`, Grenzen im Speicher der Instanz; Upload-Grenzen je Fenster in `application.properties`. | Eigene Grenzen je Lese-Token nach demselben Muster (OD-12). |
| Schutzkategorien | Spec 11, 8.6: besonders schützenswerte Kategorien bleiben bis zur Umsetzung des Schutzes gesperrt; Privatmandant als eigener Mandant (Spec 11, OD-1). | Steuermarkierungen nie über Token; Dokumente mit solchen Kategorien ausblenden; Privatmandant nur nach Entscheid (OD-9). |
| Löschung | Spec 08 ist ein nicht freigegebener Entwurf; Spec 01 bewahrt bis dahin auf. | Keine eigene Regel; Lese-Token folgt später der Benutzersicht (Req 5.4). |
| Lokale Clients | `tools/archiv_client.py` (Scope `generator`/`import`) liest das Token aus einer Datei mit Rechten 600 (`tech.md`, Regel 7), nur `https://`, folgt keiner Weiterleitung. | Abfrage-Skript nach demselben Muster, aber mit Schlüsselbund als Standardablage; Regel 7 ergänzen. |
| Security Review | Spec 13 prüft B4 «API-Tokens und Webseiten-Schlüssel» und B15 «lokale Werkzeuge». | Neuer Bereich B16; B4 und B15 verweisen darauf. |

## Architektur
```
Mac (Abfrage-Skript) ── HTTPS, Authorization: Bearer <Lese-Token> ──▶ Zugangsweg nach OD-1
    └─ Token aus dem Schlüsselbund                                        │
                                                                          ▼
                     ZugangFilter: Token prüfen (HMAC, Ablauf, Widerruf, Zugangsweg)
                                    │  Identität: Rolle api-token:lesen, Mandant, Lesestufe, Halter
                                    ▼
          Lese-Endpunkte der App (Suche, Metadaten, Datei, Dokumentarten) — dieselben Services
                                    │
                    Sichtbarkeit (A2–A4 bis Lesestufe, nur ARCHIVIERT, Ausschlüsse)
                                    │
                 Zugriffsprotokoll (synchron) ─── Grenzen je Token (Token-Bucket, Streams)
```

### Identität und Sichtbarkeit
- Das Token trägt keine Rolle `inhaber`. Die Sichtbarkeitsprüfung erhält einen eigenen Leser-Typ
  «Lese-Token mit Lesestufe s»: sichtbar ist ein Dokument, wenn es archiviert ist, seine
  Vertraulichkeit ≤ s ist und kein Ausschluss nach Requirement 5 greift. `PERSONAL` ist nur
  sichtbar, wenn s = `PERSONAL` (dann wie beim Inhaber alle `PERSONAL`-Dokumente des Mandanten).
- Die Prüfung läuft an derselben Stelle wie für Benutzer (Listen, Treffer, Zähler, Facetten,
  Direktzugriff), damit kein zweiter Filter entsteht. 404 vor 403 gilt unverändert.
- Spalten in `public.api_client`: `lesestufe` (nur für `lesen`), `halter` (Verweis auf das
  Benutzerverzeichnis), `gueltig_bis` Pflicht für `lesen` (Check-Constraint im neuen Changeset).

### Endpunkte
| Endpunkt | Für Lese-Token | Abweichung gegenüber Benutzer |
| --- | --- | --- |
| `GET /api/v1/dokumente` | ja | nur Volltext; Blättern begrenzt; Protokoll `SUCHEN` |
| `GET /api/v1/dokumente/{id}` | ja | ohne Steuermarkierungen |
| `GET /api/v1/dokumente/{id}/datei` | ja | nur `pdfa` und `original`, nur `ansicht=download`, immer Stream |
| `GET /api/v1/dokumentarten` | ja | keine |
| alle übrigen, auch `/public/`, Chat, Wissen, Export, Steuer | nein | 403 `VERWEIGERT` |

Die Endpunkte gehören zur App-API, nicht zu einem versionierten Vertrag. Änderungen dort können das
Abfrage-Skript brechen; die Cucumber-Szenarien von Spec 15 sichern das Verhalten. Ein eigener
Vertrag (`/lesen/v1`) wäre stabiler, bildete aber einen Parallelweg (verworfen, siehe
Entscheidvorlage OD-3).

### Datei-Auslieferung
Immer als Stream in Blöcken über die API, wie beim Treuhänder im Privatmandanten. Gründe: Eine
vorsignierte Adresse wäre nach Widerruf noch bis zu 5 Minuten gültig und ohne Token weitergebbar;
der Stream prüft Token, Ablauf und Sichtbarkeit unmittelbar vor der Auslieferung. Folge: Speicher
und gleichzeitige Streams begrenzen (Requirement 7.2, ADR-010).

### Protokoll
- `ANZEIGEN` und `HERUNTERLADEN` unverändert, Benutzer `token:<id>`.
- Neu `SUCHEN` (nur für Tokens): ohne Dokument-ID, ohne Suchbegriff und ohne Filterwerte, mit Zahl
  der gelieferten Treffer und Seite. Suchbegriffe können selbst Personendaten enthalten; die Zahl
  zeigt trotzdem, ob ein Token das Archiv systematisch abzieht.
- `VERWEIGERT` für jeden 403/404 nach Spec 01, 10.7.
- Aufbewahrung nach Spec 01, 10.9 (b).

### Grenzen
Nach dem Muster von Spec 03 «Grenzen» im Speicher der Instanz, je Lese-Token:
- Token-Bucket für Suchen und getrennt für Dateiabrufe; 429 `ZU_VIELE_ANFRAGEN` mit `Retry-After`.
- Gleichzeitige Streams je Token begrenzt.
- Obergrenze fürs Blättern je Suche (Produkt aus `seite` und `groesse`).
- Startwerte werden in Aufgabe 50.5 gemessen und dort in diesem Abschnitt festgehalten (OD-12).

### Erreichbarkeit
Empfehlung (OD-1): Lese-Tokens werden nur über einen Zugangsweg im Tailnet angenommen. Der
öffentliche Zugangsweg lehnt ein Lese-Token mit 401 ab. Umsetzung als Merkmal des Zugangswegs, das
der Reverse-Proxy setzt und die API prüft, nicht als Liste von Adressen in der App. Konkrete
Einrichtung gehört in die Betriebsdokumentation ausserhalb dieser Spec; Hostnamen und Adressen
stehen nicht im Repository.

### Ablage auf dem Mac
- Standard: macOS-Schlüsselbund, Eintrag vom Typ «generisches Passwort» mit festem Dienstnamen und
  dem Mandanten als Konto. Ablegen interaktiv mit `security add-generic-password -U -s <dienst> -a
  <mandant> -w` (Wert am Ende weglassen, dann fragt `security` nach dem Wert; er landet so nicht in
  der Shell-Historie).
- Das Abfrage-Skript (`tools/archiv_lesen.py`, nur Standardbibliothek) liest den Wert mit
  `security find-generic-password -s <dienst> -a <mandant> -w` als Unterprozess, hält ihn nur im
  Speicher und gibt ihn nie aus. Rückfall: Datei mit Rechten 600 nach `tech.md`, Regel 7.
- Befehle: `suchen <begriff> [filter]`, `zeigen <id>`, `holen <id> [--original] [--ziel <ordner>]`.
- Kein Token als Befehlsargument oder Umgebungsvariable, nur `https://` (ausser localhost), keine
  Weiterleitungen, Dateien mit sicherem Namen und ohne Überschreiben.

## Folgeänderungen an bestehenden Dokumenten (Aufgabe 49.2)
| Dokument | Änderung |
| --- | --- |
| Spec 01, 2.5 | Ergänzung «Spec 15 ergänzt dieses Kriterium»: Scope `lesen`, Pflicht-Ablauf, Lesestufe, Halter, nur Lese-Endpunkte. |
| Spec 01, 2.6 | Fussnote zur Matrix: Lese-Token erhält A2–A4 bis zur Lesestufe, sonst nichts. |
| Spec 01, 10.2 | Ergänzung Aktion `SUCHEN` für Tokens. |
| ADR-009 | Nachtrag zu Req 2.5: Scope `lesen`. |
| ADR-014 | Hinweis: Abweichung «kein Ablauf» gilt auch für `lesen` (Ablauf Pflicht); kein Prüf-Cache für `lesen`. |
| Spec 13, Req 3 | Neuer Prüfbereich B16; Glossar «15 Bereiche» auf 16 nachführen; Leitfragen in Spec 13 design.md. |
| `tech.md`, Regel 7 | Ablage im macOS-Schlüsselbund für das Abfrage-Skript als zulässige Ablage. |
| `docs/geheimnisse-rotieren.md` | Lese-Tokens bei Pepper-Wechsel neu ausstellen. |
| `docs/umsetzungsplan.md` | Zeile für Spec 15 (mit diesem PR). |

## Prüfbereich B16 für Spec 13 (Leitfragen)
- Erreicht ein Lese-Token irgendeinen Endpunkt ausserhalb der Liste, auch über `HEAD`, `OPTIONS`
  oder abweichende Pfadschreibweisen?
- Sieht ein Lese-Token je Lesestufe genau das Erwartete, auch in Zählern, Facetten, Auszügen und
  Dateinamen? Sind Steuermarkierungen und ausgeschlossene Dokumente überall verborgen?
- Wirken Widerruf und Ablauf sofort, auch bei laufenden Streams?
- Kann ein Lese-Token Kosten (Embedding, Reranker, Modell) oder Last (Streams, Blättern) erzeugen?
- Wird jeder Abruf protokolliert, und bricht die Antwort ab, wenn das Protokoll ausfällt?
- Wird der Zugangsweg nach OD-1 durchgesetzt, und lässt sich das Merkmal von aussen fälschen?
- Taucht das Token in Logs, Fehlermeldungen, Metriken, Shell-Historie oder Skriptausgaben auf?

## Teststrategie
- Cucumber unter `features/sicherheit/lesezugriff/` mit `@spec-15`: je Endpunkt erlaubt/verweigert,
  je Lesestufe, zwei Mandanten, Ablauf, Widerruf, Grenzen, Protokolleinträge.
- `EndpunktWaechterTest`: vollständige Liste der für `lesen` freigegebenen Methoden; jede neue
  Freischaltung muss dort eingetragen werden.
- JUnit für Kommando (Pflicht-Ablauf, Höchstdauer, Privatmandant) und Sichtbarkeitsprüfung.
- `unittest` für das Abfrage-Skript mit einem lokalen Testserver; der Schlüsselbund wird im Test
  durch eine Attrappe des Unterprozesses ersetzt.
- Alle Daten synthetisch; kein echtes Token in Tests oder CI.

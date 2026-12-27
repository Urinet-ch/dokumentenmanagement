# Mandanten-Isolationsmatrix

Stand: Repository-Tests auf dem aktuellen Arbeitsstand. Die Matrix belegt automatisierte
Repository-Prüfungen mit synthetischen Testdaten; sie ist weder ein Betriebsnachweis noch eine
Abnahme gegen einen produktiven Bestand.

## Abdeckungsregel

`docs/sicherheit/endpunkt-inventar.md` ist die vollständige, aus den REST-Ressourcen erzeugte
Liste von `/api/v1` und `/public/v1`. Für jede OpenAPI-Operation mit Pfadparametern ordnet
`MandantenIsolationOpenApiTest.nachweise()` Methode und Test zu; der Test vergleicht diese Menge
mit der OpenAPI-Spezifikation und bricht bei fehlender oder zusätzlicher Zuordnung ab. Die
zugeordneten Tests üben fremde und unbekannte IDs sowie positive Gegenproben aus. Die folgenden
Zeilen ergänzen diese Operation-für-Operation-Zuordnung um die nicht-ID-basierten Endpunkte und
die fachlichen Wege. Ein Verweis auf `alleInventarEndpunkteBeachtenDieAuthentifizierungsmarkierung`
allein ist kein Isolationsnachweis.

Bei IDs fremder Mandanten prüfen die ID-basierten REST-Tests 404 oder eine rollenbedingte 403,
vergleichen Status und stabile Problem-Details mit einer unbekannten ID und prüfen Antwortdaten
auf Marker des fremden Datensatzes. Schreibversuche werden zusätzlich durch eigene positive
Gegenproben beziehungsweise den unveränderten Datensatz des anderen Mandanten flankiert.

## Wege und Endpunkte

| Bereich / Endpunkte | Isolationsnachweis |
| --- | --- |
| Interne Dokumente, Listen, Suche, Detail, Vorschau, Datei-Stream und Aktionen: `GET/POST /api/v1/dokumente`, `GET/PATCH /api/v1/dokumente/{id}` und die in `MandantenIsolationOpenApiTest.nachweise()` aufgeführten Unterpfade | `MandantenIsolationTest.fremdeDokumenteSindWieUnbekannteDokumenteNichtSichtbar`; `features/dokument/download.feature`; `features/dokument/sichtbarkeit.feature`; `features/sicherheit/mandanten-isolation.feature`. Der Generator-Partnerabgleich ohne CRM-ID ist mit eigenen Kontakten in `urinet` und `vhf-gsk` in `features/sicherheit/mandanten-neue-wege.feature` geprüft. |
| Öffentliche Webseiten-Lesewege: `GET /public/v1/dokumente`, `/public/v1/dokumente/{id}`, `/public/v1/dokumente/{id}/datei`, `/filter`, `/suche`, `/umleitung`, `/aenderungen` | `features/integration/webseiten-lesen.feature`, `webseiten-datei.feature` und `webseiten-feed.feature`; `features/sicherheit/mandanten-isolation.feature`. Abdecken Mandant, Zugriffsstufe, Treffer, Referenzen, Stream und Gegenproben |
| Webseiten-Erfassung, Upload, Feed, Referenzen, Dokumentliste/-details/-datei, Eingangskorb, Formulararten und Bearbeiter: `/public/v1/erfassung/**` | `features/sicherheit/mandanten-isolation.feature`; `features/integration/webseiten-erfassung.feature`, `webseiten-feed.feature` und `webseiten-pflege.feature`. Fremde und unbekannte IDs sowie Referenz- und Schlüsseltrennung werden verglichen |
| Öffentlicher Chat und Wissenschat: `POST /public/v1/chat`, `POST /public/v1/wissen/chat` | `features/integration/oeffentlicher-chat.feature`; Mandant und Schlüsselkontext mit positiven Gegenproben |
| Interne Chat-Gespräche, Nachrichten-/Laufbewertungen und Verlauf: `POST /api/v1/chat`, `/api/v1/chat/gespraeche`; `GET /api/v1/chat/gespraeche`, `/api/v1/chat/gespraeche/{id}`; Bewertungsoperationen unter `/api/v1/chat/` | `MandantenIsolationOpenApiTest.nachweise()` ordnet ID-Operationen `ChatSchritte.verlaufFehlerGegenprobe`, `ChatBewertungSchritte.fremdeBewertungWieUnbekannt` und `ChatSchritte.steuerBewertungFremderMandant` zu; `features/chat/` für Verlauf und Bewertungen |
| Chat-Werkzeuge einschliesslich `steuer_uebersicht` | `features/steuerunterlagen/chat-steuer.feature`: synthetische Datensätze in zwei Mandanten, SQL-Summen und Quellen aus dem angemeldeten Mandanten; Rollen und Jahresfreigabe werden separat verweigert, injizierte Parameter liefern keine Treffer ausserhalb des Kontexts |
| Wissensbasis: Index, Suche, Seiten, Versionen, Diff, eingehende Referenzen, Freigaben, Log, Export und Entwürfe samt Aktionen/Neuprüfung | `MandantenIsolationTest.wissensseitenBleibenBeimMandantenAusDerAnmeldung` und `importUndWissensRessourcenSindMandantengetrennt`; `features/wissen/` einschliesslich Szenarien aus Spec 04, Req 18.5 und 19.29 |
| Jahresexport: `/api/v1/exporte`, `/api/v1/exporte/{id}` und `/datei` | `MandantenIsolationTest.jahresexportIdsSindMandantengetrennt`; fremde und unbekannte Export-IDs sowie eigene positive Gegenprobe |
| Steuerübersicht, Markierungen, CSV/XLSX und Jahresfreigabe: `/api/v1/steuer/**`, `/api/v1/steuerjahre/{jahr}/export/csv`, `/api/v1/steuerjahre/{jahr}/export/xlsx`, `/api/v1/dokumente/{id}/steuer-markierungen/**` | `features/steuerunterlagen/markierungen.feature`, Szenarien mit `@req-1.4`, `@req-9.1` und `@req-9.2`; `features/steuerunterlagen/jahresfreigabe-rest.feature` und `rollen-jahresfreigabe.feature`. Fremde Dokument- und Markierungs-IDs werden mit den eigenen Gegenproben geprüft; Treuhänder-Zugriff wird mit gültiger, fehlender und widerrufener Jahresfreigabe geprüft |
| Steuer-Mappe: `POST /api/v1/steuerjahre/{jahr}/mappen`, `GET /api/v1/steuerjahre/{jahr}/mappen/{id}`, `GET /api/v1/steuerjahre/{jahr}/mappen/{id}/download`, `GET /api/v1/steuer-mappen/{id}` | `features/steuerunterlagen/mappe.feature`: fremder Mandant, Treuhänder mit und ohne beziehungsweise nach Widerruf der Jahresfreigabe. `SteuerMappeSchritte.mappeVerborgen` vergleicht fremde mit unbekannten IDs auf beiden Statuswegen und beim Download |
| Konfiguration: `/api/v1/konfiguration/**`, `/api/v1/dokumentarten/**`, `/api/v1/klassifikationen/**`, `/api/v1/regeln/**`, `/api/v1/mandant/einstellungen` | `MandantenIsolationTest.konfigurationsRessourcenSindWieUnbekannteIDsIsoliert`; `MandantenIsolationTest.konfigurationVersionenUndKommandoBleibenBeimGewaehltenMandanten`; `features/konfiguration/mandantenisolation.feature` (Spec 05). `mandanten-neue-wege.feature` prüft, dass die lokale Erstklassifizierung nur die Einstellung von `vhf-gsk` ändert und danach zurückgesetzt wird. |
| Lückenbericht und Vollständigkeit: `GET /api/v1/berichte/luecken`, `GET /api/v1/vollstaendigkeit`, `PUT/DELETE /api/v1/vollstaendigkeit/{regel}/{jahr}/luecken/{schluessel}` | `MandantenIsolationTest.lueckenberichtVerwendetAusschliesslichDieRegelnDesMandanten`; `VollstaendigkeitResourceTest.rechtePersistenzUndProtokollierung` vergleicht fremde und unbekannte Begründungskennungen; Tests zu den mandantengebundenen Regeln und Lücken in Spec 01/05 |
| Zugriffsprotokoll und Benutzer-Austritt: `GET /api/v1/protokoll`, `GET /api/v1/protokoll/benutzer`, `POST /api/v1/protokoll/benutzer/{benutzer}/austritt` | `MandantenIsolationTest.austrittEinerFremdenBenutzerkennungIstWieEineUnbekannteKennung`; Steuer-, Wissens- und Erfassungsfeatures prüfen zusätzlich die Protokollierung im jeweiligen Mandanten |
| API-Tokens: `GET/POST /api/v1/api-tokens`, `PUT/DELETE /api/v1/api-tokens/{tokenId}/gueltig-bis`, `DELETE /api/v1/api-tokens/{tokenId}`; Webseiten-Schlüssel; Lese-Token-Kontaktsuche `GET /api/v1/kontakte/treffer` | `MandantenIsolationTest.apiTokenAblaufUndWiderrufSindMandantengetrennt`; `features/sicherheit/mandanten-isolation.feature` und `webseiten-schluessel.feature`: Scope, Mandant, Webseite, Stufe und Referenzsicht mit Gegenproben. `mandanten-neue-wege.feature` vergleicht die Kontaktabfrage beider Lese-Tokens mit den Kontakten ihres jeweiligen Mandanten. |
| Eingang per SFTP (kein REST-Endpunkt) | `features/produktivimport/scan-eingang.feature`, insbesondere Szenarien zu Schlüsselzuordnung, Upload in die eigene Wurzel und Trennung zweier Mandanten; `SftpSitzungskontingentMarkierungenIntegrationTest.markierungenFolgenAusschliesslichDerBenutzerzuordnung` prüft, dass Kontingentmarkierungen nur anhand der konfigurierten Benutzerzuordnung in das richtige Mandantenschema gelangen. |
| Weitere tenantgebundene Ressourcen: `/api/v1/benutzer/**`, `/api/v1/mandant/einstellungen/**`, `/api/v1/rollen`, `/api/v1/quellen/**`, `/api/v1/importe/**`, `/api/v1/stapel/**`, `/api/v1/kontakte/**`, `/api/v1/dubletten/**`, `/api/v1/dokumente/belegnummer-aliase/**` | Die Operationen mit Pfadparametern sind in `MandantenIsolationOpenApiTest.nachweise()` den Methoden `VerwaltungIsolationTest`, `QuellenSchritte`, `StapelWebSchritte`, `MandantenIsolationTest` und `GeneratorSchritte.fremdeDublettenUndAliasseNichtErreichbar` zugeordnet; zusätzlich `features/verwaltung/`, `features/produktivimport/` und `features/kontakt/` |

Öffentliche Endpunkte ohne Mandantendaten (beispielsweise die Branding-Antwort) sind in
`MandantenIsolationOpenApiTest.OEFFENTLICHE_AUSNAHMEN` beziehungsweise der Endpunktinventar-
Prüfung ausdrücklich abgegrenzt. Neue Vertrauensgrenzen werden damit nicht eingeführt.

## Nachträge für die Isolationstests

- Die Operationen mit Pfadparametern, einschliesslich Konfiguration, Steuerübersicht, Steuer-
  Markierungen, Mappe, Jahresfreigabe, Wissensbasis, API-Tokens und Webseiten-Erfassung, bleiben
  durch `MandantenIsolationOpenApiTest` an die ausführbaren Nachweise gebunden.
- Die Mappenproben vergleichen den fremden Mandanten-Zugriff für die drei Status-/Downloadwege
  mit einer unbekannten ID; Treuhänderproben prüfen die Zugriffe mit, ohne und nach Widerruf einer
  Jahresfreigabe.
- Keine manuelle Prüfung gegen Staging oder produktive Systeme ist Bestandteil dieser Matrix.

# Handbuch für Entwickler von Webseiten

Dieses Handbuch beschreibt die serverseitige Anbindung einer Webseite an die
lesenden und erfassenden Endpunkte der Webseiten-Schnittstelle des Archivs.
Der verbindliche Vertrag ist
[public-v1.yaml](./public-v1.yaml). Bei Abweichungen gilt der Vertrag; er wird
je Hauptversion versioniert.

## 1. Sicherheitsmodell

Die Schnittstelle ist für Server-zu-Server-Aufrufe bestimmt. Das Archiv gibt
CORS nicht frei. Webseiten-Schlüssel gehören ausschliesslich auf den Server der
Webseite: nie in JavaScript, HTML, eine App oder in den Browser-Speicher.

Jeder Schlüssel ist an genau eine Webseite und einen Mandanten gebunden. Der
Mandant kommt aus dem Schlüssel, nicht aus einem Pfad, Query-Parameter oder
Header. Ein Schlüssel mit Scope `webseite-lesen` darf nur lesen und chatten;
`webseite-erfassung` darf nur erfassen. Lese- und Erfassungs-Endpunkte werden
nicht mit dem jeweils anderen Scope aufgerufen.

Das Archiv protokolliert Lesezugriffe ohne den Besucher-Hash aus
`X-Archiv-Client`. Die IP des Webseiten-Besuchers wird nie übermittelt oder
gespeichert. Beim Datei-Endpunkt wird laut Vertrag die gekürzte Absender-IP
protokolliert; abgelehnte Datei-Aufrufe mit `404`, `429` oder `503` nicht.

Der Lese-Schlüssel legt die höchste erlaubte Zugriffsstufe fest. Die Webseite
meldet die Stufe des aktuellen Besuchers mit `X-Archiv-Zugriff`. Das Archiv
liefert nur Dokumente, die veröffentlicht und archiviert sind, die
Vertraulichkeit `NORMAL` haben und deren Stufe höchstens der gemeldeten Stufe
entspricht. Kein Parameter kann diesen festen Filter erweitern.

## 2. Schlüssel, Rotation und Absendernetze

Der Betreiber stellt für jede Webseite einen eigenen Lese-Schlüssel aus. Der
Schlüssel wird bei der Erstellung genau einmal angezeigt; behandelt ihn wie ein
Passwort und speichert ihn nur in der serverseitigen Secret-Verwaltung eurer
Webseite. Der Schlüssel wird als Bearer-Token mit jeder Anfrage gesendet.

Bei einer Rotation werden alter und neuer Schlüssel während einer befristeten
Überlappung akzeptiert. Der Standard beträgt sieben Tage, die Überlappung darf
höchstens 30 Tage dauern. Stellt zuerst die Webseite auf den neuen Schlüssel um
und entfernt den alten nach Ende der Überlappung. Bei Verlust oder Verdacht auf
Offenlegung muss der Schlüssel widerrufen werden.

Der Betreiber kann einen Schlüssel auf Absendernetze einschränken. Diese
Einschränkung wird serverseitig konfiguriert und ist an die Webseite gebunden,
nicht an einen einzelnen Schlüssel. Ist sie aktiviert und fehlt die passende
Konfiguration, lehnt das Archiv die Anfrage ab. Eine Anfrage von ausserhalb der
erlaubten Netze wird wie ein ungültiger Schlüssel mit `401 NICHT_ANGEMELDET`
abgelehnt. Die Webseite muss den Webseiten-Schlüssel daher immer von ihrem
Server senden; ein Besucher darf ihn weder erhalten noch selbst an das Archiv
senden.

## 3. Header und Zugriffsstufen

Alle Lese-Anfragen benötigen:

```http
Authorization: Bearer <LESE_SCHLUESSEL>
```

`X-Archiv-Zugriff` ist optional. Zulässig sind genau diese kleingeschriebenen
Werte:

| Wert | Bedeutung |
| --- | --- |
| `oeffentlich` | Öffentliche Publikationen |
| `mitglieder` | Öffentliche und Mitglieder-Publikationen |
| `vorstand` | Öffentliche, Mitglieder- und Vorstandspublikationen |

Fehlt der Header, gilt `oeffentlich` – auch bei einem Schlüssel mit höherer
Stufe. Der Header darf nie eine höhere Stufe als der Schlüssel anfordern; das
ergibt `403 NICHT_ERLAUBT`. Ein unbekannter, anders geschriebener, leerer oder
mehrfach gesendeter Wert ergibt `400 ANFRAGE_UNGUELTIG`. Das Archiv kappt eine
ungültige oder zu hohe Stufe nicht stillschweigend.

`X-Archiv-Client` ist optional und wird vor allem für die Chat-Begrenzung
verwendet. Die Webseite bildet den Wert aus der Besucher-IP und einem
tagesaktuellen Salz als SHA-256. Gesendet werden genau 64 Hexziffern in
Kleinbuchstaben; die IP selbst wird dem Archiv nicht übermittelt. Ohne diesen
Header teilen sich Besucher den gemeinsamen Client-Zähler der Webseite.

```http
X-Archiv-Zugriff: mitglieder
X-Archiv-Client: <64_KLEINBUCHSTABIGE_HEXZEICHEN>
```

## 4. Endpunkte

Die Beispiele verwenden absichtlich den reservierten Platzhalter-Host
`archiv.example.invalid` und Umgebungsvariablen für Zugangsdaten. Ersetzt den
Host durch die für eure Integration bereitgestellte Adresse. Gebt Schlüssel
und vorsignierte Datei-URLs nie in Logs aus.

### Dokumente auflisten

`GET /public/v1/dokumente` liefert eine Seite sichtbarer Dokumente. Filter:
`reihe` (Code), `jahr`, `ausgabe` und je aktiver, öffentlich filterbarer
Klassifikation ein Query-Parameter mit ihrem Code (zum Beispiel
`fachgebiet=bad`). Wiederholte Werte derselben Klassifikation gelten als ODER,
verschiedene Klassifikationen als UND. Unbekannte Parameter und nicht
öffentlich filterbare Klassifikations-Codes werden ignoriert. `seite` beginnt
bei 1 (Standard 1, höchstens 9999), `pro_seite` ist 1 bis 100 (Standard 20),
`sortierung` ist `datum_ab` (Standard), `datum_auf` oder `titel`.

```sh
curl --get 'https://archiv.example.invalid/public/v1/dokumente' \
  --header "Authorization: Bearer $ARCHIV_LESE_SCHLUESSEL" \
  --header 'X-Archiv-Zugriff: mitglieder' \
  --data-urlencode 'reihe=MERKBLATT' \
  --data-urlencode 'jahr=2025' \
  --data-urlencode 'seite=1' \
  --data-urlencode 'pro_seite=20' \
  --data-urlencode 'sortierung=datum_ab'
```

Beispielantwort:

```json
{
  "eintraege": [
    {
      "id": "00000000-0000-4000-8000-000000000001",
      "titel": "Probe-Merkblatt",
      "reihe": {"code": "MERKBLATT", "name": "Merkblatt"},
      "ausgabe": "1",
      "jahr": 2025,
      "datum": "2025-03-01",
      "zugriff": "oeffentlich",
      "seiten": 2,
      "klassifikationen": []
    }
  ],
  "seite": 1,
  "proSeite": 20,
  "gesamt": 1
}
```

### Dokumente suchen

`GET /public/v1/suche` verlangt ein nicht leeres `q` (höchstens 200 Zeichen);
ein fehlender, leerer oder nur aus Leerraum bestehender Suchbegriff ergibt
`400 ANFRAGE_UNGUELTIG`. Der Endpunkt unterstützt
zusätzlich `reihe`, `jahr` und `ausgabe`. Die Suche liefert höchstens 30 Treffer
ohne Blättern. `degradiert: true` bedeutet, dass nur die Volltextsuche verwendet
wurde. `fundstelle` kann fehlen, wenn keine Seitenangabe bekannt ist (siehe
«Optionale Fundstelle»).

```sh
curl --get 'https://archiv.example.invalid/public/v1/suche' \
  --header "Authorization: Bearer $ARCHIV_LESE_SCHLUESSEL" \
  --header 'X-Archiv-Zugriff: oeffentlich' \
  --data-urlencode 'q=Merkblatt zum Wandern' \
  --data-urlencode 'reihe=MERKBLATT'
```

Beispielantwort:

```json
{
  "treffer": [
    {
      "id": "00000000-0000-4000-8000-000000000001",
      "titel": "Probe-Merkblatt",
      "reihe": {"code": "MERKBLATT", "name": "Merkblatt"},
      "ausgabe": "1",
      "jahr": 2025,
      "datum": "2025-03-01",
      "zugriff": "oeffentlich",
      "seiten": 2,
      "klassifikationen": [],
      "auszug": "Ein kurzer Auszug aus dem Dokument.",
      "fundstelle": {"seite": 1},
      "rang": 1
    }
  ],
  "degradiert": false
}
```

### Dokumentdetails abrufen

`GET /public/v1/dokumente/{id}` liefert die sichtbaren Metadaten und einen
Auszug (höchstens 300 Zeichen) und die öffentlich filterbaren Klassifikationen.
Eine ungültige oder unbekannte ID sowie ein Dokument ausserhalb des festen
Filters ergeben dieselbe `404`-Antwort.

```sh
curl 'https://archiv.example.invalid/public/v1/dokumente/00000000-0000-4000-8000-000000000001' \
  --header "Authorization: Bearer $ARCHIV_LESE_SCHLUESSEL" \
  --header 'X-Archiv-Zugriff: oeffentlich'
```

Beispielantwort:

```json
{
  "id": "00000000-0000-4000-8000-000000000001",
  "titel": "Probe-Merkblatt",
  "reihe": {"code": "MERKBLATT", "name": "Merkblatt"},
  "ausgabe": "1",
  "jahr": 2025,
  "datum": "2025-03-01",
  "zugriff": "oeffentlich",
  "seiten": 2,
  "auszug": "Ein kurzer Auszug aus dem Dokument.",
  "klassifikationen": []
}
```

### Filterwerte abrufen

`GET /public/v1/filter` liefert Reihen (Code und Name) sowie öffentlich
filterbare Klassifikationen samt aktiven Werten, jeweils nur, wenn der feste
Sichtfilter mindestens ein passendes Dokument liefert. Nicht öffentlich
filterbare Klassifikationen und Werte ohne sichtbare Dokumente werden nicht
genannt.

```sh
curl 'https://archiv.example.invalid/public/v1/filter' \
  --header "Authorization: Bearer $ARCHIV_LESE_SCHLUESSEL" \
  --header 'X-Archiv-Zugriff: mitglieder'
```

Beispielantwort:

```json
{
  "reihen": [
    {"code": "MERKBLATT", "name": "Merkblatt"}
  ],
  "klassifikationen": [
    {
      "code": "fachgebiet",
      "name": "Fachgebiet",
      "werte": [{"code": "bad", "name": "Bad"}]
    }
  ]
}
```

### Änderungen abrufen

`GET /public/v1/aenderungen` liefert Änderungen ab dem optionalen Cursor
`seit`. Ohne Cursor liefert die Antwort keine Einträge, sondern nur den aktuellen
Cursor. Für einen vollständigen Abgleich holt die Webseite zuerst diesen Cursor,
lädt danach ihren Bestand und fragt anschliessend Änderungen ab diesem Cursor
ab. `max` begrenzt die Antwort auf 1 bis 500 Einträge (Standard 100); der
Antwort-Cursor ist undurchsichtig und wird für die nächste Anfrage unverändert
als `seit` übergeben. Ein Cursor, der älter als 90 Tage ist, ergibt
`410 CURSOR_ABGELAUFEN`; dann verwirft die Webseite ihren Bestand und beginnt
den Abgleich ohne Cursor neu.

Der Feed verwendet die höchste Stufe des Lese-Schlüssels; `X-Archiv-Zugriff`
und `X-Archiv-Client` werden dafür nicht ausgewertet. Er enthält nur
`dokumentId`, `art`, `stufe` und `zeit`, ohne Dokumentinhalte. `art` ist
`SICHTBAR`, `GEAENDERT` oder `NICHT_SICHTBAR`: ein Dokument wurde sichtbar,
änderte sich als sichtbares Dokument oder ist nicht mehr sichtbar. Ab der
gemeldeten Stufe verwirft die Webseite ihren Cache.
Das mitgelieferte WordPress-Plugin behandelt eine unbekannte `art` als
ungültige Feed-Antwort: Es invalidiert den Lese-Cache, verwirft die Seite und
übernimmt deren Cursor nicht. Der Feed wird vorübergehend als nicht verfügbar
behandelt; der Plugin-Code muss für eine neue Art angepasst werden.

```sh
curl --get 'https://archiv.example.invalid/public/v1/aenderungen' \
  --header "Authorization: Bearer $ARCHIV_LESE_SCHLUESSEL" \
  --data-urlencode 'seit=djEuMS4x' \
  --data-urlencode 'max=100'
```

```json
{
  "eintraege": [
    {
      "dokumentId": "00000000-0000-4000-8000-000000000001",
      "art": "GEAENDERT",
      "stufe": "oeffentlich",
      "zeit": "2025-03-01T10:00:00Z"
    }
  ],
  "cursor": "djEuMS4x"
}
```

### Alte URL auf ein Dokument abbilden

`GET /public/v1/umleitung?url=...` sucht die Zuordnung einer bisherigen
Webseiten-URL. Die URL darf ein Pfad oder eine vollständige URL sein; ausgewertet
wird der normalisierte Pfad. Die Antwort enthält ausschliesslich `dokumentId`.
Die Webseite baut daraus ihren eigenen Link zur Dokumentseite.

```sh
curl --get 'https://archiv.example.invalid/public/v1/umleitung' \
  --header "Authorization: Bearer $ARCHIV_LESE_SCHLUESSEL" \
  --header 'X-Archiv-Zugriff: oeffentlich' \
  --data-urlencode 'url=/archiv/alte-ausgabe.pdf'
```

Beispielantwort:

```json
{
  "dokumentId": "00000000-0000-4000-8000-000000000001"
}
```

### Öffentlicher Datei-Link oder geschützter Stream

`GET /public/v1/dokumente/{id}/datei` wählt die Auslieferung nach der Stufe des
Dokuments. Die Details enthalten `zugriff`, damit die Webseite weiss, welche
Antwort sie erwartet:

- `oeffentlich`: `200 application/json` mit einer vorsignierten URL und
  `gueltigBis`. Die URL ist höchstens fünf Minuten gültig und selbst ein
  Zugangsschlüssel: nicht speichern, loggen oder an andere weitergeben.
- `mitglieder` oder `vorstand`: `200 application/pdf` als Stream direkt an den
  Webseitenserver, nie als Speicher-URL. Der Webseitenserver reicht die Blöcke
  an den Besucher weiter, ohne die ganze Datei im Speicher oder in einer
  temporären Datei abzulegen.

Öffentliche Datei-URL abfragen:

```sh
curl 'https://archiv.example.invalid/public/v1/dokumente/00000000-0000-4000-8000-000000000001/datei' \
  --header "Authorization: Bearer $ARCHIV_LESE_SCHLUESSEL" \
  --header 'X-Archiv-Zugriff: oeffentlich'
```

Beispielantwort:

```json
{
  "url": "https://datei.example.invalid/vorsigniert/platzhalter",
  "gueltigBis": "2026-12-01T12:05:00Z"
}
```

Geschützten Stream abfragen (dieser Prüfaufruf verwirft den Körper):

```sh
curl --silent --show-error --dump-header - --output /dev/null \
  'https://archiv.example.invalid/public/v1/dokumente/00000000-0000-4000-8000-000000000001/datei' \
  --header "Authorization: Bearer $ARCHIV_LESE_SCHLUESSEL" \
  --header 'X-Archiv-Zugriff: mitglieder'
```

Beispielantwort-Header:

```http
HTTP/1.1 200 OK
Content-Type: application/pdf
Content-Length: <DATEIGROESSE_IN_BYTES>
Cache-Control: private, no-store
X-Content-Type-Options: nosniff
Content-Disposition: inline
Accept-Ranges: none
```

Alle Antworten der Webseiten-Schnittstelle tragen `X-Content-Type-Options:
nosniff`. Eine pauschale `Cross-Origin-Resource-Policy` wird hier nicht gesetzt;
die Schnittstelle bleibt ohne CORS-Freigabe und wird serverseitig aufgerufen.

Der Stream enthält die ganze Datei in Blöcken von 64 KiB. Ein `Range`-Header
wird ignoriert; die Antwort bleibt `200` mit der vollständigen Datei. `HEAD`
wird mit `405` abgelehnt. Pro Lese-Schlüssel und insgesamt sind höchstens acht
Streams gleichzeitig offen; bei voller Kapazität antwortet das Archiv mit
`429 ZU_VIELE_ANFRAGEN` und `Retry-After: 5`. Ein abgebrochener oder zu lange
inaktive Stream wird beendet; ein nicht erreichbarer Speicher ergibt
`503 SPEICHER_NICHT_ERREICHBAR` mit `Retry-After`.
Fehlt temporärer Speicherplatz für einen Upload, antwortet das Archiv mit
`503 SPEICHERPLATZ_FEHLT` und `Retry-After: 30`; nach der Wartezeit kann der
Upload erneut versucht werden.

Links auf Dokumentseiten – auch aus Listen, Suche, Umleitungen und Chatquellen –
erstellt die Webseite selbst aus der Dokument-ID. Der Datei-Endpunkt liefert
keine Seiten-URL.

### Öffentlichen Chat abfragen

`POST /public/v1/chat` nimmt `frage` (nach Trim 1 bis 500 Zeichen) und optional
eine UUID `gespraechId` entgegen. `curl --no-buffer` gibt die Server-Sent Events
(SSE) fortlaufend aus.

```sh
curl --no-buffer 'https://archiv.example.invalid/public/v1/chat' \
  --request POST \
  --header "Authorization: Bearer $ARCHIV_LESE_SCHLUESSEL" \
  --header 'X-Archiv-Zugriff: mitglieder' \
  --header "X-Archiv-Client: $ARCHIV_CLIENT_HASH" \
  --header 'Accept: text/event-stream' \
  --header 'Content-Type: application/json' \
  --data '{"frage":"Welche Merkblätter gibt es?","gespraechId":null}'
```

Beispielstream:

```text
event: werkzeug
data: {"werkzeug":"dokumente_suchen"}

event: text
data: {"delta":"Ich habe ein passendes Merkblatt gefunden."}

event: quellen
data: [{"dokumentId":"00000000-0000-4000-8000-000000000001","titel":"Probe-Merkblatt","reihe":{"code":"MERKBLATT","name":"Merkblatt"},"ausgabe":"1","jahr":2026,"fundstelle":{"seite":3}}]

event: fertig
data: {"gespraechId":"00000000-0000-4000-8000-000000000002","hinweis":"Antworten werden automatisch aus Verbandsdokumenten erstellt. Massgebend sind die verlinkten Originaldokumente; für verbindliche Auskünfte wenden Sie sich bitte an die Geschäftsstelle."}
```

`werkzeug` kann für eine Anzeige wie «Suche läuft» verwendet werden. Den Text
gibt das Archiv erst nach der Prüfung der Quellen aus, darum kommt er als ein
einziges `text`-Ereignis und nicht wortweise. `quellen` kommt genau einmal
unmittelbar vor `fertig`. Jede Quelle enthält `dokumentId`, Titel, Reihe,
Ausgabe, Jahr und Fundstelle – keine URL; `jahr` und `fundstelle` können `null`
sein. Verlinkt die Quelle auf eine Dokumentseite, die eure Webseite selbst aus
`dokumentId` bildet. Zeigt im Chatfenster den Text aus `fertig.hinweis`
unverändert an (je Mandant konfiguriert, oben der Wortlaut für VHF/GSK).

Bei einem Fehler nach Beginn des Streams folgt stattdessen ein `fehler`-Ereignis
mit festem Meldungstext; darauf folgt kein `fertig`. Eine fremde, abgelaufene
oder unbekannte Gesprächs-ID beginnt ein neues Gespräch. Ein Stufenwechsel
beginnt ebenfalls ein neues Gespräch, damit kein Verlauf einer höheren Stufe
weitergegeben wird.

Findet der Chat keine passende Publikation, bleibt `quellen` leer. Die Antwort
sagt das und verweist auf die Geschäftsstelle.

**Speicherung und Aufbewahrung.** Für den Besucher ist der Chat anonym. Das
Archiv speichert befristet die bereinigte Frage, die Quellen und die Tokens. Die
Frist beträgt standardmässig 90 Tage; der Betreiber kann sie je Mandant
abweichend festlegen. Client-Hash, IP, Antwort und Gespräch werden nie
gespeichert. Ein Gespräch lebt höchstens 30 Minuten im Speicher des Archivs. Der
Datenschutzhinweis der Webseite muss das berücksichtigen.

**Tages- und Monatsbudget.** Der Betreiber begrenzt Chat und Wissenschat je
Mandant nach Tokens. Das Tageskontingent ist standardmässig rund ein
Dreissigstel des Monatsbudgets, damit die Nutzung über einen typischen Monat
verteilt bleibt; das Monatsbudget bleibt die zusätzliche Obergrenze. Ist eine
Grenze aufgebraucht, antwortet der Chat mit `429 BUDGET` (siehe Abschnitt 5);
Liste, Suche und Details bleiben nutzbar.

### Öffentlichen Wissenschat abfragen

`POST /public/v1/wissen/chat` verwendet denselben Lese-Schlüssel, dieselben
Grenzen und dasselbe Tages- und Monatsbudget wie der öffentliche Chat. Der Betreiber aktiviert ihn je Mandant mit
`archiv.mandant.<code>.oeffentlich.wissenschat=true`; standardmässig ist er aus.
Er berücksichtigt nur ausdrücklich freigegebene Seiten mit ausschliesslich
öffentlichen Quellen der Vertraulichkeit NORMAL.

Die Webseite zeigt vor dem Eingabefeld den Hinweis «Bitte geben Sie keine
Personendaten ein.» an. Bereinigte Frage und Antwort bleiben für Folgefragen
ausschliesslich im Arbeitsspeicher und werden spätestens 30 Minuten nach der
letzten Frage gelöscht. Sie werden nie auf Platte, in Logs oder in der
Datenbank gespeichert.

Der JSON-Körper enthält `frage` und optional `gespraechId`. Eine gültige,
gebundene Gesprächs-ID setzt das höchstens 30 Minuten im Speicher gehaltene
Gespräch fort; eine unbekannte, abgelaufene oder fremde ID beginnt ohne Hinweis
ein neues Gespräch. Die SSE-Ereignisse entsprechen dem Chat oben; `quellen`
enthält Seiten mit `titel`, `pfad` und `belege` (je Beleg `dokumentId`,
`titel`, `reiheCode`, `reiheName`, `ausgabe`); den Dokumentlink bildet die
Webseite aus der ID. Quellen und Antwort kommen erst nach erneuter Prüfung;
bei einem Entzug oder einer Änderung der bisher verwendeten Quellen wird die
Fortsetzung vor einem weiteren Modellaufruf verworfen; bei einer Änderung
während der Frage endet der Stream mit `fehler`.

Das persistierte Fragenprotokoll enthält keine Freitextfrage und keine
Quellentitel, sondern eine feste Ereignisbezeichnung, Quellen-IDs und
Tokenzahlen. Gesprächsfragen und -antworten bleiben nur befristet im
Arbeitsspeicher; erkannte Kontaktangaben werden vor dem Merken entfernt.
Das bestehende WordPress-Plugin nutzt den Archivchat; eine Anbindung an diesen
Wissenschat ist nicht Teil dieser Umsetzung.

### Erfassung über Webseiten-Schlüssel

Alle folgenden Routen benötigen `Authorization: Bearer <ERFASSUNGS_SCHLUESSEL>`
mit dem Scope `webseite-erfassung`. `X-Archiv-Zugriff` und
`X-Archiv-Client` gehören nicht zu diesen Aufrufen. `X-Archiv-Bearbeiter` ist
bei den unten genannten Aktionen erforderlich; die Kennung muss zuvor mit
`PUT /public/v1/erfassung/bearbeiter/{kennung}` gemeldet worden sein. Änderungen
mit `If-Match` müssen den ETag des zuletzt gelesenen Dokuments unverändert
zurücksenden. Der Archiv-Dateiname wird weder angenommen noch ausgegeben.

| Endpunkt | Parameter und Anfrage | Erfolg |
| --- | --- | --- |
| `PUT /public/v1/erfassung/bearbeiter/{kennung}` | Pfad `kennung`: 1–64 Zeichen aus `A–Z`, `a–z`, Ziffern, `. _ : @ -`; JSON `{ "name": "…" }`, Name 1–200 Zeichen. | `204` |
| `POST /public/v1/erfassung/dokumente` | Header `X-Archiv-Bearbeiter`; Multipart mit genau einem Dateiteil `datei`, Pflichttext `referenz` (1–100 Zeichen) und optionalem Text `hinweis` (höchstens 1'000 Zeichen). Keine URL oder weiteren Teile; Datei höchstens 50 MiB. | `202` für neu angelegt, `200` für idempotenten Upload oder Dublette. Bei einem zugeordneten Dokument kommen `Location` und `ETag`. |
| `GET /public/v1/erfassung/dokumente` | Ohne `referenz`: Filter `status`, `reihe`, `jahr`, `veroeffentlicht` (`true`/`false`) und `q` (höchstens 200 Zeichen); `seite` ab 0 (Standard 0), `groesse` 1–100 (Standard 20). Mit `referenz` (1–100 Zeichen) nur den Status dieser Webseiten-Referenz abrufen; keine weiteren Filter kombinieren. `dateiname` ist nicht unterstützt und ergibt 400. | `200`, Liste oder Status; beim Status mit `ETag`. |
| `GET /public/v1/erfassung/dokumente/{id}` | UUID `id`; Header `X-Archiv-Bearbeiter`. | `200`, Details ohne Dateiname und mit `ETag`. |
| `PATCH /public/v1/erfassung/dokumente/{id}` | UUID `id`; `If-Match` und `X-Archiv-Bearbeiter`; JSON-Felder: `art`, `titel`, `datum`, `partnerId`, `projekt`, `tags`, `vertraulichkeit`, `geschaeftsjahr`, `belegnummer`, `richtung`, `betrag`, `waehrung`, `faelligkeit`, `qrReferenz`, `konto`, `gueltigAb`, `gueltigBis`, `kuendigungsfrist`, `naechsteFrist`, `zusatz` und `grund`. `personBenutzer`, `dateiname`, `zusatz.veroeffentlicht` und unbekannte Felder sind unzulässig; `zusatz` ersetzt die bisherigen Formularfelder. Bei archivierten Dokumenten ist `grund` Pflicht. | `200`, geänderte Details und neuer `ETag`. |
| `GET /public/v1/erfassung/eingangskorb` | `seite` ab 0 (Standard 0); `groesse` 1–100 (Standard 20). | `200`, Liste ohne Dateinamen. |
| `GET /public/v1/erfassung/dokumentarten` | Keine Parameter. | `200`, aktive Dokumentarten samt Formularfeldern. |
| `POST /public/v1/erfassung/dokumente/{id}/bestaetigen` | UUID `id`; `If-Match` und `X-Archiv-Bearbeiter`; JSON-Felder: `personBenutzer`, `art`, `titel`, `datum`, `partnerId`, `projekt`, `tags`, `vertraulichkeit`, `geschaeftsjahr`, `belegnummer`, `richtung`, `betrag`, `waehrung`, `faelligkeit`, `qrReferenz`, `konto`, `gueltigAb`, `gueltigBis`, `kuendigungsfrist`, `naechsteFrist`, `zusatz`, `ohnePdfa` und `fristAbgelaufenAkzeptiert`. `dateiname`, `zusatz.veroeffentlicht`, unbekannte Felder und `probeBewertungen` sind unzulässig. Pflichtfelder und Zusatzfelder hängen von der Dokumentart ab. | `202`, Archivierung eingereiht, Details und neuer `ETag`. |
| `GET /public/v1/erfassung/dokumente/{id}/datei` | UUID `id`; Header `X-Archiv-Bearbeiter`; kein `Range`. | `200`, Dateistream (PDF/A, sonst erstes Original); kein Speicher-Link. `HEAD` wird mit `405` abgelehnt. |
| `POST /public/v1/erfassung/dokumente/{id}/veroeffentlichen` | UUID `id`; `If-Match` und `X-Archiv-Bearbeiter`; kein Anfragekörper. | `200`, veröffentlichtes Dokument und neuer `ETag`. |
| `POST /public/v1/erfassung/dokumente/{id}/zurueckziehen` | UUID `id`; `If-Match` und `X-Archiv-Bearbeiter`; kein Anfragekörper. | `200`, zurückgezogenes Dokument und neuer `ETag`. Das Dokument wird nicht gelöscht. |
| `POST /public/v1/erfassung/dokumente/{id}/wiederholen` | UUID `id`; `If-Match` und `X-Archiv-Bearbeiter`; kein Anfragekörper. | `202`, Auftrag eingereiht und neuer `ETag`. |
| `GET /public/v1/erfassung/aenderungen` | Optional `seit` (Cursor unverändert weiterreichen) und `max` 1–500 (Standard 100). Der Feed verwendet die Stufe des Schlüssels und ignoriert `X-Archiv-Zugriff` sowie `X-Archiv-Client`; ein Cursor nach der Aufbewahrungsfrist von 90 Tagen ergibt 410. | `200`, Änderungen mit Dokument-ID, Referenz, Status, Fehlercode, Version und Zeit sowie nächstem Cursor. |

Die genauen Antwortfelder, Fehlerantworten und JSON-Schemata stehen im
[Vertrag](./public-v1.yaml). Bei `If-Match`-Aktionen sind fehlender ETag
(`428 VERSION_FEHLT`) und ein inzwischen veralteter ETag
(`412 VERSION_KONFLIKT`) unterschiedliche Fälle.

## 5. Fehler und Wiederholung

Fehlerantworten mit Fehlercode sind Problem Details nach RFC 9457 mit dem
Medientyp `application/problem+json`. Ausgewertet wird `fehlercode`, nicht der
deutsche Text. Die Antwort enthält `type`, `title`, `status`, `detail`,
`instance` und `fehlercode`; Titel und Detail sind feste Texte und enthalten
keine Anfragewerte oder internen Angaben. Ausnahme: `HEAD` auf einem der
Datei-Endpunkte liefert nur `405` und `Allow: GET`, ohne Antwortkörper.

| HTTP | Fehlercode | Behandlung auf der Webseite |
| --- | --- | --- |
| 400 | `ANFRAGE_UNGUELTIG`, `METADATEN_ZU_LANG` | Anfrage korrigieren; den gesendeten Wert nicht ungeprüft anzeigen. |
| 401 | `NICHT_ANGEMELDET` | `WWW-Authenticate: Bearer`; Schlüsselkonfiguration prüfen und Betreiber kontaktieren. Die Antwort unterscheidet fehlende, falsche, abgelaufene und widerrufene Schlüssel nicht. |
| 403 | `NICHT_ERLAUBT`, `ESKALATION_VERBOTEN` | Scope und angeforderte Stufe prüfen; keine Wiederholung ohne Änderung. |
| 403 | `MANDANT_FEHLT` | Der Mandant des Schlüssels ist nicht nutzbar (zum Beispiel deaktiviert). Betreiber kontaktieren; nicht wiederholen. |
| 403 | `WISSEN_NICHT_FREIGESCHALTET` | Nur beim Wissenschat: Betreiber muss die Funktion für den Mandanten freischalten. |
| 404 | `NICHT_GEFUNDEN` | Dokument oder Zuordnung als nicht verfügbar behandeln, ohne Existenz eines geschützten Dokuments anzudeuten. |
| 405 | `ANFRAGE_UNGUELTIG` | Nur das im Vertrag angegebene HTTP-Verb verwenden. Ausnahme: `HEAD` auf einem Datei-Endpunkt liefert `Allow: GET` ohne Antwortkörper und damit ohne Fehlercode. |
| 409 | `REFERENZ_VERGEBEN`, `STATUS_KONFLIKT`, `BELEGNUMMER_VERGEBEN`, `DUBLETTE_OFFEN`, `DUBLETTE_PRUEFUNG_AUSSTEHEND` oder `FRIST_ABGELAUFEN` | Konflikt gemäss betroffener Erfassungsaktion beheben; aktuellen Status laden und nicht unverändert wiederholen. |
| 410 | `CURSOR_ABGELAUFEN` | Den lokalen Cache verwerfen und den Änderungs-Feed ohne `seit` neu initialisieren. |
| 412 | `VERSION_KONFLIKT` | Dokument neu laden und die Änderung mit dem aktuellen `ETag` erneut prüfen. |
| 413 | `DATEI_ZU_GROSS` | Datei oder Anfragekörper verkleinern; die Höchstgrenze für einen einzelnen Webseiten-Upload beträgt 50 MiB. |
| 415 | `DATEITYP_UNBEKANNT` oder `MEDIENTYP_FALSCH` | Unterstützten Datei- beziehungsweise Anfrage-Medientyp senden. |
| 422 | `DATEI_UNGUELTIG`, `PFLICHTFELD_FEHLT`, `PARTNER_UNBEKANNT`, `ZUSATZ_UNGUELTIG`, `KLASSIFIKATION_UNGUELTIG` oder `REGEL_VERLETZT` | Datei, Pflichtfelder, Partnerangabe und zur Dokumentart passende Zusatzfelder und Klassifikationen korrigieren. |
| 428 | `VERSION_FEHLT` | Beim Ändern, Bestätigen, Veröffentlichen, Zurückziehen oder Wiederholen den zuletzt gelieferten `ETag` als `If-Match` mitsenden. |
| 429 | `ZU_VIELE_ANFRAGEN` | `Retry-After` (Sekunden) abwarten. Bei lesenden Endpunkten bis dahin nur einen bewusst serverseitig zwischengespeicherten Inhalt derselben Stufe anzeigen. |
| 429 | `BUDGET` | Gilt für den Chat und enthält kein `Retry-After`; zeige «Der Chatbot ist ausgelastet – die Suche funktioniert weiterhin.» |
| 500 | `INTERNER_FEHLER` | Nicht wiederholen, bis die Ursache geklärt ist; die Fehler-ID aus `instance` dem Betreiber melden. |
| 503 | `UEBERLASTET` | `Retry-After` abwarten und dann erneut versuchen. |
| 503 | `SPEICHER_NICHT_ERREICHBAR` | Betrifft Datei-Aufrufe und Uploads; `Retry-After` abwarten. |
| 503 | `SPEICHERPLATZ_FEHLT` | Upload wegen temporär fehlendem Speicherplatz abgelehnt; `Retry-After: 30` abwarten und dann erneut versuchen. |

Bei `ZU_VIELE_ANFRAGEN` kann `grund` den begrenzten Bereich nennen. Im Chat
stehen insbesondere `STUNDENLIMIT` und `LAEUFT`, beim Lesen `ANFRAGEN` und
`SUCHE`, beim Upload auch `UPLOADS` (Werte siehe «Grenzen»). Unbekannte neue `fehlercode`- oder
`grund`-Werte müssen ohne
Sonderbehandlung anhand des HTTP-Status behandelt werden. Fehler dürfen nicht
durch rasche automatische Wiederholungen verstärkt werden.

Nach Beginn eines Chat-Streams ist ein HTTP-Statuswechsel nicht mehr möglich.
Behandle deshalb das SSE-Ereignis `fehler` ebenfalls und zeige nur dessen
festen Meldungstext.

### Grenzen

Das Archiv begrenzt die Anfragen. Die Werte unten sind **Startwerte des
Betreibers**, keine Zusage des Vertrags: Der Betreiber kann sie je Betrieb
ändern, und die Suchgrenze ist vorsichtig geschätzt (Entscheid offen). Die
Webseite darf sich nicht auf genau diese Zahlen verlassen, sondern muss `429`
mit `Retry-After` immer behandeln.

| Bereich | Startwert | `grund` bei 429 |
| --- | --- | --- |
| Lesen (Liste, Details, Filter, Umleitung) | 20 Anfragen je Sekunde und Lese-Schlüssel, Spitze 100 (Token-Bucket) | `ANFRAGEN` |
| Suche | 2 Anfragen je Sekunde und Lese-Schlüssel, Spitze 10 (Token-Bucket) | `SUCHE` |
| Chat je Besucher | 20 Fragen je Stunde und `X-Archiv-Client` | `STUNDENLIMIT` |
| Chat je Webseite | 600 Fragen je Stunde und Webseite | `STUNDENLIMIT` |
| Chat gleichzeitig | eine laufende Frage je Client, höchstens drei je Mandant (Chat und Wissenschat zusammen); ein so abgelehnter Versuch zählt zu den 20 Fragen je Stunde des Besuchers | `LAEUFT` |
| Datei-Streams | höchstens 8 gleichzeitig (insgesamt und je Lese-Schlüssel) | kein `grund` |
| Uploads | je Erfassungs-Schlüssel 120 Uploads je Stunde; Token-Bucket mit Spitze 120, gleichmässig aufgefüllt | `UPLOADS` |
| Upload-Daten | je Erfassungs-Schlüssel 1 GiB je gleitender Stunde; der gesamte Anfragekörper zählt, nicht nur die Datei | `UPLOADS` |

Bei `429` wartet die Webseite die Sekunden aus `Retry-After` ab und wiederholt
erst danach, ohne Parallelität zu erhöhen. Das Monatsbudget des Chats ist eine
eigene Grenze (`BUDGET`, ohne `Retry-After`).
Für Uploads gilt zusätzlich die allgemeine Erfassungsgrenze. Ist die Länge des
Anfragekörpers unbekannt, wird sie vorsorglich mit der maximalen Anfragegrösse
angerechnet. Auch bei einem späteren Fehler bleibt die Reservierung für das
Zeitfenster bestehen.

## Optionale Fundstelle

`fundstelle` kann in Suchtreffern fehlen, wenn keine plausible Seitenangabe
bekannt ist. Behandle das Feld deshalb immer als optional; das Suchbeispiel
oben zeigt einen Treffer mit Seitenangabe.

## 6. Zwischenspeicherung

Jede Antwort der Schnittstelle – auch Fehlerantworten – enthält
`Cache-Control: no-store` (der Datei-Stream sendet `private, no-store`). Browser, CDN und HTTP-Proxy dürfen die Antwort daher
nicht automatisch zwischenspeichern. Eine Webseite darf nur dann bewusst in
ihrer serverseitigen Anwendungslogik cachen, wenn sie die Stufe als Teil des
Cache-Schlüssels verwendet. `oeffentlich`, `mitglieder` und `vorstand` sind
getrennte Cache-Bereiche; ein Eintrag einer höheren Stufe darf nie für eine
niedrigere Stufe ausgegeben werden. Dokument-Links und vorsignierte Datei-URLs
sind keine Cache-Inhalte.

## 7. Änderungen und Versionierung

Innerhalb von `/public/v1` sind nur additive Änderungen erlaubt. Entfernte oder
umbenannte Felder, geänderte Typen, neue Pflichtparameter und neue Werte nicht
erweiterbarer Felder benötigen eine neue Hauptversion, zum Beispiel
`/public/v2`. Die alte Hauptversion bleibt ab Bereitstellung der neuen
mindestens sechs Monate verfügbar.

Ignoriert unbekannte Antwortfelder. Bei Feldern, die der Vertrag ausdrücklich
als erweiterbar kennzeichnet, muss die Webseite unbekannte Werte als allgemeinen
Fall behandeln. Bei Fehlern entscheidet der HTTP-Status, danach der bekannte
`fehlercode`; Meldungstexte sind nicht stabil.

## 8. Checkliste «Anbindung abgenommen»

- [ ] Alle Aufrufe gehen vom Webseitenserver aus; Schlüssel sind nie im Browser.
- [ ] Der Lese-Schlüssel gehört zur richtigen Webseite und zum richtigen Mandanten.
- [ ] Rotation wurde mit Überlappung getestet; der alte Schlüssel wird danach entfernt.
- [ ] Eine allfällige Absendernetz-Einschränkung ist durch den Betreiber eingerichtet.
- [ ] Zugriffsstufen und die Ablehnung einer zu hohen oder falsch geschriebenen Stufe sind geprüft.
- [ ] Liste, Suche, Details, Filter und Umleitung verwenden nur die Antworten des Vertrags.
- [ ] Links auf Dokumentseiten werden auf der Webseite aus der Dokument-ID gebildet.
- [ ] Eine vorsignierte Datei-URL wird weder gespeichert noch protokolliert oder weitergegeben.
- [ ] Der Chat zeigt den Quellenhinweis, verlinkt Quellen über `dokumentId` und begrenzt Fragen auf 500 Zeichen.
- [ ] `no-store`, stufengetrennte serverseitige Anwendungs-Caches und die Fehlerfälle 401, 403, 404, 429 und 503 sind geprüft.
- [ ] Unbekannte Antwortfelder und erweiterbare Werte werden verträglich behandelt.

Im Repository [VHF-GSK](https://github.com/Urinet-ch/VHF-GSK) liegt ein
separater [Anbindungstest](https://github.com/Urinet-ch/VHF-GSK/tree/main/tools/anbindungstest).
Er wird hier nur referenziert und nicht kopiert.

# Design Document — 12 Startseite pro Benutzer gestalten

## Status und Umfang
Spec vom 06.12.2026 nach Fabians Auftrag vom selben Tag. Der ursprüngliche Spec-PR änderte nur Dokumentation; die
Tabellen, API und Oberfläche sind seither umgesetzt, ohne die Rechte zu ändern (Aufgaben 39–42). Die Entscheide OE-1 bis
OE-7 (Abschnitt «Entscheide») hat Fabian am 06.12.2026 nach Empfehlung getroffen (Aufgabe 39.1 erledigt). Die manuelle
Abnahme auf iPhone und Computer (Aufgabe 41.4) steht noch aus.

Ziel: Jeder Benutzer gestaltet die Schnellansicht seiner Startseite selbst, indem er Elemente als Favorit nach oben holt
oder ausblendet. Die Anpassung gilt geräteübergreifend, ändert nie Rechte und speichert nur Element-IDs.

## Bestandsaufnahme
| Baustein | Bestand und Fundstelle | Folge für Spec 12 |
| --- | --- | --- |
| Startseite | `frontend/src/app/start/start.ts`: Seitenkopf mit Gruss (Zeilen 45–50), Einführung als Karte (104–142), Kacheln je Gruppe als `<section>` mit `<h3>` und `<ul class="kacheln">` (168–197), Hinweis «Kein Zugang» ohne Kacheln (198–205). Route `''` in `app.routes.ts:16`. | Die Kacheln sind die «Schnellansicht» des Auftrags; der Begriff kommt im Code bisher nicht vor. Struktur aus Überschriften und Listen bleibt (9.4). |
| Auswahl der Kacheln | `start.ts:426–430` filtert `MENUE` mit `anmeldung.darf(aktion)` und blendet `/steuer` ohne `SteuerFunktion.verfuegbar()` aus; dieselbe Regel in `app.ts:102–106` für die Seitenleiste. `darf` (`anmeldung.service.ts:136–139`) prüft Anmeldung, Mandant, Rolle nach `rechte.ts` und für Wissensaktionen `wissenVerfuegbar` (`mandant-funktionen.ts:57–61`, geladen mit `GET /api/v1/mandant/funktionen` in Zeile 176). Steuer: `steuer-funktion.ts:19–20,44`, `GET /api/v1/steuer/uebersicht/verfuegbar`. | «Sichtbares Element» = genau diese Regel. Die Personalisierung setzt danach an und kann nur weglassen oder umordnen (Requirement 5). |
| Menüpunkte | `frontend/src/app/gemeinsam/navigation.ts`: `Menuepunkt` (9–17) mit `element`, `pfad`, `text`, `aktion`, `gruppe`, `symbol`; `MENUE` (22–186) mit 20 Einträgen in den Gruppen `archiv`, `bestand`, `verwaltung`; `abschnitte()` (195–203). Beschreibungen je Pfad in `texte.de-CH.ts:117–134`. | Das separate Feld `element` ist umgesetzt; der Pfad taugt weiterhin nicht als ID (er kann sich ändern, 1.2). |
| Hervorhebung | `start.ts:211` hebt den Eingangskorb mit wartenden Dokumenten hervor (`.funktion.hervor`), `start.ts:218–221` zeigt die Anzahl statt der Beschreibung (Spec 01, 8.6). | Gilt auch im Abschnitt «Favoriten» (2.6). Favoriten brauchen eine eigene, nicht nur farbliche Markierung (2.1). |
| Persönliche Einstellungen heute | Farbschema (`gemeinsam/farbschema.ts:6`, `localStorage`-Schlüssel des Farbschemas), Einführungsvermerk (`hilfe/einfuehrung-vermerk-speicher.ts:5`, SHA-256 von Mandant und `sub`), Entwürfe des Eingangskorbs und Startseiten-Anpassung. «Lokale Einstellungen entfernen» löscht weiterhin die lokalen Werte (`konto/lokale-einstellungen.ts:20–29`, Spec 06, 11.9). Die Anpassung liegt serverseitig im Mandantenschema; `StartseiteResource` bedient sie unter `/api/v1/ich/startseite`. Spec 06, 11.12: Mein Konto speichert keine neuen Daten auf dem Server. Spec 07, design.md E1 (Zeile 52) wählte den Browser für den Vermerk und nennt eine Tabelle im Mandantenschema als spätere Alternative (Zeilen 99–109). | Die Anpassung ist die erste serverseitige Benutzereinstellung (OE-1). Spec 06, 11.12 bleibt gültig, weil die Anpassung auf der Startseite stattfindet. |
| Benutzer im Backend | `sicherheit/domain/Benutzer.java`: `id` ist der Keycloak-`sub`, nie der Benutzername. Je-Benutzer-Daten im Mandantenschema mit Spalte `benutzer text`, z. B. `benutzer_status` (Changeset `060-verwaltung-protokoll.xml`). | Gleiche Schlüsselwahl für die Anpassung. |
| Benutzer löschen | `benutzer/application/BenutzerLoeschen.java:134–137` (`abschluss`): Token-Widerruf und `status.entfernen(id)` (`JdbcBenutzerStatus.java:76`, `delete from <schema>.benutzer_status`). Spec 06, 3.12 und design.md «Löschen und Datenschutz». | `StartseitenAnpassungEntfernen` wird vom Benutzer-Löschablauf aufgerufen; dieser löscht die Anpassung vor dem Entfernen des Benutzerstatus (8.2). |
| Endpunkte ohne Rechtematrix-Zeile | `@AlleArchivRollen` (`sicherheit/application/AlleArchivRollen.java`) mit `@RolesAllowed` der vier Rollen, z. B. `StartseiteResource.java:155–200`; der Wächter `EndpunktWaechterTest` (Test `jederEndpunktFragtDieRegelAb`, Zeile 300) verlangt eine explizite Markierung. | Die neuen Endpunkte tragen `@AlleArchivRollen`; keine neue Aktion (5.5). |
| Optimistisches Locking | `tech.md`, Konventionen Backend; Kontakte: `If-Match` als `"<version>"` (`kontakte/http-kontakte.service.ts:18`), 412/428. Fehlercodes `VERSION_KONFLIKT` und `VERSION_FEHLT` in Spec 01, design.md (Zeilen 1966 und 1986), `ANFRAGE_UNGUELTIG` (1938), `NICHT_ERLAUBT` (1943), `MANDANT_FEHLT` (1942). | Kein neuer Fehlercode nötig; `FehlercodeSpecTest` bleibt unberührt. |
| Liquibase | Mandantenschema `backend/src/main/resources/db/mandant/changesets/190-startseite-anpassung.xml`; das Changeset legt die beiden Startseitentabellen an. | Umsetzung mit Changeset 190; der Stand vom 06.12.2026 (`188`) war die damalige höchste Nummer auf `main`. |
| Spec-Prüfungen | `ReqAbdeckung` (Aufgabenformat, `_Anforderungen: …_`, `@spec-NN`), `RechtematrixSpecTest` (Tabellen mit Kopf `| Nr. | Aktion |`). | Spec 12 hat keine Rechtematrix-Tabelle; Szenarien tragen `@spec-12`. |

## Leitentscheide und Begründung
- **Ableitung statt Kopie der Rechte.** Die Startseite berechnet zuerst wie heute die sichtbaren Elemente und wendet erst
  danach die Anpassung an. So kann eine Anpassung höchstens Elemente weglassen oder umordnen, nie ein Element hinzufügen.
  Das Backend prüft dieselbe Regel beim Speichern (5.2), damit ein manipulierter Client keinen Zustand für ein fremdes
  Element ablegt; das ist Hygiene, keine Zugangskontrolle, denn jede Zielseite prüft ihre Rechte ohnehin selbst.
- **Zustand nur, wo er vom Standard abweicht.** `SICHTBAR` ist der Standard und wird nicht gespeichert. Gespeichert werden
  nur `FAVORIT` (mit Position) und `AUSGEBLENDET`. Neue Elemente sind darum automatisch sichtbar (7.1), und die Tabelle
  bleibt klein.
- **Eine Anfrage pro Speichern.** Der Bearbeitungsmodus sammelt Änderungen und speichert den ganzen Zustand mit `PUT` und
  `If-Match`. Einzelanfragen je Klick würden Konflikte zwischen Geräten schwer verständlich machen.
- **Anpassung auf der Startseite, nicht auf Mein Konto.** Der Benutzer sieht beim Anpassen das Ergebnis; Mein Konto
  verlinkt nur (4.7), und Spec 06, 11.12 bleibt unverändert.

## Element-Katalog
Quelle ist das Backend (`startseite/domain/StartseitenElement`, Enum). Jedes Element nennt ID, Gruppe, Sichtregel und
Einführungsdatum. Die ID erscheint in OpenAPI als Enum `StartseitenElementId`; der generierte Client
(`frontend/src/app/gemeinsam/api/`) liefert damit den Typ für das neue Feld `Menuepunkt.element`. Ein Vitest prüft, dass
jede ID genau einmal in `MENUE` vorkommt und jeder Menüpunkt eine ID hat (1.1); TypeScript verhindert unbekannte IDs.

| Element-ID | Pfad | Gruppe | Sichtregel (wie Seite und Endpunkt) | eingeführt |
| --- | --- | --- | --- | --- |
| `eingangskorb` | `/eingangskorb` | archiv | A5 | Bestand |
| `erfassen` | `/erfassen` | archiv | A1 | Bestand |
| `suche` | `/suche` | archiv | A2 | Bestand |
| `chat` | `/chat` | archiv | A2 | Bestand |
| `trennblaetter` | `/trennblaetter` | archiv | A1 | Bestand |
| `stapel` | `/stapel` | archiv | A25 | Bestand |
| `kontakte` | `/kontakte` | bestand | A6 | Bestand |
| `wissen` | `/wissen` | bestand | A15 und Wissen freigeschaltet | Bestand |
| `wissen-entwuerfe` | `/wissen/entwuerfe` | bestand | A17 und Wissen freigeschaltet | Bestand |
| `importe` | `/importe` | bestand | A12 | Bestand |
| `steuer` | `/steuer` | bestand | A32, A2 und Steuer-Funktionsschalter aktiv | Bestand |
| `vollstaendigkeit` | `/vollstaendigkeit` | bestand | Rollen der Vollständigkeit (Spec 09) | Bestand |
| `jahresexport` | `/export` | bestand | Rollen des Jahresexports (Spec 02, 7.1, 7.5) | Bestand |
| `verwaltung-einstellungen` | `/verwaltung/einstellungen` | verwaltung | A20 | Bestand |
| `verwaltung-benutzer` | `/verwaltung/benutzer` | verwaltung | A21 | Bestand |
| `verwaltung-dokumentarten` | `/verwaltung/dokumentarten` | verwaltung | A11 | Bestand |
| `verwaltung-protokoll` | `/verwaltung/protokoll` | verwaltung | A13 | Bestand |
| `chat-auswertung` | `/chat/auswertung` | verwaltung | A24 | Bestand |
| `verwaltung-api-tokens` | `/verwaltung/api-tokens` | verwaltung | A14 | Bestand |
| `quellen` | `/quellen` | verwaltung | A27 | Bestand |

«Bestand» bedeutet: Einführungsdatum = Release der Umsetzung, also nie «Neu» (7.2). Die Reihenfolge der Tabelle ist die
Reihenfolge von `MENUE` und damit die Katalogreihenfolge. Jedes Element führt sein Einführungsdatum im Enum; die
Bestandselemente verwenden `BESTAND_EINGEFUEHRT`. Der Test führt die Bestandselemente als feste Liste und verlangt für
jede weitere ID ein explizites Datum nach `BESTAND_EINGEFUEHRT`. Ein entferntes Element bleibt im Enum mit
`entfernt = true` und dem Vermerk «entfernt», damit seine ID nie neu vergeben wird (1.2, 7.3).

Die Sichtregel im Backend nutzt die vorhandenen Bausteine: `Rechtematrix` für die A-Nummern, die Rollenlisten von
Jahresexport und Vollständigkeit aus deren Anwendungsdiensten (nicht kopiert, sondern als gemeinsame Konstante
herausgelöst), `Wissensfreischaltung` und den Steuer-Funktionsschalter wie `GET /api/v1/mandant/funktionen` und
`GET /api/v1/steuer/uebersicht/verfuegbar`. Ein JUnit-Test vergleicht für alle vier Rollen und beide Zustände der
Schalter die Sichtregel des Backends mit der Tabelle oben.

### Standard-Favoriten
Empfehlung zu OE-4; Reihenfolge = Position im Abschnitt «Favoriten». Elemente, die im Mandanten gerade nicht sichtbar sind,
entfallen still.

| Rolle | Standard-Favoriten |
| --- | --- |
| `inhaber` | `eingangskorb`, `erfassen`, `suche` |
| `geschaeftsstelle` | `eingangskorb`, `erfassen`, `suche` |
| `mitarbeiter` | `erfassen`, `eingangskorb` |
| `treuhaender` | `suche`, `jahresexport` |

## Darstellung der Startseite
Berechnung im Frontend, rein und mit Vitest geprüft (`startseite/startseite-layout.ts`):

1. `sichtbar` = `MENUE` gefiltert wie heute (`darf` und Steuer-Schalter).
2. `zustaende` = Anpassung vom Server; ohne Anpassung die Standard-Favoriten der Rolle als `FAVORIT` mit Position.
3. `favoriten` = sichtbare Elemente mit `FAVORIT`, nach Position; `ausgeblendet` = sichtbare Elemente mit `AUSGEBLENDET`;
   `gruppen` = übrige sichtbare Elemente, nach `abschnitte()` gruppiert.
4. Ausserhalb des Bearbeitungsmodus: Abschnitt «Favoriten» (falls nicht leer), dann die Gruppen; `ausgeblendet` entfällt.
   Sind `favoriten` und `gruppen` leer, aber `sichtbar` nicht, folgt der Leerzustand (3.4).
5. «Neu» (7.2): Element mit `eingefuehrt > geaendertAm` der Anpassung und `eingefuehrt >= heute − 60 Tage`; ohne
   Anpassung nie.

Struktur: `<h2 class="nur-screenreader">` wie heute, darunter je Abschnitt `<section aria-labelledby>` mit `<h3>` und
`<ul class="kacheln">`. Der Abschnitt «Favoriten» verwendet dieselben Kacheln; Favoriten tragen das Symbol `stern` (neu in
`gemeinsam/symbol.ts`) und im zugänglichen Namen «Favorit». Die Kachel des Eingangskorbs behält ihre Hervorhebung (2.6).

## Bearbeitungsmodus
- Einstieg: Knopf «Startseite anpassen» im Seitenkopf oder Adresse `/?anpassen` (Mein Konto, 4.7). Der Knopf entfällt
  ohne sichtbare Elemente und ist gesperrt, solange die Anpassung nicht geladen ist oder das Gerät offline ist (6.5, 9.5).
- Im Modus wird jede Kachel zu einer Karte ohne Link mit Symbol, Titel und einer kompakten Zeile aus Icon-Knöpfen:
  Stern (gefüllt als Favorit, `aria-pressed`), Auge/Auge durchgestrichen zum Ein- und Ausblenden sowie bei Favoriten
  Pfeil hoch/runter (am Rand sichtbar gesperrt, `aria-disabled` statt Entfernen, damit der Fokus nicht springt). Die
  Knöpfe enthalten keinen sichtbaren Text; der zugängliche Name nennt das Element, z. B. «Suche als Favorit» oder
  «Kontakte ausblenden», und derselbe Text erscheint als Tooltip. Alle Knöpfe sind mindestens 44 × 44 px gross und
  erhalten sichtbaren Fokus sowie Kontrast über Tokens aus `styles.scss`. (Auftrag Fabian 09.12.2026)
- Abschnitte im Modus: «Favoriten» (auch leer, mit Hinweis), Gruppen, «Ausgeblendet». Die Einführung entfällt im Modus
  (10.2).
- Aktionsleiste unter dem Seitenkopf und am Ende der Seite: «Speichern» (primär), «Abbrechen», «Auf Standard
  zurücksetzen» (mit Rückfrage als `MatDialog` wie in `verwaltung/benutzer/benutzer-statusaktionen.ts`). Auf 375 px bricht sie um; die untere Leiste ist
  nicht `position: fixed`, damit die Tastatur des iPhone nichts verdeckt.
- Ein Statusbereich (`role="status"`) sagt jede Änderung an (9.2); nach dem Speichern geht der Fokus auf den Seitenkopf
  `h1` wie nach der Einführung (`start.ts:293`).
- Verlassen mit ungespeicherten Änderungen (Navigation, Neuladen): Rückfrage über einen `canDeactivate`-Guard und
  `beforeunload`, ohne Speicherung im Browser.
- Kein Ziehen in der ersten Fassung (9.1). Ziehen kann später ergänzend kommen, nie als einziger Weg.
- Auf 360 px passt die Aktionszeile ohne horizontales Scrollen; Karten bleiben in der normalen Höhe plus einer
  Knopfzeile. Upload-Reihenfolgeknöpfe in «Erfassen» verwenden dieselben Symbol-Pfeile und Tooltips.

## Datenmodell
Das Changeset im Mandantenschema liegt unter `db/mandant/changesets/190-startseite-anpassung.xml`. Rückwärtskompatibel:
zwei neue Tabellen, keine Änderung an bestehenden.

```sql
create table startseite_anpassung (
    benutzer     text        not null constraint startseite_anpassung_pk primary key,  -- Keycloak-sub
    version      int         not null constraint startseite_anpassung_version_ck check (version > 0),
    geaendert_am timestamptz not null default clock_timestamp()
);

create table startseite_element (
    benutzer text     not null constraint startseite_element_anpassung_fk
                      references startseite_anpassung (benutzer) on delete cascade,
    element  text     not null constraint startseite_element_id_ck check (element ~ '^[a-z][a-z0-9-]{1,39}$'),
    zustand  text     not null constraint startseite_element_zustand_ck check (zustand in ('FAVORIT', 'AUSGEBLENDET')),
    position smallint,
    constraint startseite_element_pk primary key (benutzer, element),
    constraint startseite_element_position_ck
        check ((zustand = 'FAVORIT') = (position is not null) and (position is null or position between 1 and 100))
);
create unique index startseite_element_position_ux on startseite_element (benutzer, position) where position is not null;
```

- Keine Zeile in `startseite_anpassung` = keine Anpassung, Standardlayout, `ETag "0"`.
- Speichern: in einer Transaktion `version` prüfen und erhöhen (bzw. Zeile mit `version = 1` anlegen), Zeilen der
  **sichtbaren** Elemente ersetzen, Zeilen nicht sichtbarer Elemente stehen lassen (5.3), Zeilen entfernter IDs löschen
  (7.3). Positionen werden serverseitig auf 1…n verdichtet, nicht sichtbare Favoriten behalten ihre Position am Ende.
- Zurücksetzen: Zeile in `startseite_anpassung` löschen (Kaskade). Danach gilt wieder `"0"`. Ein Gerät mit altem Stand
  `"0"` kann danach speichern; das ist gewollt, weil sein Stand auf dem Standard beruhte.
- Element-IDs sind im Schema nur formal geprüft; die Liste der gültigen IDs lebt im Enum, damit ein Release ohne
  Migration Elemente ergänzen kann.
- Keine Spalten für Namen, Rollen oder Geräte (8.1). Mandantentrennung über das Schema (Regel 1).

## Schnittstelle
Pfad unter `/api/v1/ich/` (wie die in Spec 07 skizzierte Alternative `PUT /api/v1/ich/einfuehrung`): die Ressource gehört
immer dem angemeldeten Benutzer, es gibt keinen Pfad-Parameter für eine Benutzer-ID (5.5). Alle drei Methoden
`@AlleArchivRollen`, `Cache-Control: no-store`, nur `application/json`.

| Methode | Antwort | Fehler |
| --- | --- | --- |
| `GET /api/v1/ich/startseite` | 200, `ETag: "<version>"`, Body `StartseiteDto` | 401, 403 `MANDANT_FEHLT`, 403 `NICHT_ERLAUBT` (API-Token) |
| `PUT /api/v1/ich/startseite` mit `If-Match`, Body `StartseiteAenderungDto` | 200, neues `ETag`, Body `StartseiteDto` | 400 `ANFRAGE_UNGUELTIG` (unbekannte oder doppelte ID, Position fehlt oder doppelt, mehr Einträge als Katalog), 403 `NICHT_ERLAUBT` (Element nicht sichtbar), 412 `VERSION_KONFLIKT`, 428 `VERSION_FEHLT` |
| `DELETE /api/v1/ich/startseite` mit `If-Match` | 204 | 412 `VERSION_KONFLIKT`, 428 `VERSION_FEHLT` |

```text
StartseiteDto {
  angepasst: boolean               // false = Standardlayout, dann elemente leer
  geaendertAm: string | null       // ISO-8601 UTC, für «Neu»
  elemente: [ { id: StartseitenElementId, zustand: "FAVORIT" | "AUSGEBLENDET", position: int | null } ]
  katalog: [ { id: StartseitenElementId, eingefuehrt: string } ]   // nur sichtbare Elemente des Benutzers
}
StartseiteAenderungDto {
  elemente: [ { id, zustand, position } ]   // nur sichtbare Elemente; SICHTBAR wird durch Weglassen ausgedrückt
}
```

`katalog` liefert die serverseitig sichtbaren IDs mit Einführungsdatum. Das Frontend nutzt ihn für «Neu» und als zweite
Sicherung: Ein Element erscheint nur, wenn Frontend-Regel **und** `katalog` es zulassen. Weichen beide ab (z. B.
Funktionsschalter gerade umgestellt), gilt die engere Menge.

## Backend-Komponenten
Neuer Fachbereich `ch.urinet.archiv.startseite`, hexagonal nach `structure.md`:

- `domain`: `StartseitenElement` (Enum, Katalog), `ElementZustand`, `Startseitenanpassung` (Wert mit Prüfungen:
  Duplikate, Positionen, Höchstzahl). Framework-frei, JUnit ohne Quarkus.
- `application`: `StandardFavoriten` (je `Rolle`), `StartseiteLesen`, `StartseiteSpeichern`, `StartseiteZuruecksetzen`; Port `StartseitenSpeicher`
  (lesen, ersetzen mit erwarteter Version, löschen); Port `ElementSichtbarkeit` (Sichtregel für `Benutzer` im Mandanten,
  nutzt `Rechtematrix`, `Wissensfreischaltung`, Steuer-Funktionsschalter).
- `adapter/in/rest`: `StartseiteResource` (ETag, Problem Details).
- `adapter/out/persistence`: `JdbcStartseitenSpeicher` (Schema aus dem Mandanten-Kontext, wie `JdbcBenutzerStatus`).
- Löschung mit dem Benutzer: `benutzer/application` erhält einen Port `PersoenlicheDatenEntfernen` (Methode
  `entfernen(String benutzer)`), den `BenutzerLoeschen.abschluss` neben `status.entfernen(id)` aufruft; der
  Startseiten-Adapter implementiert ihn. So hängt `benutzer` nicht von `startseite` ab, und künftige persönliche Daten
  hängen sich an denselben Port.

## Frontend-Komponenten
- `gemeinsam/navigation.ts`: Feld `element: StartseitenElementId` an `Menuepunkt`.
- `startseite/startseite-anpassung.service.ts`: lädt `GET` beim Wechsel von Benutzer oder Mandant (Schlüssel
  `mandant|sub` wie `SteuerFunktion`), hält Stand und `ETag` in Signals, nur im Arbeitsspeicher (9.5), speichert und setzt
  zurück; behandelt 412 durch Neuladen (4.5).
- `startseite/startseite-layout.ts`: reine Funktion nach «Darstellung der Startseite».
- `start/start.ts`: nutzt das Layout statt `abschnitte()` direkt; Bearbeitungsmodus als eigene Komponente
  `startseite/startseite-bearbeiten.ts` (standalone, signals, OnPush), damit `start.ts` überschaubar bleibt.
- `konto/konto-seite`: Link «Startseite anpassen» unter «Darstellung» (4.7). `LokaleEinstellungen` bleibt unverändert
  (8.5).
- Texte in `texte.de-CH.ts` unter `start.anpassen`; Gestaltung nach `docs/oberflaeche/README.md` (Karten, Pille «Neu»,
  Leerzustand), `npm run pruefe:gestaltung`.

## Rechte und Bedrohungsmodell
| Bedrohung | Massnahme | Requirement |
| --- | --- | --- |
| Client setzt Favorit für ein Element ohne Recht, um es «freizuschalten» | Elemente entstehen nur aus der Rechte-Regel; Backend lehnt nicht sichtbare Elemente ab; Zielseiten prüfen Rechte selbst | 5.1, 5.2 |
| Benutzer liest oder ändert die Anpassung eines anderen | kein Parameter für Benutzer-ID, Schlüssel ist `sub` aus dem Token | 5.5 |
| Mandant A sieht Anpassungen von Mandant B | Tabelle im Mandantenschema, Mandant nur aus Token | 6.2 |
| API-Token schreibt Benutzerdaten | `@AlleArchivRollen` mit den vier menschlichen Rollen; `API_TOKEN` erhält 403 | 5.4 |
| Grosse oder viele Anfragen | Höchstzahl = Katalog, Body klein; bestehende Grenzen der API gelten | 6.4 |
| Rückschlüsse auf Arbeitsweise einer Person | nur IDs, kein Protokoll, keine Zeitreihe (nur letzter Zeitpunkt), Löschung mit dem Benutzer | 8.1–8.3 |

## Protokollierung
Kein Eintrag im Zugriffsprotokoll und keiner im Protokoll der Verwaltung (8.3). Begründung: Die Anpassung berührt weder
Dokumente noch Rechte noch andere Personen; sie ist nach Art. 957 ff. OR und GeBüV kein Nachweis. Ein Eintrag in einem
append-only Protokoll bliebe dagegen mindestens zehn Jahre und würde eine Nutzungsspur der Person erzeugen, die dem
Grundsatz der Datensparsamkeit (Art. 6 revDSG) widerspricht. Für Fehlersuche genügen die strukturierten Logs mit
Fehlercode und Anfrage-ID; Element-Listen erscheinen dort nicht.

## Datenschutz und Löschung
- Inhalt: `sub`, Element-IDs, Zustand, Position, Version, letzter Änderungszeitpunkt (8.1). Kein Personenbezug über `sub`
  hinaus; die Daten sind für Dritte wertlos, aber dennoch Personendaten, weil sie einer Person zugeordnet sind.
- Benutzer löschen (Spec 06, 3.12): Löschung im `abschluss` über `PersoenlicheDatenEntfernen` (8.2). Deaktivieren lässt
  sie stehen, damit ein reaktivierter Benutzer seine Startseite wiederfindet.
- Mandantenabbau (Spec 03, 8.3): entfällt mit dem Schema.
- Spec 08: neue Zeile in der Tabelle der Datenorte, «Persönliche Startseite: `startseite_anpassung`, `startseite_element`
  je `sub`; mit dem Benutzer löschen, keine Aufbewahrungspflicht» (8.4). Auskunft nach Spec 08, Requirement 4 nennt die
  Kategorie.
- Sicherungen: Die Tabellen sind Teil der PostgreSQL-Sicherung; für ihre Löschung in Sicherungen gilt die allgemeine Regel
  von Spec 08, keine Sonderbehandlung.

## Fehlerbehandlung
| Fall | Verhalten | Requirement |
| --- | --- | --- |
| `GET` scheitert (Netz, 404, 5xx) | Standardlayout, Hinweis, Bearbeiten gesperrt; auch ein fehlender Endpunkt ist ein Ladefehler | 6.5 |
| `GET` dauert länger als 1,5 s | Standardlayout ohne Umspringen danach; trifft die Anpassung später ein, gilt sie erst beim nächsten Öffnen der Startseite | 6.5 |
| `PUT` 412 | Stand neu laden, Meldung «Ihre Startseite wurde inzwischen auf einem anderen Gerät geändert», Modus offen | 4.5 |
| `PUT` 403 (Recht inzwischen entzogen) | Stand und Rechte neu laden, Meldung, Modus offen | 5.2 |
| `PUT`/`DELETE` Netzfehler | Modus offen, Meldung mit «Erneut versuchen» | 4.6 |
| offline | letzter Stand dieser Sitzung, Bearbeiten gesperrt mit Begründung | 9.5 |

## Teststrategie
- **JUnit (Domain):** Katalog-IDs, Katalogreihenfolge und Abgleich mit DTO/OpenAPI; Standard-Favoriten nur zulässige
  Elemente je Rolle; `Startseitenanpassung` lehnt Duplikate, Lücken, Positionen ohne Favorit und mehr als 20 Elemente ab;
  Sichtregel aller 20 Elemente für vier Rollen × Schalter an/aus.
- **JUnit (REST und Persistenz):** `StartseiteResourceTest` prüft ETags, Benutzer- und Mandantentrennung, Schema,
  Erhalt nicht sichtbarer Zustände (5.3), Entfernen unbekannter IDs (7.3), ungültige Anfragen und unveränderte
  Zugriffsprotokolle (8.3); `StartseiteLesenTest` prüft die Sichtbarkeitsfilterung.
- **Cucumber (REST, `features/startseite/`, `@spec-12`):** je Kriterium `@req-x.y`; Gegenproben: Mitarbeiter setzt
  `verwaltung-benutzer` als Favorit → 403; Wissen nicht freigeschaltet → `wissen` fehlt in `GET`, `PUT` → 403; API-Token
  → 403; zweiter Mandant sieht `"0"`; 412 bei veraltetem `If-Match`, 428 ohne; Deaktivieren/Reaktivieren erhält und
  Löschen entfernt die Anpassung.
- **Vitest:** Layout-Funktion (alle Zweige, «Neu», Leerzustand), Abgleich `MENUE` ↔ Enum, Bearbeitungsmodus (Tastatur,
  Fokus, Ansagen), Service (412, Fehler, Benutzerwechsel), Mein Konto (Link, `LokaleEinstellungen` unverändert), Hilfe-
  Katalog.
- **Browser (Cucumber.js + Playwright, `@spec-12`):** Favorit setzen, ausblenden, umordnen nur mit Tastatur; zweiter
  Browser-Kontext desselben Benutzers sieht die Anpassung (6.1); axe bei 375 und 1280 px, hell und dunkel, mit und ohne
  Bearbeitungsmodus (9.3).
- **Spec-Prüfungen:** `ReqAbdeckungTest`, `RechtematrixSpecTest` und `EndpunktWaechterTest` grün ohne Änderung an der
  Rechtematrix.
- **Manuell [Fabian]:** iPhone (installierte App) und Computer (10.4).

## Folgeänderungen (in den Aufgaben, nicht in diesem PR)
- Spec 06, Requirement 11: Kriterium 11.6 um den Link «Startseite anpassen» ergänzen (4.7); 11.12 bleibt.
- Spec 07: Kriterium 1.2 («Gruss und Kacheln wie bisher») auf «Gruss und Schnellansicht nach Spec 12» anpassen;
  Anleitung «Erste Schritte» und neuer Abschnitt (10.1).
- Spec 08, design.md: Datenort «Persönliche Startseite» (8.4).
- `tech.md`, Tests und Qualität: `@spec-12` in der Liste der Spec-Tags.
- `README.md` und `docs/umsetzungsplan.md`: Spec 12 in den Übersichten (der Umsetzungsplan in diesem PR).

## Abgelehnte Optionen
- **Eigene Kacheln, Links oder Inhalts-Widgets** (z. B. «zuletzt geöffnete Dokumente»): mehr Daten je Person, eigene
  Rechteprüfung je Inhalt, nicht beauftragt.
- **Anpassung im Keycloak-Benutzerprofil:** braucht Schreibzugriff des Dienstkontos ohne Verwaltungsrecht des Akteurs,
  Änderung des User Profile und des Bedrohungsmodells von Spec 06 (siehe Spec 07, design.md, Alternative a); verworfen
  als OE-1 Variante C.
- **Ganzer Zustand als JSON-Spalte:** kürzer, aber ohne Prüfung von Duplikaten und Positionen in der Datenbank und
  schwerer im Repository-Test; zwei kleine Tabellen sind ebenso einfach.
- **Speichern bei jedem Klick:** mehr Anfragen, Konflikte zwischen Geräten schwer erklärbar, keine Möglichkeit zum
  Abbrechen.

## Entscheide
**Entscheid Fabian 06.12.2026:** alle sieben Punkte nach Empfehlung – OE-1 A (Server), OE-2 B (nur Favoriten
sortierbar), OE-3 A (eigener Abschnitt), OE-4 B (Standard-Favoriten je Rolle), OE-5 A (kein Inhaber-Standard in dieser
Spec), OE-6 A (nur Startseite), OE-7 A (Pille «Neu»). Optionen und Begründungen bleiben zur Nachvollziehbarkeit stehen.

**OE-1 — Wo wird die Anpassung gespeichert?** (6.1)
- A: Server, Tabelle im Mandantenschema je `sub`. Gilt auf iPhone und Computer gleich; braucht Changeset, Endpunkte und
  Löschung mit dem Benutzer.
- B: Nur im Browser (`localStorage`, wie Farbschema und Einführungsvermerk). Keine Serverdaten, aber je Gerät neu
  einzurichten und durch «Lokale Einstellungen entfernen» weg; auf geteilten Geräten getrennt nur über Hash-Schlüssel.
- C: Attribut im Keycloak-Benutzerprofil. Geräteübergreifend, aber mit den Nachteilen aus «Abgelehnte Optionen».
- **Empfehlung: A.** Der Auftrag zielt auf eine persönliche Startseite; wer sie auf dem iPhone einrichtet, erwartet sie
  am Computer. Die Datenmenge ist minimal und mit dem Benutzer gelöscht.

**OE-2 — Reihenfolge ändern?** (2.4)
- A: Keine eigene Reihenfolge; Favoriten in Katalogreihenfolge.
- B: Reihenfolge nur der Favoriten mit «Nach oben»/«Nach unten»; Gruppen bleiben fest.
- C: Freie Reihenfolge aller Kacheln, auch über Gruppen hinweg.
- **Empfehlung: B.** Die wichtigsten Elemente kommen nach oben und lassen sich ordnen; die Gruppen bleiben gleich wie in
  der Seitenleiste und in der Anleitung, was Orientierung und Support einfach hält. C bringt viel Bedienung für wenig
  Nutzen, A wirkt bei mehr als drei Favoriten zufällig.

**OE-3 — Wo erscheinen Favoriten?** (2.2)
- A: Eigener Abschnitt «Favoriten» zuoberst; die Kachel erscheint nicht zusätzlich in ihrer Gruppe.
- B: Favoriten bleiben in ihrer Gruppe, werden dort vorne und markiert gezeigt.
- C: Abschnitt «Favoriten» und zusätzlich in der Gruppe.
- **Empfehlung: A.** Auf dem iPhone stehen die Favoriten sofort oben, ohne Scrollen; keine Doppelung, die Screenreader
  zweimal vorlesen.

**OE-4 — Standardlayout je Rolle?** (1.3, 1.4)
- A: Standard wie heute: alle sichtbaren Elemente in Gruppen, keine Favoriten. Keine Veränderung für Benutzer, die nichts
  anpassen.
- B: Standard-Favoriten je Rolle im Code (Tabelle «Standard-Favoriten»).
- **Empfehlung: B.** Der Abschnitt «Favoriten» macht die neue Möglichkeit sichtbar, und jede Rolle sieht ihre häufigsten
  Aufgaben zuerst. Die Tabelle ist klein und mit einem Release änderbar; Benutzer mit Anpassung betrifft sie nicht (1.5).

**OE-5 — Darf der Inhaber ein Standardlayout für alle Benutzer seines Mandanten festlegen?**
- A: Nein, in dieser Spec nicht; Standard nur je Rolle im Code.
- B: Ja, als Einstellung der Klasse (a) nach Spec 06, Requirement 1 (Standard-Favoriten je Rolle in der
  Mandantenkonfiguration, versioniert, protokolliert); persönliche Anpassungen gehen vor.
- C: Ja und verbindlich (Benutzer können nicht abweichen).
- **Empfehlung: A** für diese Spec, B als späterer Ausbau, falls ein Mandant mit mehreren Mitarbeitern es wünscht. Heute
  haben die Mandanten wenige Benutzer, und B bindet Spec 05 und 06 (Katalog, Schema, Oberfläche der Einstellungen) ein.
  C widerspricht dem Auftrag «pro Benutzer».

**OE-6 — Wirkt Ausblenden auch auf die Seitenleiste?** (3.2)
- A: Nur Startseite; Seitenleiste und Handy-Menü bleiben vollständig.
- B: Ausgeblendete Elemente fehlen auch in der Seitenleiste.
- **Empfehlung: A.** So bleibt jede Funktion mit zwei Klicks erreichbar, und Anleitung, Einführung und Support können
  sich auf ein gleiches Menü verlassen. B erzeugt «verschwundene» Funktionen.

**OE-7 — Wie erscheinen neue Elemente nach einem Release?** (7.1, 7.2)
- A: Sichtbar in ihrer Gruppe, mit Pille «Neu», bis zur nächsten Speicherung, höchstens 60 Tage.
- B: Sichtbar in ihrer Gruppe, ohne Hinweis.
- C: Automatisch als Favorit.
- **Empfehlung: A.** Wer seine Startseite stark ausgedünnt hat, bemerkt Neues trotzdem; die Pille verschwindet ohne
  Zutun. C würde die Favoriten des Benutzers ungefragt verändern.

## Verweise
- Spec 01: Rechtematrix (Req 2.6), Eingangskorb-Anzahl (8.6), Fehlercodes (design.md «Error Handling»).
- Spec 04, Requirement 22: Wissen je Mandant freischalten.
- Spec 06: Requirement 3.12 (Benutzer löschen), Requirement 11 (Mein Konto), design.md «Löschen und Datenschutz».
- Spec 07: Einführung auf der Startseite (Requirement 2), Hilfe-Katalog und Anleitung (Requirement 7), design.md E1.
- Spec 08: design.md, Tabelle der Datenorte; Requirement 4 (Auskunft).
- Spec 11, 1.6: Steuer-Funktionsschalter.
- `docs/oberflaeche/README.md`: Gestaltung; `.kiro/steering/tech.md`: Regeln 1, 4, 11, 12 und Tests.

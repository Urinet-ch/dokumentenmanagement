# Implementation Plan — 12 Startseite pro Benutzer gestalten

## Status und Arbeitsweise

Aufgaben vom 06.12.2026. Fabian hat die Entscheide OE-1 bis OE-7 am selben Tag nach Empfehlung getroffen (39.1,
design.md «Entscheide»); die Umsetzung kann beginnen. Der Start einer Aufgabe richtet sich nach ihren
«Abhängig von»-Angaben, nicht nach der Wellengrenze.

Pro Aufgabe ein eigener Branch `feature/12-<aufgabe>-<stichwort>` und PR nach `CLAUDE.md`. Jede Aufgabe liefert für ihre
Anforderungen Cucumber-Szenarien mit `@req-<x.y>` und `@spec-12` unter `features/startseite/` (ausser bei
Nachweis-Vermerk) und erfüllt die Definition of Done aus `tech.md`, bei Oberfläche inklusive Bildschirmfotos bei 375 und
1280 px hell und dunkel, axe und Nachführen der Anleitung. Testdaten sind synthetisch. Die Rechtematrix bleibt
unverändert; ein Fehlercode wird nicht neu eingeführt.

Rollen: **[Backend]**, **[Frontend]**, **[QA]**, **[Fabian]** (Entscheide und Abnahme).

## Welle 39 — Entscheide und Backend

- [x] 39.1 Offene Entscheide OE-1 bis OE-7 festhalten [Fabian]
  - Erledigt 06.12.2026: alle nach Empfehlung (design.md «Entscheide»).
  - Entscheide in design.md «Offene Entscheide für Fabian» mit Datum vermerken; `[offen: OE-n]` in requirements.md
    durch den Entscheid ersetzen und abweichende Kriterien nachführen, ohne sie stillschweigend umzudeuten.
  - Weicht OE-1 auf B (nur Browser) ab: 39.3 bis 39.5 entfallen, 40.1 speichert wie `FarbschemaService`, und
    «Lokale Einstellungen entfernen» (Spec 06, 11.9) nimmt die Anpassung mit.
  - Betrifft die Kriterien 1.3, 2.2, 2.4, 3.2, 6.1 und 7.2; deren Nachweis liefern die Umsetzungsaufgaben.

- [x] 39.2 Element-Katalog, Sichtregel und Standard-Favoriten [Backend]
  - Fachbereich `startseite` anlegen (`domain`, `application`, `adapter`), Enum `StartseitenElement` mit den 20 IDs
    aus design.md «Element-Katalog», Einführungsdatum, Sperre entfernter IDs; `StandardFavoriten` je Rolle.
  - Port `ElementSichtbarkeit` mit `Rechtematrix`, `Wissensfreischaltung`, Steuer-Funktionsschalter und den Rollenlisten
    von Jahresexport und Vollständigkeit (als gemeinsame Konstante herauslösen, nicht kopieren).
  - JUnit: Katalog, Sichtregel für vier Rollen × Schalter, Standard-Favoriten zulässig; ArchUnit grün.
  - _Anforderungen: 1.1, 1.2, 1.4, 5.1_
  - _Abhängig von: 39.1_

- [x] 39.3 Datenmodell und Liquibase-Changeset [Backend]
  - Changeset `db/mandant/changesets/<nnn>-startseite-anpassung.xml` nach design.md «Datenmodell»; `<nnn>` = nächste
    freie Nummer gegen `origin/main` zum Zeitpunkt des PR (am 06.12.2026 war `188` die höchste).
  - `JdbcStartseitenSpeicher` mit Version, Ersetzen nur sichtbarer Elemente, Verdichten der Positionen, Entfernen
    unbekannter IDs, Kaskade beim Zurücksetzen.
  - Repository-Test mit zwei Mandanten; Schema-Test: keine Spalten ausser den in 8.1 genannten.
  - _Anforderungen: 5.3, 6.2, 6.4, 7.3, 8.1_
  - _Abhängig von: 39.2_

- [x] 39.4 Endpunkte GET, PUT und DELETE `/api/v1/ich/startseite` [Backend]
  - `StartseiteResource` mit `@AlleArchivRollen`, `ETag`/`If-Match`, `Cache-Control: no-store`, Problem Details
    (`ANFRAGE_UNGUELTIG`, `NICHT_ERLAUBT`, `MANDANT_FEHLT`, `VERSION_KONFLIKT`, `VERSION_FEHLT`); OpenAPI mit Enum
    `StartseitenElementId`; `EndpunktWaechterTest` grün.
  - Szenarien inklusive Gegenproben: Element einer fremden Rolle, Wissen nicht freigeschaltet, Steuer-Schalter aus,
    API-Token, zweiter Mandant, veraltetes und fehlendes `If-Match`.
  - Kein Protokolleintrag, Logs ohne Element-Listen.
  - _Anforderungen: 1.5, 4.4, 4.5, 5.2, 5.4, 5.5, 6.3, 8.3_
  - _Abhängig von: 39.3_

- [x] 39.5 Löschung mit dem Benutzer [Backend]
  - Port `PersoenlicheDatenEntfernen` in `benutzer/application`, Aufruf in `BenutzerLoeschen.abschluss` neben
    `status.entfernen(id)`; Implementierung im Startseiten-Adapter. Deaktivieren lässt die Anpassung stehen.
  - Szenario: Benutzer löschen entfernt die Anpassung; Deaktivieren und Reaktivieren behalten sie.
  - _Anforderungen: 8.2_
  - _Abhängig von: 39.3, Spec 06: 19.12_

## Welle 40 — Oberfläche

- [x] 40.1 Katalog und Anpassung im Frontend [Frontend]
  - OpenAPI-Client neu erzeugen; Feld `element` an `Menuepunkt`; Vitest-Abgleich `MENUE` ↔ Enum.
  - `StartseiteAnpassungService` (Laden je `mandant|sub`, nur Arbeitsspeicher, Speichern, Zurücksetzen, 412 durch
    Neuladen) und reine Funktion `startseite-layout.ts` nach design.md «Darstellung der Startseite».
  - _Anforderungen: 1.1, 1.3, 5.1, 6.1, 9.5_
  - _Abhängig von: 39.4_

- [x] 40.2 Startseite mit Favoriten, ausgeblendeten und neuen Elementen [Frontend]
  - `start.ts` auf das Layout umstellen: Abschnitt «Favoriten» mit Stern und zugänglichem Namen, Eingangskorb-Hervorhebung
    auch als Favorit, Leerzustand bei allem ausgeblendet, Pille «Neu», Platzhalter während des Ladens, Hinweis bei
    Ladefehler.
  - Browser-Szenarien und Vitest; Bildschirmfotos 375/1280 hell und dunkel.
  - _Anforderungen: 2.1, 2.2, 2.3, 2.5, 2.6, 3.1, 3.2, 3.4, 3.5, 6.5, 7.1, 7.2_
  - _Abhängig von: 40.1_

- [x] 40.3 Bearbeitungsmodus [Frontend]
  - `startseite-bearbeiten.ts` (standalone, signals, OnPush): Knopf «Startseite anpassen», Adresse `/?anpassen`,
    Knöpfe «Favorit», «Ausblenden»/«Einblenden», «Nach oben»/«Nach unten», Abschnitt «Ausgeblendet», «Speichern»,
    «Abbrechen», «Auf Standard zurücksetzen» mit Rückfrage, Rückfrage beim Verlassen mit ungespeicherten Änderungen.
  - Fehlerfälle nach design.md «Fehlerbehandlung» (412, 403, Netz, offline).
  - _Anforderungen: 2.4, 3.3, 4.1, 4.2, 4.3, 4.4, 4.5, 4.6, 9.5_
  - _Abhängig von: 40.2_

- [x] 40.4 Barrierefreiheit und Geräte [Frontend] [QA]
  - Tastaturbedienung ohne Ziehen, Fokus nach Verschieben, Ansagen im Statusbereich, Bedienflächen 44 × 44 px,
    Struktur aus Überschriften und Listen; axe bei 375 und 1280 px, hell und dunkel, mit und ohne Bearbeitungsmodus;
    `npm run pruefe:gestaltung` grün.
  - _Anforderungen: 9.1, 9.2, 9.3, 9.4_
  - _Abhängig von: 40.3_

- [x] 40.5 Mein Konto verlinkt die Anpassung [Frontend]
  - Link «Startseite anpassen» unter «Darstellung» (`/?anpassen`); `LokaleEinstellungen` und ihre Rückfrage bleiben
    unverändert (Vitest).
  - _Anforderungen: 4.7, 8.5_
  - _Abhängig von: 40.3_

## Welle 41 — Hilfe, Folgeänderungen, Tests und Abnahme

- [x] 41.1 Benutzeranleitung, Hilfe-Katalog und Einführung nachführen [Frontend]
  - Neuer Abschnitt `frontend/public/anleitung/startseite.md` («Startseite anpassen»), Eintrag im Hilfe-Katalog für die
    Startseite im Bearbeitungsmodus, Hinweis in `erste-schritte.md`; Einführung entfällt im Bearbeitungsmodus, Schritte
    weiter nach Rechten (Spec 07).
  - _Anforderungen: 10.1, 10.2_
  - _Abhängig von: 40.3_

- [x] 41.2 Folgeänderungen an bestehenden Specs und Übersichten [QA]
  - Spec 06, 11.6 (Link), Spec 07, 1.2 (Schnellansicht nach Spec 12), Spec 08 design.md (Datenort «Persönliche
    Startseite»), `tech.md` (`@spec-12`), `README.md` (Liste der Specs).
  - _Anforderungen: 8.4_
  - _Abhängig von: 39.5, 40.5_

- [x] 41.3 Szenarien vervollständigen und Abdeckung prüfen [QA]
  - Fehlende `@req`-Szenarien ergänzen, Gegenproben je Rolle und Mandant zusammenstellen; Browser-Szenario mit zwei
    Kontexten desselben Benutzers (geräteübergreifend). Liste der Szenarien im PR.
  - _Anforderungen: 6.1, 10.3_
  - _Abhängig von: 40.4, 41.1_

- [ ] 41.4 Abnahme auf iPhone und Computer [Fabian]
  - Mit einem Testbenutzer auf Stufe A: Favorit setzen, ausblenden, Reihenfolge ändern, auf dem anderen Gerät prüfen,
    zurücksetzen; installierte App auf dem iPhone und Browser am Computer, hell und dunkel.
  - _Anforderungen: 10.4_
  - _Abhängig von: 41.3_

## Welle 42 — Icon-Knöpfe

- [x] 42.1 Icon-Knöpfe statt Textzeilen im Bearbeitungsmodus [Frontend] [QA]
  - Favorit, Reihenfolge und Sichtbarkeit als textlose Icon-Knöpfe mit unveränderten zugänglichen Namen und passenden
    Tooltips; kompakte Karten bei 360 px, Symbole und Bedienflächen barrierefrei geprüft. Upload-Reihenfolgeknöpfe
    vereinheitlicht.
  - _Anforderungen: 4.2, 9.3_
  - _Abhängig von: 40.3, 40.4_

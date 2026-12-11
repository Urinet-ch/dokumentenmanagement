# Requirements Document — 12 Startseite pro Benutzer gestalten

## Einleitung
Auftrag Fabian vom 06.12.2026: «Schreibe eine Spec mit der Möglichkeit, die Startseite pro Benutzer individuell gestalten
zu können. Die Elemente in der Schnellansicht können mittels Favoriten angezeigt werden oder ausgeblendet.»

Heute zeigt die Startseite `/` nach der Anmeldung einen Gruss, bei neuen Benutzern die Einführung (Spec 07) und darunter
je Gruppe «Archiv», «Bestand» und «Verwaltung» eine Kachel für jeden Menüpunkt, den Rolle, Rechtematrix und
Funktionsschalter (Wissen, Steuer) erlauben. Alle Benutzer einer Rolle sehen dieselben Kacheln in derselben Reihenfolge;
ein Inhaber sieht bis zu 20 Kacheln. Diese Spec lässt jeden Benutzer die Kacheln seiner Startseite als Favorit nach oben
holen oder ausblenden, ohne dass sich an Rechten, Menü oder Seiten etwas ändert. Bestandsaufnahme mit Fundstellen in
`design.md`.

Leitgedanken (Begründung in `design.md`):
- **Personalisierung ist Darstellung, nie Recht.** Sie wählt nur aus den Elementen, die der Benutzer ohnehin sieht. Es
  gibt keine neue Zeile der Rechtematrix; jeder Benutzer mit Mandant und einer der vier Archiv-Rollen darf seine eigene
  Startseite anpassen.
- **Ohne Anpassung gilt das Standardlayout seiner Rolle.** Wer nichts ändert, merkt von dieser Spec höchstens die
  Standard-Favoriten (OE-4).
- **Gespeichert werden nur Element-IDs**, je Benutzer und Mandant, nie Inhalte, Namen oder Zähler.
- **Nichts verschwindet still.** Neue Elemente erscheinen sichtbar; ausgeblendete Elemente bleiben über die Seitenleiste
  erreichbar und lassen sich jederzeit wieder einblenden.

Nicht Teil dieser Spec: eigene Kacheln, Links oder Widgets mit Inhalten (z. B. Listen der letzten Dokumente),
Personalisierung der Seitenleiste (OE-6), mandantenweite Vorgaben des Inhabers (OE-5), Änderungen an Rechtematrix,
Einführung oder Anleitungsinhalten über die Nachträge in Requirement 10 hinaus.

Einordnung: Wellen 39 bis 41, nach Fabians Entscheiden in Aufgabe 39.1. Die Spec hängt nur von bestehenden Bausteinen ab
(Spec 01 Anmeldung und Rechte, Spec 04 Wissensfreischaltung, Spec 06 Benutzerlöschung und Mein Konto, Spec 07 Einführung
und Hilfe, Spec 11 Steuer-Funktionsschalter). Schreibweise der Akzeptanzkriterien, Nachweis (Cucumber-Szenario mit Tag
`@req-<x.y>`, Ausnahmen mit «Nachweis: manuell [Fabian]», «Nachweis: Dokument» bzw. «Nachweis: JUnit»), Problem Details
und `[offen: …]`-Marker wie in Spec 01. Die Szenarien liegen unter `features/startseite/` mit dem Tag `@spec-12`;
Browser-Szenarien über Cucumber.js und Playwright. Die Entscheide OE-1 bis OE-7 hat Fabian am 06.12.2026 nach Empfehlung getroffen (`design.md`, «Entscheide»); die
Kriterien verweisen darauf mit «(Entscheid Fabian 06.12.2026, OE-n)».

## Glossar
- **Startseite** – die Seite `/` für angemeldete Benutzer mit Mandant und Rolle: Seitenkopf mit Gruss, gegebenenfalls
  Einführung (Spec 07) und Schnellansicht.
- **Schnellansicht** – der Bereich der Startseite mit den Kacheln, heute die Abschnitte «Archiv», «Bestand» und
  «Verwaltung» (`frontend/src/app/start/start.ts`). Der Begriff stammt aus dem Auftrag; im Code heisst der Bereich bisher
  «Kacheln».
- **Element** – eine Kachel der Schnellansicht. Jedes Element entspricht genau einem Menüpunkt der Seitenleiste
  (`MENUE` in `frontend/src/app/gemeinsam/navigation.ts`) und trägt eine **Element-ID**: kurz, stabil, in Kleinbuchstaben
  mit Bindestrich (z. B. `eingangskorb`, `verwaltung-benutzer`), unabhängig von Pfad und Beschriftung.
- **Element-Katalog** – die eine Liste aller Elemente mit Element-ID, Gruppe, Rechteprüfung und Einführungsdatum, im
  Backend als Quelle und über OpenAPI im Frontend (design.md «Element-Katalog»).
- **Sichtbares Element** – ein Element, das der Benutzer nach Rolle, Rechtematrix und Funktionsschaltern seines Mandanten
  sehen darf, unabhängig von seiner Anpassung. Nur sichtbare Elemente erscheinen auf der Startseite.
- **Zustand eines Elements** – `FAVORIT` (zuoberst im Abschnitt «Favoriten», hervorgehoben), `SICHTBAR` (in seiner
  Gruppe, Standard) oder `AUSGEBLENDET` (nicht auf der Startseite, weiter in der Seitenleiste).
- **Anpassung** – die gespeicherten Zustände eines Benutzers in seinem Mandanten mit Version und Zeitpunkt. Ohne
  Anpassung gilt das Standardlayout.
- **Standardlayout** – die Startseite einer Rolle ohne Anpassung: alle sichtbaren Elemente in ihren Gruppen in der
  Reihenfolge des Katalogs, dazu die Standard-Favoriten der Rolle (OE-4).
- **Bearbeitungsmodus** – Zustand der Startseite, in dem der Benutzer Favoriten, Ausblenden und Reihenfolge ändert und
  dann speichert oder abbricht.

---

### Requirement 1: Element-Katalog und Standardlayout
**User Story:** Als Benutzer möchte ich nach der Anmeldung eine Startseite sehen, die zu meiner Rolle passt, damit ich
ohne Einrichtung arbeiten kann.

#### Acceptance Criteria
1. Das Archiv SOLL für jedes Element der Schnellansicht genau einen Eintrag im Element-Katalog führen, mit eindeutiger,
   stabiler Element-ID, Gruppe, Rechteprüfung und Einführungsdatum; jeder Menüpunkt mit Kachel hat genau eine Element-ID
   und jede Element-ID genau einen Menüpunkt. Nachweis: JUnit (Katalog:
   `StartseitenElementTest.katalogIdsSindStabilEindeutigUndInMenueReihenfolge`,
   `StartseitenElementTest.dtoUndOpenApiEntsprechenDemDomainKatalog`) und Vitest (Abgleich Katalog und `MENUE`).
2. Eine einmal vergebene Element-ID SOLL nicht für ein anderes Element wiederverwendet werden; ändern sich Pfad oder
   Beschriftung eines Elements, bleibt seine ID. Nachweis: Dokument (`design.md`, «Element-Katalog»).
3. WENN ein Benutzer ohne Anpassung die Startseite öffnet, DANN SOLL die App das Standardlayout seiner Rolle zeigen: alle
   sichtbaren Elemente in ihren Gruppen in der Reihenfolge des Katalogs und die sichtbaren Standard-Favoriten seiner Rolle
   im Abschnitt «Favoriten». (Entscheid Fabian 06.12.2026, OE-4)
4. Die Standard-Favoriten je Rolle SOLLEN im Code stehen und nur Elemente nennen, die die Rolle nach der Rechtematrix sehen
   kann. Nachweis: JUnit (jede Rolle, jedes genannte Element ist für sie zulässig:
   `StartseitenElementTest.standardFavoritenSindJeRolleZulaessig`).
5. WENN sich das Standardlayout mit einem Release ändert, DANN SOLL das nur Benutzer ohne Anpassung betreffen; gespeicherte
   Anpassungen bleiben unverändert. Nachweis: JUnit.

### Requirement 2: Favoriten
**User Story:** Als Benutzer möchte ich die Elemente, die ich täglich brauche, als Favorit zuoberst sehen, damit ich sie
ohne Suchen erreiche.

#### Acceptance Criteria
1. WENN der Benutzer im Bearbeitungsmodus ein sichtbares Element als Favorit markiert und speichert, DANN SOLL die App es
   im Abschnitt «Favoriten» über allen Gruppen zeigen, hervorgehoben mit Stern-Symbol und Text, nicht nur mit Farbe.
2. Ein Favorit SOLL auf der Startseite nur einmal erscheinen: im Abschnitt «Favoriten» und nicht zusätzlich in seiner
   Gruppe. (Entscheid Fabian 06.12.2026, OE-3)
3. WENN der Benutzer einen Favoriten wieder abwählt und speichert, DANN SOLL das Element in seiner Gruppe an der Stelle
   des Katalogs erscheinen.
4. Die App SOLL die Reihenfolge der Favoriten änderbar machen, mit den Knöpfen «Nach oben» und «Nach unten» je Favorit;
   die Elemente in den Gruppen behalten die Reihenfolge des Katalogs. (Entscheid Fabian 06.12.2026, OE-2)
5. SOLANGE keine sichtbaren Favoriten bestehen, SOLL der Abschnitt «Favoriten» ausserhalb des Bearbeitungsmodus entfallen.
6. Die besondere Darstellung des Eingangskorbs mit wartenden Dokumenten (Anzahl statt Beschreibung, Hervorhebung, Spec 01,
   8.6) SOLL auch für den Eingangskorb als Favorit gelten.

### Requirement 3: Elemente ausblenden und einblenden
**User Story:** Als Benutzer möchte ich Elemente, die ich nie brauche, von meiner Startseite entfernen, damit sie ruhig und
übersichtlich bleibt.

#### Acceptance Criteria
1. WENN der Benutzer im Bearbeitungsmodus ein Element ausblendet und speichert, DANN SOLL die App es nicht mehr in der
   Schnellansicht zeigen. Ein Favorit, der ausgeblendet wird, verliert seinen Favoritenstatus.
2. Ausblenden SOLL nur die Startseite betreffen: Seitenleiste, Menü auf dem Handy, Zähler in der Seitenleiste, Suche,
   direkte Adressen und Rechte bleiben unverändert. (Entscheid Fabian 06.12.2026, OE-6)
3. Die App SOLL ausgeblendete Elemente im Bearbeitungsmodus in einem eigenen Abschnitt «Ausgeblendet» zeigen, damit der
   Benutzer sie wieder einblenden kann.
4. WENN alle sichtbaren Elemente ausgeblendet sind, DANN SOLL die Startseite einen Leerzustand mit dem Hinweis zeigen, dass
   alle Elemente ausgeblendet sind und die Seitenleiste sie weiter anbietet, samt Knopf «Startseite anpassen». Der Hinweis
   ohne Zugang (heute `start.ts`, Zeilen 90–95) bleibt Benutzern ohne sichtbare Elemente vorbehalten.
5. Jedes sichtbare Element SOLL ausgeblendet werden können, auch der Eingangskorb; der Zähler der Seitenleiste bleibt der
   Hinweis auf wartende Dokumente.

### Requirement 4: Anpassen, speichern und zurücksetzen
**User Story:** Als Benutzer möchte ich meine Änderungen bewusst speichern oder verwerfen und jederzeit zum Standard
zurückkehren, damit ich gefahrlos ausprobieren kann.

#### Acceptance Criteria
1. Die Startseite SOLL im Seitenkopf den Knopf «Startseite anpassen» bieten, solange der Benutzer mindestens ein sichtbares
   Element hat. Er öffnet den Bearbeitungsmodus.
2. SOLANGE der Bearbeitungsmodus aktiv ist, SOLL jede Kachel statt als Link als Karte mit den Knöpfen «Favorit» (mit
   `aria-pressed`), «Ausblenden» bzw. «Einblenden» und bei Favoriten «Nach oben» und «Nach unten» erscheinen; die Knöpfe
   zeigen ausschliesslich Symbole, tragen ihren bisherigen zugänglichen Namen und denselben Text als Tooltip. Ein Klick auf
   die Kachel navigiert nicht. (Auftrag Fabian 09.12.2026)
3. WENN der Benutzer «Speichern» wählt, DANN SOLL die App die Anpassung mit einer Anfrage speichern, den Bearbeitungsmodus
   beenden und «Startseite gespeichert» melden. WENN er «Abbrechen» wählt, DANN SOLL die App die ungespeicherten
   Änderungen ohne Anfrage verwerfen.
4. WENN der Benutzer «Auf Standard zurücksetzen» wählt und die Rückfrage bestätigt, DANN SOLL das Archiv seine Anpassung
   löschen und die App das Standardlayout seiner Rolle zeigen.
5. WENN die Anpassung seit dem Laden auf einem anderen Gerät geändert wurde, DANN SOLL das Archiv das Speichern mit HTTP
   412 `VERSION_KONFLIKT` ablehnen und nichts ändern; die App SOLL den neuen Stand laden, das melden und den
   Bearbeitungsmodus mit dem neuen Stand offen lassen.
6. WENN Speichern oder Zurücksetzen scheitert (Netz, Server), DANN SOLL die App den Bearbeitungsmodus mit den Änderungen
   offen lassen und eine Meldung mit «Erneut versuchen» zeigen; sie SOLL nie einen Erfolg melden, der nicht gespeichert
   ist.
7. Die Seite «Mein Konto» SOLL unter «Darstellung» einen Link «Startseite anpassen» bieten, der die Startseite im
   Bearbeitungsmodus öffnet (`/?anpassen`). Mein Konto selbst speichert dafür nichts (Spec 06, 11.12 bleibt).

### Requirement 5: Rechte und Funktionsschalter
**User Story:** Als Inhaber möchte ich sicher sein, dass die Anpassung der Startseite niemandem mehr Zugang gibt, damit
Rollen und Rechtematrix die einzige Quelle der Berechtigung bleiben.

#### Acceptance Criteria
1. Die App SOLL auf der Startseite nur sichtbare Elemente zeigen; die Anpassung wählt ausschliesslich unter ihnen. Ein
   Favorit, den der Benutzer nach Rolle, Rechtematrix oder Funktionsschalter (Wissen nach Spec 04, 22; Steuer nach
   Spec 11, 1.6) nicht mehr sehen darf, SOLL trotz Favoritenstatus nicht erscheinen, ohne Fehlermeldung.
   Nachweis: JUnit `StartseiteResourceTest.nichtFreigeschaltetesWissenUndAbgeschalteteSteuerSindNichtSichtbar`,
   `StartseitenElementSichtbarkeitTest.sichtbarkeitFolgtFesterTabelleFuerAlleRollenUndSchalter`.
2. Das Archiv SOLL beim Lesen einer Anpassung nur Zustände sichtbarer Elemente liefern und beim Speichern einen Zustand
   für ein Element ablehnen, das der Benutzer nicht sehen darf, mit HTTP 403 `NICHT_ERLAUBT`, ohne etwas zu ändern.
   Eine unbekannte Element-ID, eine doppelte ID oder eine ungültige Reihenfolge SOLL es mit HTTP 400
   `ANFRAGE_UNGUELTIG` ablehnen.
3. WENN ein Element nur vorübergehend nicht sichtbar ist (Funktionsschalter aus, Rolle geändert), DANN SOLL das Archiv
   dessen gespeicherten Zustand beim Speichern der übrigen Elemente unverändert lassen; wird es wieder sichtbar, gilt der
   frühere Zustand. Nachweis: JUnit.
4. Die Schnittstelle der Anpassung SOLL nur angemeldeten Benutzern mit Mandant und einer der vier Archiv-Rollen offen
   stehen; API-Tokens SOLLEN HTTP 403 `NICHT_ERLAUBT` erhalten, ein Benutzer ohne gültigen Mandanten HTTP 403
   `MANDANT_FEHLT`.
5. Diese Spec SOLL keine Aktion der Rechtematrix hinzufügen oder ändern; jeder Benutzer verwaltet nur seine eigene
   Anpassung, und kein Endpunkt nimmt eine fremde Benutzer-ID entgegen. Nachweis: JUnit
   (`EndpunktWaechterTest`, `RechtematrixSpecTest` unverändert grün):
   `StartseiteResourceTest.etagMandantentrennungRollenUndProtokollierung`,
   `StartseiteResourceTest.pfadMitFremderBenutzerkennungIstNichtErreichbar`,
   `EndpunktWaechterTest.jederEndpunktFragtDieRegelAb`, `RechtematrixSpecTest.domainEntsprichtDerSpec`.

### Requirement 6: Speicherung, Schnittstelle und Mandantentrennung
**User Story:** Als Benutzer möchte ich meine Startseite auf dem iPhone und am Computer gleich vorfinden, damit ich sie nur
einmal einrichten muss.

#### Acceptance Criteria
1. Das Archiv SOLL die Anpassung serverseitig je Benutzer (Keycloak-Kennung `sub`) im Schema seines Mandanten speichern, so
   dass sie auf jedem Gerät und Browser gilt, auf dem er sich anmeldet. (Entscheid Fabian 06.12.2026, OE-1)
2. Der Mandant SOLL ausschliesslich aus dem verifizierten Token stammen (`tech.md`, Regel 1); eine Anpassung SOLL in
   keinem anderen Mandanten lesbar oder wirksam sein. Nachweis: JUnit (Repository-Test mit zwei Mandanten) und Cucumber.
3. Das Archiv SOLL beim Lesen die Version der Anpassung als starkes `ETag` liefern (`"0"` ohne Anpassung) und Speichern
   wie Zurücksetzen nur mit passendem `If-Match` ausführen; ohne `If-Match` antwortet es mit HTTP 428 `VERSION_FEHLT`.
4. Eine gespeicherte Anpassung SOLL höchstens so viele Einträge enthalten, wie der Katalog Elemente hat, und Antworten
   SOLLEN `Cache-Control: no-store` tragen. Nachweis: JUnit.
5. WENN das Laden der Anpassung scheitert, DANN SOLL die App das Standardlayout zeigen, mit dem Hinweis, dass die
   persönliche Startseite gerade nicht geladen werden kann, und den Bearbeitungsmodus bis zum erfolgreichen Laden
   sperren. Die Startseite SOLL beim Laden nicht sichtbar umspringen: Bis zur Antwort, höchstens 1,5 Sekunden, zeigt sie
   Platzhalter statt Kacheln.

### Requirement 7: Neue und entfallene Elemente nach Releases
**User Story:** Als Benutzer möchte ich neue Funktionen auf meiner Startseite bemerken, auch wenn ich sie angepasst habe,
damit mir nichts still entgeht.

#### Acceptance Criteria
1. WENN ein Release ein neues Element einführt, DANN SOLL es für Benutzer mit Anpassung im Zustand `SICHTBAR` in seiner
   Gruppe erscheinen, nie ausgeblendet und nie ungefragt als Favorit.
2. WENN das Einführungsdatum eines sichtbaren Elements nach der letzten Speicherung der Anpassung liegt und höchstens 60
   Tage zurückliegt, DANN SOLL die App das Element mit der Pille «Neu» kennzeichnen, bis der Benutzer seine Anpassung
   wieder speichert. (Entscheid Fabian 06.12.2026, OE-7)
3. WENN ein Release ein Element aus dem Katalog entfernt, DANN SOLL das Archiv gespeicherte Zustände dieses Elements beim
   Lesen übergehen und beim nächsten Speichern entfernen; seine Element-ID bleibt gesperrt (1.2). Nachweis: JUnit.

### Requirement 8: Datenschutz, Löschung und Protokollierung
**User Story:** Als Inhaber möchte ich, dass die Anpassung nur das Nötigste speichert und mit dem Benutzer verschwindet,
damit sie den Datenschutz nach revDSG nicht belastet.

#### Acceptance Criteria
1. Die Anpassung SOLL nur Benutzerkennung (`sub`), Element-IDs, Zustand, Reihenfolge der Favoriten, Version und Zeitpunkt
   der letzten Speicherung enthalten; keine Namen, E-Mail-Adressen, Dokumente, Zähler oder Geräteangaben.
   Nachweis: Dokument (Datenmodell) und JUnit (Schema).
2. WENN ein Benutzer nach Spec 06, 3.12 gelöscht wird, DANN SOLL das Archiv seine Anpassung im selben Abschluss löschen.
   Beim Deaktivieren bleibt sie erhalten. Beim Abbau eines Mandanten (Spec 03, 8.3) entfällt sie mit dessen Schema.
3. Das Archiv SOLL Lesen, Speichern und Zurücksetzen der Anpassung weder im Zugriffsprotokoll noch im Protokoll der
   Verwaltung festhalten; Logs nennen nur Fehlercode und Anfrage-ID, nie Element-Listen. Nachweis: JUnit (kein
   Protokolleintrag: `StartseiteResourceTest.etagMandantentrennungRollenUndProtokollierung`) und Dokument
   (Begründung in `design.md`, «Protokollierung»).
4. Die Anpassung SOLL als eigener Datenort in Spec 08 (design.md, Tabelle der Datenorte) aufgeführt sein, mit
   Behandlung «mit dem Benutzer löschen». Nachweis: Dokument (Spec 08, `design.md`, «Dateninventar für Prüfung und
   Ausführung»).
5. «Lokale Einstellungen entfernen» auf Mein Konto (Spec 06, 11.9) SOLL die serverseitige Anpassung nicht berühren; die
   Rückfrage dort nennt sie nicht. Nachweis: Vitest.

### Requirement 9: Oberfläche, Barrierefreiheit und Geräte
**User Story:** Als Benutzer möchte ich meine Startseite mit Tastatur, Screenreader, Maus und Finger gleichermassen
anpassen können, auf dem iPhone wie am Computer.

#### Acceptance Criteria
1. Jede Änderung im Bearbeitungsmodus SOLL mit Tastatur allein möglich sein; es gibt keine Bedienung, die nur per Ziehen
   funktioniert. Nach «Nach oben» oder «Nach unten» bleibt der Fokus auf dem bewegten Element.
2. Die App SOLL jede Änderung im Bearbeitungsmodus über einen Statusbereich ansagen (z. B. «Suche ist jetzt Favorit 2 von
   3», «Kontakte ausgeblendet»); Knöpfe tragen den Namen ihres Elements im zugänglichen Namen.
3. Die Startseite SOLL mit und ohne Bearbeitungsmodus bei 360, 375 und 1280 px, hell und dunkel, ohne waagrechtes Scrollen
   und ohne axe-Befund bedienbar sein; Bedienflächen sind mindestens 44 × 44 px gross (Gestaltung nach
   `docs/oberflaeche/`, Tokens aus `styles.scss`, Symbole über `app-symbol`).
4. Die App SOLL Gruppen-Überschriften, Liste der Kacheln und Abschnitt «Favoriten» als Überschriften und Listen
   auszeichnen, wie die heutige Startseite.
5. SOLANGE das Gerät offline ist, SOLL die Startseite die zuletzt in dieser Sitzung geladene Anpassung zeigen und den
   Bearbeitungsmodus mit Begründung sperren; die App speichert die Anpassung dafür nicht dauerhaft im Browser.

### Requirement 10: Hilfe, Einführung, Tests und Abnahme
**User Story:** Als Fabian möchte ich die Funktion dokumentiert, getestet und auf meinen Geräten abgenommen haben, bevor sie
für alle gilt.

#### Acceptance Criteria
1. Die Benutzeranleitung (`frontend/public/anleitung/`) SOLL einen Abschnitt «Startseite anpassen» erhalten, der
   Hilfe-Katalog einen Eintrag für die Startseite im Bearbeitungsmodus; der Abschnitt «Erste Schritte» erwähnt die
   Anpassung. Nachweis: Dokument und Vitest (Hilfe-Katalog).
2. Die Einführung (Spec 07) SOLL unverändert zwischen Seitenkopf und Schnellansicht stehen und ihre Schritte weiter nach
   Rechten, nicht nach der Anpassung wählen; im Bearbeitungsmodus entfällt sie. Nachweis: Vitest.
3. Die Szenarien SOLLEN je Kriterium mit Netzwerk-Beteiligung zwei Mandanten, die vier Rollen und Gegenproben ohne Recht
   abdecken (Element einer fremden Rolle als Favorit, ausgeschalteter Funktionsschalter, API-Token). Nachweis: Dokument
   (Liste der Szenarien im PR von 41.3).
4. Fabian SOLL die Anpassung auf dem iPhone (installierte App) und am Computer mit demselben Benutzer prüfen: Favorit
   setzen, ausblenden, Reihenfolge ändern, auf dem anderen Gerät sehen, zurücksetzen. Nachweis: manuell [Fabian].

## Rückverfolgung Auftrag → Spec
| Auftrag Fabian (06.12.2026) | Requirement |
| --- | --- |
| Startseite pro Benutzer individuell gestalten | 1, 4, 6 |
| Elemente der Schnellansicht als Favoriten anzeigen | 2 |
| Elemente ausblenden | 3 |
| (abgeleitet) keine Erweiterung von Rechten, Mandantentrennung | 5, 6 |
| (abgeleitet) neue Elemente, Datenschutz, Barrierefreiheit, Abnahme | 7, 8, 9, 10 |

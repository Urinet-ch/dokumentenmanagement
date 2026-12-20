# Implementation Plan: 14 QR-Rechnung

## Status und Arbeitsweise

Aufgaben vom 17.12.2026. Die Umsetzung beginnt nach dem Merge dieser Spec und nach Aufgabe 47.1 (Entscheide E-QR1 bis
E-QR6). Der Start einer Aufgabe richtet sich nach ihren «Abhängig von»-Angaben, nicht nach der Wellengrenze.

Pro Aufgabe ein eigener Branch `feature/14-<aufgabe>-<stichwort>` und PR nach `CLAUDE.md`. Jede Aufgabe liefert für
ihre Anforderungen Cucumber-Szenarien mit `@req-<x.y>` und `@spec-14` unter `features/ki/` (ausser bei
Nachweis-Vermerk) und erfüllt die Definition of Done aus `tech.md`, bei Oberfläche inklusive Bildschirmfotos bei 375 und
1280 px hell und dunkel, axe und Nachführen der Anleitung. Testbelege sind synthetisch (`tools/golden_synth/`); keine
Werte echter Belege in Tests, Logs oder PR-Texten (`CLAUDE.md`, Punkt 9). Die Rechtematrix bleibt unverändert; ein
Fehlercode der API wird nicht neu eingeführt.

Rollen: **[Backend]**, **[Frontend]**, **[QA]**, **[Fabian]** (Entscheide und Abnahme).

## Welle 47: Prüfen, Rechnungsinformationen, Dubletten

- [x] 47.1 Entscheide E-QR1 bis E-QR6 festhalten [Fabian]
  - In design.md «Entscheide» mit Datum vermerken; `[offen: E-QR…]` in requirements.md durch den Entscheid ersetzen und
    betroffene Kriterien ausdrücklich nachführen (Kriterium, alt, neu, Grund).
  - Bei E-QR4 = B entfällt Welle 48; Requirement 8 bleibt mit Vermerk stehen (keine Umnummerierung).
  - Betrifft die Kriterien 1.3, 2.4, 4.2, 7.3, 8.1 und 8.2; deren Nachweis liefern die Umsetzungsaufgaben.
  - Erledigt am 17.12.2026 für E-QR1 bis E-QR6 (E-QR1 bis E-QR4 und E-QR6 jeweils A; E-QR5 dokumentiert in 48.2).

- [x] 47.2 `QrPruefung` in der Domain [Backend]
  - `ki/domain/QrPruefung` und `QrErgebnis` nach design.md «Prüfungen» und «Datenstruktur»; `QrDaten.parse` nutzt sie.
  - Grenzen vor dem Zerlegen: 997 Zeichen, Feldlängen nach IG; Adresstyp `S` und `K`.
  - JUnit `QrPruefungTest`: Beispiele der IG und von ISO 11649, je Grund ein Gegenbeispiel.
  - Nachtrag in Spec 01, design.md «KI».
  - _Anforderungen: 1.1, 1.4, 1.5_
  - _Abhängig von: 47.1_

- [x] 47.3 Ungültiger Code in Prompt und Nachbearbeitung [Backend]
  - `ErfassungPrompt.qr` nur mit gültigem Code; `VorschlagNachbearbeitung` nach E-QR1; Objekt `qr` im Vorschlag
    (design.md «Datenmodell»); Logs nur mit ID, Anzahl und Grund.
  - Eintrag des Missbrauchsfalls in `docs/sicherheit/bedrohungsmodell.md`.
  - Ungültiger Code als eigener Zustand: keine Umstufung nach E2 oder `QR`, Art «bitte prüfen»; der Wert der KI geht dem
    Wert des ungültigen Codes vor.
  - Szenarien: gültiger Code wie bisher, ungültige Prüfziffer der Referenz, IBAN mit falscher Prüfziffer,
    Lieferantenrechnung mit ungültigem Code ohne gelesene IBAN und Fälligkeit (bleibt Lieferantenbeleg).
  - _Anforderungen: 1.2, 1.3, 1.6, 1.7, 7.1_
  - _Abhängig von: 47.2_

- [x] 47.4 Rechnungsinformationen S1 [Backend]
  - `ki/domain/Rechnungsinformationen` nach design.md «Rechnungsinformationen S1»; Übernahme in der Nachbearbeitung vor
    den Muster-Regeln; Sicherheit der Belegnummer nach E-QR2; `herkunft` `QR_S1`.
  - JUnit `RechnungsinformationenTest` mit den Beispielen der Syntaxdefinition; Szenarien mit synthetischen Belegen,
    darunter ein Fremdbeleg mit Nummer im Muster des Mandanten.
  - _Anforderungen: 2.1, 2.2, 2.3, 2.4, 2.5, 2.6, 2.7, 2.8, 2.9_
  - _Abhängig von: 47.3, 47.7_

- [x] 47.5 Zahlungspflichtiger bei eigenen Belegen [Backend]
  - Name aus Zeile 21 nur bei eigenem Beleg als Partner; Adresse nicht lesen.
  - _Anforderungen: 3.1, 3.2, 3.3_
  - _Abhängig von: 47.3_

- [x] 47.6 Mehrere Codes [Backend]
  - `ZxingQrLeser` liefert alle unterschiedlichen Payloads in Seitenreihenfolge innerhalb der Frist; massgebender Code
    nach design.md «Ablauf»; Verhalten nach E-QR6; Nachtrag in Spec 01, design.md «Umsetzung (Aufgabe 3.2)».
  - _Anforderungen: 4.1, 4.2, 4.3_
  - _Abhängig von: 47.3_

- [x] 47.7 Synthetische Testbelege erweitern [QA]
  - `tools/golden_synth/`: Varianten mit Rechnungsinformationen S1, zwei Codes, Adresstyp `K`, ungültiger Prüfziffer
    der Referenz; Tests unter `tools/golden_synth/tests/`. Ausgabe nur ausserhalb des Repos.
  - _Anforderungen: 7.5_
  - _Abhängig von: 47.1_

- [x] 47.8 Dublettenregel `QR_KONTO_REFERENZ` [Backend]
  - Quelle von Konto und Referenz je Dokument klären (design.md «Datenmodell»); bei Bedarf Changeset `<nnn>` gegen
    `origin/main` zum Zeitpunkt des PR. Regel in `DublettenPruefung`; Repository-Test mit zwei Mandanten.
  - Stufen nach der Tabelle in design.md «Datenmodell»; Szenario mit zwei Monatsrechnungen gleicher Referenz und gleichen
    Betrags: keine Dublette, beide lassen sich bestätigen.
  - Nachtrag in Spec 09, design.md «Fachliche Dubletten».
  - _Anforderungen: 5.1, 5.2, 5.3, 5.4, 5.5_
  - _Abhängig von: 47.3_

- [x] 47.9 Herkunft und Hinweise im Eingangskorb [Frontend]
  - Pille «aus QR-Rechnung» und Hinweis nach design.md «Oberfläche» und «Gründe»; Texte in `texte.de-CH.ts`.
  - Anleitung `frontend/public/anleitung/eingangskorb.md` und Hilfe-Katalog nachführen.
  - Browser-Szenarien; Bildschirmfotos 375 und 1280 px hell und dunkel; axe ohne neuen Befund.
  - _Anforderungen: 6.1, 6.2, 6.3_
  - _Abhängig von: 47.3, 47.4_

- [x] 47.10 Abgrenzung prüfen [QA]
  - Szenarien: bestätigtes Dokument und bestehender Vorschlag bleiben unverändert; kein Zahlstatus aus dem Code; ZXing
    einzige Lese-Bibliothek (Abhängigkeitsliste im PR).
  - _Anforderungen: 7.2, 7.3_
  - _Abhängig von: 47.4, 47.5, 47.6_

- [x] 47.11 Golden-Lauf nach der Umsetzung [Fabian]
  - Vor dem Deploy und mit frischem Prüfteil, weil die geänderte Nachbearbeitung die `GATE_KENNUNG` nicht ändert.
  - `GoldenDatensatzIT` manuell wie in Gate 0; im PR nur die Zahlen des Ergebnisses, keine Angaben zu einzelnen Belegen.
  - Abgenommen durch Fabian am 19.12.2026; [Lauf 47.11](../../../docs/spikes/golden-ergebnis.md#lauf-4711-nach-qr-rechnung-18122026).
  - _Anforderungen: 7.4_
  - _Abhängig von: 47.3, 47.4, 47.5, 47.6_

## Welle 48: Rechnungsnummer in der QR-Referenz (nur bei E-QR4 = A)

- [x] 48.1 Konfiguration `qr_referenz_muster` und Vergleich [Backend]
  - Feld in der Konfiguration der Art (Spec 05, Schema, Datei-Export und -Import); Auswertung mit Zeitgrenze und
    Vergleich mit der vorgeschlagenen Belegnummer nach S1, ohne die vorgeschlagene Nummer zu ersetzen. Bei
    Widerspruch mit S1 wird «bitte prüfen» gesetzt.
  - Changeset 234 ist nullable und rückwärtskompatibel; bestehende Mandanten bleiben unverändert. Der Wert für
    `urinet` auf Stufe B wird nach dem Deploy über die Konfigurationsdatei eingespielt.
  - _Anforderungen: 8.1, 8.3_
  - _Abhängig von: 47.3, 48.2_

- [x] 48.2 Wert für `urinet` festlegen [Fabian]
  - E-QR5 beantwortet am 17.12.2026: 19 Nullen, vierstelliges Jahr, dreistellige laufende Nummer, Prüfziffer. Für
    `urinet` gilt `^0{19}(?<jahr>20\d{2})(?<nr>\d{3})$`; geprüft sind Rechnungen eines Jahres.
  - _Anforderungen: 8.2_
  - _Abhängig von: 47.1_

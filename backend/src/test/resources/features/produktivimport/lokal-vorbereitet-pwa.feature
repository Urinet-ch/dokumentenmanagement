# language: de
# Browser-Szenario mit synthetischen Vorschlagsdaten über die API-Attrappe.
@spec-09 @browser @attrappe
Funktionalität: Herkunft lokal vorbereiteter Vorschläge im Eingangskorb

  @req-17.6
  Szenario: Herkunft und Modell anzeigen, nur unsichere Felder markieren
    Angenommen der Eingangskorb enthält:
      | titel             | art      | datum      | betrag | unsicher | lokalesModell             |
      | Lokaler Testbeleg | QUITTUNG | 2026-11-08 | 15.00  | betrag   | synthetisches-lokalmodell |
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Eintrag «Lokaler Testbeleg» die Herkunft «lokal vorbereitet» samt Modell «synthetisches-lokalmodell»
    Und zeigt der Eintrag «Lokaler Testbeleg» bei «Art» den Wert «Quittung» ohne «bitte prüfen»
    Und zeigt der Eintrag «Lokaler Testbeleg» bei «Betrag» den Wert «CHF 15.00» mit «bitte prüfen»
    Und ist die Herkunftskennzeichnung von «Lokaler Testbeleg» bei 320, 375 und 1280 px in beiden Farbschemata barrierefrei

  @req-18.9
  Szenario: Ein bereitgestelltes Dokument wartet sichtbar auf lokale Klassifizierung
    Angenommen der Eingangskorb enthält:
      | titel                  | lokalBereitgestelltAm | lokalerKlassifizierungszustand |
      | Wartet auf Klassierung | 2026-11-07T23:30:00Z  | WARTET                         |
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Eintrag «Wartet auf Klassierung» den Status «wartet auf lokalen Vorschlag» seit «08.11.2026 00:30»
    Und ist die Wartekennzeichnung von «Wartet auf Klassierung» bei 320, 375 und 1280 px in beiden Farbschemata barrierefrei

  @req-18.9
  Szenario: Drei ausdrückliche Freigaben ohne Ergebnis bieten den Online-Vorschlag an
    Angenommen der Eingangskorb enthält:
      | titel                   | lokalBereitgestelltAm | lokalerKlassifizierungszustand |
      | Ohne lokale Klassierung | 2026-11-07T23:30:00Z  | OHNE_ERGEBNIS                  |
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Eintrag «Ohne lokale Klassierung» «lokal ohne Ergebnis – Online-Vorschlag möglich» und bietet den Online-Vorschlag an
    Und ist die Kennzeichnung «lokal ohne Ergebnis» von «Ohne lokale Klassierung» bei 320, 375 und 1280 px in beiden Farbschemata barrierefrei
    Wenn ich beim Eintrag «Ohne lokale Klassierung» «Online-Vorschlag anfordern» mit der Tastatur wähle
    Dann hat das Archiv «Ohne lokale Klassierung» neu angefordert
    Und kündigt die Eingangskorb-Statusmeldung die Online-Anforderung an

  @req-18.14
  Szenario: Der Online-Vorschlag zeigt statt der lokalen Herkunft «online»
    Angenommen der Eingangskorb enthält:
      | titel                | art      | lokalesModell            | herkunft |
      | Online Testvorschlag | QUITTUNG | synthetisches-lokalmodell | ONLINE   |
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Eintrag «Online Testvorschlag» die Herkunft «online» statt «lokal vorbereitet»
    Und ist die Herkunftskennzeichnung von «Online Testvorschlag» bei 320, 375 und 1280 px in beiden Farbschemata barrierefrei

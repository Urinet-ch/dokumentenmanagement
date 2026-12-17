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
    Und ist die Herkunftskennzeichnung von «Lokaler Testbeleg» bei 375 und 1280 px in beiden Farbschemata barrierefrei

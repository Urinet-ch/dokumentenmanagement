# language: de
@spec-11 @browser @attrappe
Funktionalität: Steuer-Vorschläge im Eingangskorb
  Die Browser-Attrappe belegt die Darstellung; Validierung und Speicherung prüfen die Backendtests.

  @teilnachweis-2.2
  Szenario: Fehlende Steuerwerte sind als prüfbedürftig sichtbar
    Angenommen der Eingangskorb enthält:
      | titel              | art                 | datum      | betrag |
      | Synthetischer Beleg | LIEFERANTENRECHNUNG | 2026-11-02 | 12.35  |
    Und der Steuer-Vorschlag enthält fehlende Werte
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann sind die fehlenden Steuerwerte bei 375 und 1280 px in beiden Farbschemata sichtbar und barrierefrei

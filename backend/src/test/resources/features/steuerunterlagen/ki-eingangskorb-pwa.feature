# language: de
@spec-11 @browser @attrappe @infra-steuermappe-testsetup
Funktionalität: Steuer-Vorschläge im Eingangskorb
  Die Browser-Attrappe belegt die Darstellung; Validierung und Speicherung prüfen die Backendtests.

  @teilnachweis-2.1
  Szenario: Ein vollständiger Steuervorschlag erscheint im Eingangskorb
    Angenommen der Eingangskorb enthält:
      | titel               | art                 | datum      | betrag |
      | Synthetischer Beleg | LIEFERANTENRECHNUNG | 2026-11-02 | 12.35  |
    Und der Steuer-Vorschlag enthält Jahr, Kategorie und Betrag
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Eingangskorb den unbestätigten Steuer-Vorschlag mit Jahr, Kategorie und Betrag

  @teilnachweis-2.2
  Szenario: Fehlende Steuerwerte sind als prüfbedürftig sichtbar
    Angenommen der Eingangskorb enthält:
      | titel              | art                 | datum      | betrag |
      | Synthetischer Beleg | LIEFERANTENRECHNUNG | 2026-11-02 | 12.35  |
    Und der Steuer-Vorschlag enthält fehlende Werte
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann sind die fehlenden Steuerwerte bei 375 und 1280 px in beiden Farbschemata sichtbar und ohne Layoutfehler
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

  @teilnachweis-2.6
  Szenario: Ein unvollständiges Nachlaufergebnis wird korrigiert und ausdrücklich bestätigt
    Angenommen das Archiv liefert einen unvollständigen Steuer-Nachlauf
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Suche über das Menü öffne
    Und ich den Treffer «Rechnung Vereinsfest Seedorf» öffne
    Dann ist der Nachlaufvorschlag bei 375 und 1280 px in beiden Farbschemata sichtbar und ohne Layoutfehler
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Wenn ich den Nachlaufvorschlag mit einer Begründung korrigiere
    Dann bleibt die Korrektur ein Vorschlag, bis ich sie ausdrücklich bestätige

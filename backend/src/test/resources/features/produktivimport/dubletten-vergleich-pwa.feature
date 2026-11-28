# language: de
# Teilnachweis mit synthetischer API-Attrappe: Nur der lesende Vergleich ist umgesetzt.
# Vorschlag, Aktionen und verknüpfte Fassungen/Anhänge fehlen noch.
@spec-09 @browser @attrappe
Funktionalität: Sichtbare Dubletten im Eingangskorb vergleichen

  @teilnachweis-11.4
  Szenario: Eine sichtbare Dublette wird auf Handy und Desktop verglichen
    Angenommen eine synthetische sichtbare Dublette liegt im Eingangskorb
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Dublettenvergleich beide Dokumente und die Trefferstufe
    Und ist der Dublettenvergleich bei 375 und 1280 px in beiden Farbschemata barrierefrei

  @teilnachweis-11.4
  Szenario: Ein nicht sichtbares Gegenstück wird nicht preisgegeben
    Angenommen eine synthetische unsichtbare Dublette liegt im Eingangskorb
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Dublettenvergleich nur den allgemeinen Hinweis

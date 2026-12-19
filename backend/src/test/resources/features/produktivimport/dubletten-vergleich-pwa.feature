# language: de
# Teilnachweis mit synthetischer API-Attrappe; die vollständigen Entscheide prüft das Backend.
@spec-09 @browser @attrappe
Funktionalität: Sichtbare Dubletten im Eingangskorb vergleichen

  @teilnachweis-11.4
  Szenario: Eine sichtbare Dublette wird auf Handy und Desktop verglichen
    Angenommen eine synthetische sichtbare Dublette liegt im Eingangskorb
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Dublettenvergleich beide Dokumente und die Trefferstufe
    Und ist der Dublettenvergleich bei 375 und 1280 px in beiden Farbschemata ohne Layoutfehler
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

  @teilnachweis-11.4
  Szenario: Ein nicht sichtbares Gegenstück wird nicht preisgegeben
    Angenommen eine synthetische unsichtbare Dublette liegt im Eingangskorb
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Dublettenvergleich nur den allgemeinen Hinweis

  @teilnachweis-11.6
  Szenario: Eine sichtbare Dublette wird als Fassung verknüpft
    Angenommen eine synthetische sichtbare Dublette liegt im Eingangskorb
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Und ich die Dublette als Fassung mit Grund verknüpfe
    Dann speichert das Archiv den Dublettenentscheid mit Grund

  @teilnachweis-11.8
  Szenario: Die Dokumentansicht zeigt Fassungen und Anhänge
    Angenommen das Archiv liefert synthetische Suchtreffer
    Und eine synthetische Fassung und ein Anhang sind verknüpft
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und ich die Suche über das Menü öffne
    Wenn ich nach «Seedorf» suche
    Und ich den Treffer «Rechnung Vereinsfest Seedorf» öffne
    Dann zeigt die Dokumentansicht die verknüpfte Fassung und den Anhang
    Und ist die Dokumentansicht mit Verknüpfungen bei 375 und 1280 px in beiden Farbschemata ohne Layoutfehler
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

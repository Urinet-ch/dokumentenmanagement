# language: de
# Alle Namen, Jahreszahlen und Benutzer sind synthetisch; echte Daten bleiben ausserhalb der CI.
@spec-11 @browser @attrappe
Funktionalität: Jahresfreigaben in der Verwaltung

  @req-8.5
  Szenariogrundriss: Die Karte ist nur für Inhaber des jeweiligen Mandanten sichtbar
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und die Jahresfreigaben liefern mandantengebundene synthetische Daten
    Und ich bin als «<rolle>» im Mandanten «<mandant>» angemeldet
    Wenn ich die Seite «/verwaltung/benutzer» öffne
    Dann ist die Jahresfreigabekarte nur für Inhaber des Tokenmandanten sichtbar

    Beispiele:
      | rolle            | mandant |
      | inhaber          | urinet  |
      | inhaber          | vhf-gsk |
      | mitarbeiter      | urinet  |
      | mitarbeiter      | vhf-gsk |
      | treuhaender      | urinet  |
      | treuhaender      | vhf-gsk |
      | geschaeftsstelle | urinet  |
      | geschaeftsstelle | vhf-gsk |

  @req-8.3 @req-8.5
  Szenario: Eine Jahresfreigabe wird tastaturbedienbar bestätigt und neu geladen
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und die Jahresfreigaben liefern mandantengebundene synthetische Daten
    Und das Browserfenster ist 320 Pixel breit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Seite «/verwaltung/benutzer» öffne
    Und ich die Jahresfreigabe für 2025 mit der Tastatur erteile
    Dann wird die Jahresfreigabe nach Bestätigung einmalig und mandantengebunden gespeichert
    Und ist die Jahresfreigabekarte bei 320 Pixeln ohne Überlauf und axe-Befund

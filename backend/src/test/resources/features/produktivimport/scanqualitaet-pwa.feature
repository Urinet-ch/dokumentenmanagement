# language: de
# Die API-Antwort ist synthetisch; Speicherung und echte Bestätigung belegt scanqualitaet.feature.
@spec-09 @browser @attrappe @scanqualitaet-pwa
Funktionalität: Scanqualitätsvermerke im Eingangskorb

  @req-13.3
  Szenariogrundriss: Markierte Seiten prüfen und bestätigen (<breite> px, <schema>)
    Angenommen das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und im Eingangskorb liegt ein Scan mit zwei markierten Seiten
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich den Eingangskorb über das Menü öffne
    Dann zeigt die Scanqualität die erste Seite und ihren Grund
    Wenn ich die zweite markierte Seite wähle
    Dann zeigt die Scanqualität die zweite Seite und ihren Grund
    Und ist der Eingangskorb mit Scanqualität ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Wenn ich beim Eintrag «Scan Muster» auf «Bestätigen» tippe
    Dann hat das Archiv «Scan Muster» bestätigt mit:
      | art    | LIEFERANTENRECHNUNG |
      | datum  | 2026-11-02          |
      | betrag | 1234.5              |

    Beispiele:
      | breite | schema |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

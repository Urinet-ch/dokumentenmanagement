# language: de
# Eingangskorb-PWA gegen das echte Archiv im Testmodus. Dokumente, Vorschläge und Seitenbilder sind synthetisch.
@spec-01 @browser
Funktionalität: Eingangskorb im echten Archiv

  Hintergrund:
    Angenommen die PWA spricht mit dem Archiv im Testmodus

  @req-8.4
  Szenario: Ein vorgeschlagenes Dokument auf dem Handy bestätigen
    Angenommen im echten Archiv gibt es das korrekt vorgeschlagene Eingangskorb-Dokument «Quittung Probe»
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann scrollt die Seite nicht horizontal
    Wenn ich beim Eintrag «Quittung Probe» auf «Bestätigen» tippe
    Dann ist das echte Dokument «Quittung Probe» im Archiv im Status «ARCHIVIERUNG»
    Und habe ich dafür höchstens 2 Mal getippt

  @req-8.13
  Szenario: Die Grossansicht lässt den Kartenentwurf unverändert
    Angenommen im echten Archiv gibt es das Eingangskorb-Dokument «Beispielbeleg» mit 2 Seiten
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Und ich beim Eintrag «Beispielbeleg» auf «Angaben ändern» tippe
    Und ich beim Eintrag «Beispielbeleg» in «Titel» «Geänderter Entwurf» eingebe
    Dann lässt sich die Grossansicht über das Vorschaubild öffnen und schliessen, ohne den Entwurf zu verlieren
    Und ist die Grossansicht bei 375 und 1280 px bedienbar

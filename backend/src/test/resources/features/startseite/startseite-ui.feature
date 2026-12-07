# language: de
@spec-12 @browser @attrappe
Funktionalität: Persönliche Startseite im Browser
  Die Startseite kann individuell angepasst werden, ohne die Navigation oder Berechtigungen zu verändern.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-2.1 @req-2.2 @req-2.4 @req-4.2 @req-4.3 @req-9.1 @req-9.2
  Szenario: Favoriten setzen und mit Knöpfen sortieren
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Kontakte als Favorit» per Tastatur wähle
    Und ich «Suche nach unten» wähle
    Und ich «Kontakte nach oben» wähle
    Dann wird die Favoritenreihenfolge angekündigt
    Wenn ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Und sind die Favoriten in der Reihenfolge «Eingangskorb, Kontakte, Erfassen, Suche»

  @req-3.1 @req-3.2
  Szenario: Ausblenden betrifft nur die Startseite
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Suche ausblenden» wähle
    Und ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Und wird «Suche» nicht mehr auf der Startseite angezeigt
    Und bietet die Seitenleiste «Suche» weiterhin an

  @req-3.3 @req-3.4
  Szenario: Alle ausgeblendeten Elemente bleiben im Bearbeitungsmodus erreichbar
    Angenommen die persönliche Startseiten-API ist bereit
    Und die persönliche Startseiten-API startet mit allen Elementen ausgeblendet
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann zeigt die Startseite den Leerzustand für ausgeblendete Elemente
    Wenn ich die Startseite anpasse
    Und ich «Suche einblenden» wähle
    Und ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Und wird «Suche» auf der Startseite angezeigt

  @req-4.4
  Szenario: Zurücksetzen stellt das Standardlayout wieder her
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Suche ausblenden» wähle
    Und ich «Speichern» wähle
    Und ich die Startseite anpasse
    Und ich «Auf Standard zurücksetzen» wähle
    Und ich bestätige «Auf Standard zurücksetzen» im Dialog
    Dann zeigt die Startseite «Suche» wieder als Favorit

  @req-7.2
  Szenario: Neue Elemente erhalten die Pille «Neu»
    Angenommen die persönliche Startseiten-API ist bereit
    Und die persönliche Startseiten-API meldet «Kontakte» als neu
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann zeigt «Kontakte» die Pille «Neu»

  @req-9.1 @req-9.2
  Szenario: Die Startseite bleibt barrierefrei bei verschiedenen Ansichten
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann ist die Startseite bei 375 und 1280 Pixeln in hell und dunkel ohne axe-Befund

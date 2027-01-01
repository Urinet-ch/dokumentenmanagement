# language: de
@spec-04 @browser
Funktionalität: Wissensbasis auf schmalen Bildschirmen lesen

  @req-3.8 @req-15.2 @req-15.4 @req-16.1 @req-16.2 @req-16.4 @req-16.5 @req-16.7 @responsive
  Szenario: Sichtbare Seiten und Quellen am Handy lesen
    Angenommen synthetische Wissensseiten sind für die Oberfläche verfügbar
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Wissensoberfläche auf 375 Pixeln öffne
    Dann zeigt der Wissensindex die synthetische Wissensseite
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Dann sind Index, Seite, Quellen und Log ohne horizontales Scrollen und ohne Sichtbefund bedienbar
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

  @req-21.6
  Szenario: Webseitenfreigabe in allen Ansichten bestätigen und entziehen
    Angenommen synthetische Wissensseiten sind für die Oberfläche verfügbar
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Wissensoberfläche auf 375 Pixeln öffne
    Dann ist die Webseitenfreigabe auf Handy und Desktop zugänglich und nur nach Bestätigung veränderbar

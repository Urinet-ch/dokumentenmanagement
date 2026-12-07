# language: de
@spec-12 @browser @attrappe
Funktionalität: Persönliche Startseite im Browser
  Die Startseite kann individuell angepasst werden, ohne die Navigation oder Berechtigungen zu verändern.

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

  @req-2.3 @req-2.5
  Szenario: Abgewählte Favoriten erscheinen wieder in ihren Gruppen
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Eingangskorb als Favorit» per Tastatur wähle
    Und ich «Erfassen als Favorit» per Tastatur wähle
    Und ich «Suche als Favorit» per Tastatur wähle
    Und ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Und entfällt der Favoritenabschnitt und die Archivgruppe zeigt «Eingangskorb, Erfassen, Suche» in Katalogreihenfolge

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

  @req-9.3 @req-9.4
  Szenario: Die Startseite bleibt barrierefrei bei verschiedenen Ansichten
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann sind Favoriten und Gruppen als Überschriften und Listen ausgezeichnet
    Dann ist die Startseite bei 375 und 1280 Pixeln in hell und dunkel ohne axe-Befund
    Wenn ich die Startseite anpasse
    Dann ist die Startseite bei 375 und 1280 Pixeln in hell und dunkel ohne axe-Befund

  @req-4.5
  Szenario: Ein Konflikt lädt den Stand des anderen Geräts
    Angenommen die persönliche Startseiten-API ist bereit
    Und die Startseite wird auf einem anderen Gerät geändert
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Kontakte als Favorit» per Tastatur wähle
    Und ich «Speichern» wähle
    Dann ist der neu geladene Stand im Bearbeitungsmodus sichtbar
    Wenn ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Und wird «Suche» auf der Startseite angezeigt

  @req-4.6
  Szenario: Ein Speicherfehler erhält den Entwurf
    Angenommen die persönliche Startseiten-API ist bereit
    Und das nächste Speichern der Startseite schlägt fehl
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Kontakte als Favorit» per Tastatur wähle
    Und ich «Speichern» wähle
    Dann bleiben die Änderungen mit Fehlermeldung im Bearbeitungsmodus
    Wenn ich «Speichern» wähle
    Dann ist die Startseite gespeichert

  @req-5.2
  Szenario: Nach einem Rechtefehler werden Anmeldung und Startseite neu geladen
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und die Startseiten-API entzieht beim Speichern das Recht auf «Benutzer»
    Wenn ich die Startseite anpasse
    Und ich «Benutzer als Favorit» per Tastatur wähle
    Und ich «Speichern» wähle
    Dann werden die Rechte aktualisiert und der Startseitenfehler angezeigt

  @req-6.5
  Szenario: Ladefehler zeigt das Standardlayout und sperrt die Bearbeitung
    Angenommen die persönliche Startseiten-API ist bereit
    Und die Startseiten-API kann den Stand nicht laden
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann zeigt die Startseite den Ladefehler und sperrt die Anpassung

  @req-9.5
  Szenario: Offline bleibt der geladene Stand sichtbar
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Suche ausblenden» wähle
    Und ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Wenn das Gerät geht offline
    Dann ist die Anpassung mit Offline-Begründung gesperrt
    Und wird «Suche» nicht mehr auf der Startseite angezeigt

  @req-4.7
  Szenario: Mein Konto öffnet die Startseitenanpassung
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich «Mein Konto» in der Kopfzeile wähle
    Und ich öffne die Startseitenanpassung von Mein Konto
    Dann ist der Bearbeitungsmodus geöffnet
    Und hat «Mein Konto» keine Daten an das Archiv gesendet

  @req-2.6 @req-3.5
  Szenario: Auch der Eingangskorb kann ausgeblendet werden
    Angenommen die persönliche Startseiten-API ist bereit
    Und ein synthetisches Dokument wartet im Eingangskorb
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann zeigt der Favorit Eingangskorb die Anzahl und Hervorhebung
    Wenn ich die Startseite anpasse
    Und ich blende den Eingangskorb aus
    Und ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Und bleibt der Eingangskorb-Zähler in der Seitenleiste sichtbar

  Szenario: Browser-Zurück schützt und verwirft den Entwurf nach Bestätigung
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Kontakte als Favorit» per Tastatur wähle
    Und ich gehe im Browser zurück und lehne das Verwerfen ab
    Dann ist der Bearbeitungsmodus geöffnet
    Wenn ich gehe im Browser zurück und bestätige das Verwerfen
    Dann ist der Bearbeitungsmodus geschlossen

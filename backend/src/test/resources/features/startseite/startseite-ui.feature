# language: de
@spec-12 @browser @attrappe @infra-startseite-testaufraeumen
Funktionalität: Persönliche Startseite im Browser
  Die Startseite kann individuell angepasst werden, ohne die Navigation oder Berechtigungen zu verändern.

  @req-1.3 @req-4.1
  Szenariogrundriss: Das Standardlayout entspricht der Rolle
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «<rolle>» im Mandanten «<mandant>» angemeldet
    Dann zeigt die Startseite die Standardfavoriten «<favoriten>» und alle übrigen Menüpunkte in Katalogreihenfolge
    Und bietet der Seitenkopf die Anpassung an

    Beispiele:
      | rolle             | mandant | favoriten                        |
      | inhaber           | urinet  | Eingangskorb, Erfassen, Suche    |
      | mitarbeiter       | urinet  | Erfassen, Eingangskorb           |
      | treuhaender       | urinet  | Suche, Jahresexport              |
      | geschaeftsstelle  | vhf-gsk | Eingangskorb, Erfassen, Suche    |

  @req-2.1 @req-2.4 @req-4.3 @req-9.1 @req-9.2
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

  @req-2.2
  Szenario: Ein Favorit erscheint nicht zusätzlich in seiner Gruppe
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Kontakte als Favorit» per Tastatur wähle
    Und ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Und erscheint «Kontakte» nur im Favoritenabschnitt, nicht in der Gruppe «Bestand»

  @req-4.2
  Szenario: Die Favoritensteuerung ist zugänglich und navigiert im Bearbeitungsmodus nicht
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Dann ist «Kontakte» im Bearbeitungsmodus eine Karte ohne Link und der Favorit-Knopf ist nicht gedrückt
    Wenn ich «Kontakte als Favorit» per Tastatur wähle
    Dann haben die Kachelaktionen nur Icons mit zugänglichem Namen und Tooltip
    Und ist der Favorit-Knopf für «Kontakte» gedrückt und die Adresse unverändert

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
    Und die Suche liefert synthetische Suchtreffer
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Suche ausblenden» wähle
    Und ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Und wird «Suche» nicht mehr auf der Startseite angezeigt
    Und bietet die Seitenleiste «Suche» weiterhin an
    Wenn ich die Ansicht auf Handybreite ändere
    Und ich im Menü «Suche» wähle
    Dann bin ich auf der Seite «/suche»
    Und hat die Suche ihre Treffer geladen
    Wenn ich die direkte Adresse der Suche neu öffne und mich erneut anmelde
    Dann bin ich auf der Seite «/suche»
    Und hat die Suche ihre Treffer geladen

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

  @req-4.3
  Szenario: Abbrechen verwirft den Entwurf ohne Anfrage
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Kontakte als Favorit» per Tastatur wähle
    Und ich «Abbrechen» wähle
    Dann ist der Entwurf ohne Speicheranfrage verworfen

  @req-7.1 @req-7.2
  Szenario: Neue Elemente erhalten die Pille «Neu»
    Angenommen die persönliche Startseiten-API ist bereit
    Und die persönliche Startseiten-API meldet «Kontakte» als neu
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann zeigt «Kontakte» die Pille «Neu»

  @req-9.3 @req-9.4 @responsive
  Szenario: Die Startseite bleibt barrierefrei bei verschiedenen Ansichten
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann sind Favoriten und Gruppen als Überschriften und Listen ausgezeichnet
    Dann ist die Startseite bei 360, 375 und 1280 Pixeln in hell und dunkel ohne Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Wenn ich die Startseite anpasse
    Dann ist die Startseite bei 360, 375 und 1280 Pixeln in hell und dunkel ohne Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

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

  @req-6.1 @req-4.5
  Szenario: Zwei Browser desselben Benutzers sehen denselben gespeicherten Stand
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und derselbe Benutzer ist auch in einem zweiten Browser-Kontext angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Kontakte als Favorit» per Tastatur wähle
    Und ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Wenn der zweite Browser versucht seinen veralteten Entwurf zu speichern
    Dann meldet der zweite Browser den Konflikt und zeigt den neuen Stand
    Wenn der zweite Browser neu geladen und derselbe Benutzer erneut angemeldet wird
    Dann zeigt der zweite Browser den gespeicherten Favoriten «Kontakte»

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

  @req-4.6
  Szenario: Ein Fehler beim Zurücksetzen erhält den Entwurf
    Angenommen die persönliche Startseiten-API ist bereit
    Und das nächste Zurücksetzen der Startseite schlägt fehl
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Kontakte als Favorit» per Tastatur wähle
    Und ich «Auf Standard zurücksetzen» wähle
    Und ich bestätige «Auf Standard zurücksetzen» im Dialog
    Dann bleiben die Änderungen mit Fehlermeldung im Bearbeitungsmodus
    Wenn ich «Auf Standard zurücksetzen» wähle
    Und ich bestätige «Auf Standard zurücksetzen» im Dialog
    Dann zeigt die Startseite «Suche» wieder als Favorit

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

  @req-6.5
  Szenario: Auch ein nicht gefundener Endpunkt wird als Ladefehler gemeldet
    Angenommen die persönliche Startseiten-API ist bereit
    Und die Startseiten-API antwortet beim Laden mit HTTP 404
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann zeigt die Startseite den Ladefehler und sperrt die Anpassung

  @req-6.5
  Szenario: Langsames Laden zeigt erst Platzhalter und springt danach nicht um
    Angenommen die persönliche Startseiten-API ist bereit
    Und die Startseiten-API verzögert eine gespeicherte Anpassung
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann zeigt die Startseite beim Laden nur den Platzhalter
    Und erscheint nach der Zeitgrenze das Standardlayout ohne späteren Sprung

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

  @req-10.1
  Szenario: Die Anleitung zur Startseite ist über die Hilfe erreichbar
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Hilfe-Leiste öffne
    Und ich in der Hilfe-Leiste den Abschnitt «Startseite anpassen» wähle
    Dann zeigt die Hilfe-Leiste den Abschnitt «Startseite anpassen»
    Und liefert das Archiv die Anleitung «startseite» als Markdown aus dem Build aus

  @req-10.2
  Szenario: Die Einführung bleibt über der Schnellansicht und entfällt beim Anpassen
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann sehe ich die Einführung mit meiner Rolle «Inhaber» über den Kacheln
    Wenn ich die Startseite anpasse
    Dann sehe ich die Startseite ohne Einführung

  @req-8.5
  Szenario: Lokale Einstellungen entfernen lässt die persönliche Startseite bestehen
    Angenommen die persönliche Startseiten-API ist bereit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Und ich «Kontakte als Favorit» per Tastatur wähle
    Und ich «Speichern» wähle
    Dann ist die Startseite gespeichert
    Wenn ich «Mein Konto» in der Kopfzeile wähle
    Und ich auf «Mein Konto» «Lokale Einstellungen entfernen» wähle
    Dann nennt die Rückfrage die Startseite nicht
    Wenn ich die Rückfrage auf «Mein Konto» mit «Entfernen» bestätige
    Dann hat «Mein Konto» keine Daten an das Archiv gesendet
    Wenn ich die Startseite neu öffne und mich erneut anmelde
    Dann ist «Kontakte» weiterhin als Favorit gespeichert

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

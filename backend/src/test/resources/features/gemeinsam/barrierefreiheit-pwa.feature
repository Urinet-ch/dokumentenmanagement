# language: de
@spec-01 @browser @attrappe @barrierefreiheit-n6
Funktionalität: Zentrale Seiten für alle Rollen prüfen

  Szenario: Anmelderückkehr nach fehlgeschlagener Anmeldung prüfen
    Wenn ich die Seite «/anmeldung» öffne
    Dann sehe ich die Meldung «Die Anmeldung ist fehlgeschlagen. Bitte versuchen Sie es erneut.»
    Und ist die Anmelderückkehr in allen vier Ansichten ohne Überlauf und axe-Befund

  Szenariogrundriss: Das Impressum ist bei 375 Pixeln ohne Überlauf und axe-Befund; sein erster Link ist mit Tab erreichbar
    Angenommen das Browserfenster ist 375 Pixel breit
    Und das Farbschema ist «<schema>»
    Wenn ich die Seite «/impressum» öffne
    Dann sehe ich das Impressum
    Und ist die aktuelle Ansicht ohne Überlauf und axe-Befund
    Und lässt sich der erste Link des sichtbaren Seiteninhalts mit Tab erreichen

    Beispiele:
      | schema |
      | hell   |
      | dunkel |

  Szenario: Kontakt, Stapeldetail und Erfassung in allen Ansichten prüfen
    Angenommen ein synthetischer Kontakt und ein synthetischer Stapel sind verfügbar
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Kontakte» wähle
    Dann zeigt die Kontaktliste den synthetischen Kontakt
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Wenn ich den synthetischen Kontakt öffne
    Dann zeigt das Kontaktdetail die synthetischen Stammdaten
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Wenn ich im Menü «Stapel» wähle
    Und ich den synthetischen Stapel öffne
    Dann zeigt das Stapeldetail das synthetische Protokoll
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Wenn ich im Menü «Erfassen» wähle
    Dann ist die Erfassungsseite sichtbar
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund

  Szenariogrundriss: Dateiauswahl bei 320 Pixeln mit der Tastatur bedienen
    Angenommen das Browserfenster ist 320 Pixel breit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Erfassen» wähle
    Dann ist die Erfassungsseite sichtbar
    Und ist das Farbschema der aktuellen Ansicht «<schema>»
    Und lässt sich die Dateiauswahl mit sichtbarem Tastaturfokus bedienen
    Und ist die aktuelle Ansicht ohne Überlauf und axe-Befund

    Beispiele:
      | schema |
      | hell   |
      | dunkel |

  Szenariogrundriss: Einladungsfehler bei 320 Pixeln mit der Tastatur prüfen
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und das Browserfenster ist 320 Pixel breit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Dann ist das Farbschema der aktuellen Ansicht «<schema>»
    Und sind die Einladungsfelder und ihre Fehler mit der Tastatur zugänglich
    Und ist die aktuelle Ansicht ohne Überlauf und axe-Befund

    Beispiele:
      | schema |
      | hell   |
      | dunkel |

  Szenariogrundriss: Weitere Rollen bedienen die Dateiauswahl bei 320 Pixeln
    Angenommen das Browserfenster ist 320 Pixel breit
    Und ich bin als «<rolle>» im Mandanten «<mandant>» angemeldet
    Wenn ich im Menü «Erfassen» wähle
    Dann ist die Erfassungsseite sichtbar
    Und lässt sich die Dateiauswahl mit sichtbarem Tastaturfokus bedienen
    Und ist die aktuelle Ansicht ohne Überlauf und axe-Befund

    Beispiele:
      | rolle            | mandant |
      | mitarbeiter      | urinet  |
      | geschaeftsstelle | vhf-gsk |

  Szenariogrundriss: Dokumentartenverwaltung bei 320 Pixeln mit der Tastatur bedienen
    Angenommen die Verwaltungsseite liefert synthetische Konfigurationsdaten
    Und das Browserfenster ist 320 Pixel breit
    Und ich die Seite «/verwaltung/dokumentarten» öffne
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Dann ist das Farbschema der aktuellen Ansicht «<schema>»
    Und lässt sich der Verwaltungsbereich mit sichtbarem Tastaturfokus wechseln
    Und ist die aktuelle Ansicht ohne Überlauf und axe-Befund

    Beispiele:
      | schema |
      | hell   |
      | dunkel |

  Szenariogrundriss: Hilfe-Dialog bei 320 Pixeln mit Tastatur schliessen
    Angenommen das Browserfenster ist 320 Pixel breit
    Wenn ich die Seite «/» öffne
    Dann ist das Farbschema der aktuellen Ansicht «<schema>»
    Wenn ich die Hilfe-Leiste öffne
    Dann liegt der Fokus auf der Überschrift der Hilfe-Leiste
    Und ist der Hilfe-Dialog ohne Überlauf und axe-Befund
    Wenn ich in der Hilfe-Leiste weitertabbe
    Und ich die Hilfe-Leiste mit Escape schliesse
    Dann ist der Knopf «Hilfe» wieder fokussiert
    Wenn ich die Hilfe-Leiste öffne
    Und ich die Hilfe-Leiste über «Schliessen» schliesse
    Dann ist der Knopf «Hilfe» wieder fokussiert

    Beispiele:
      | schema |
      | hell   |
      | dunkel |

  Szenariogrundriss: Lade- und Fehlerzustand der Wissensseite bei 320 Pixeln
    Angenommen der Wissensindex lädt verzögert und schlägt fehl
    Und das Browserfenster ist 320 Pixel breit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Wissen» wähle
    Dann ist das Farbschema der aktuellen Ansicht «<schema>»
    Und sind Lade- und Fehlerzustand des Wissensindex zugänglich

    Beispiele:
      | schema |
      | hell   |
      | dunkel |

  Szenariogrundriss: Fehler der Anleitung bei 320 Pixeln beheben
    Angenommen die Datei «/anleitung/probleme.md» ist nicht ladbar
    Und das Browserfenster ist 320 Pixel breit
    Wenn ich die Seite «/hilfe» öffne
    Dann ist das Farbschema der aktuellen Ansicht «<schema>»
    Und zeigt der Abschnitt «probleme» den Hinweis «Dieser Teil der Anleitung ist gerade nicht verfügbar. Bitte versuchen Sie es später erneut.» mit dem Knopf «Erneut versuchen»
    Und ist die aktuelle Ansicht ohne Überlauf und axe-Befund
    Wenn die Datei «/anleitung/probleme.md» wieder ladbar ist
    Und ich beim Abschnitt «probleme» «Erneut versuchen» wähle
    Dann zeigt der Abschnitt «probleme» seinen Text

    Beispiele:
      | schema |
      | hell   |
      | dunkel |

  Szenariogrundriss: Startseite bei 320 Pixeln bearbeiten und Rückfrage schliessen
    Angenommen die persönliche Startseiten-API ist bereit
    Und das Browserfenster ist 320 Pixel breit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich die Startseite anpasse
    Dann ist das Farbschema der aktuellen Ansicht «<schema>»
    Und ist die aktuelle Ansicht ohne Überlauf und axe-Befund
    Wenn ich «Auf Standard zurücksetzen» wähle
    Dann ist die Rückfrage mit Escape und Fokus bedienbar

    Beispiele:
      | schema |
      | hell   |
      | dunkel |

  Szenariogrundriss: Zentrale Seiten bei beiden Bildschirmgrössen und Farbschemata für <rolle>
    Angenommen der Eingangskorb enthält:
      | titel         | art      |
      | Beispielbeleg | QUITTUNG |
    Und ich bin als «<rolle>» im Mandanten «<mandant>» angemeldet
    Wenn ich im Menü «Eingangskorb» wähle
    Dann zeigt der Eingangskorb 1 Eintrag
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Angenommen die Chat-Schnittstelle ist eine Attrappe
    Wenn ich die Suche über das Menü öffne
    Und ich nach «Seedorf» suche
    Dann sehe ich genau die Treffer «Rechnung Vereinsfest Seedorf»
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Wenn ich den Treffer «Rechnung Vereinsfest Seedorf» öffne
    Dann sehe ich die Dokumentansicht von «Rechnung Vereinsfest Seedorf»
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Wenn ich im Menü «Chat» wähle
    Dann sehe ich die leere Chat-Aufforderung
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund

    Beispiele:
      | rolle            | mandant |
      | inhaber          | urinet  |
      | mitarbeiter      | urinet  |
      | treuhaender      | urinet  |
      | geschaeftsstelle | vhf-gsk |

  Szenariogrundriss: Einstellungen sind für <rolle> nicht zugänglich
    Angenommen Keycloak kennt mich als «<rolle>» im Mandanten «<mandant>»
    Wenn ich die Seite «/verwaltung/einstellungen» öffne
    Und ich mich anmelde
    Dann bin ich auf der Seite «/nicht-gefunden»
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund

    Beispiele:
      | rolle            | mandant |
      | mitarbeiter      | urinet  |
      | treuhaender      | urinet  |
      | geschaeftsstelle | vhf-gsk |

# language: de
@spec-16 @browser @attrappe
Funktionalität: Zugangseinstellung in der Verwaltung
  Die Inhaberoberfläche bestätigt die globalen Folgen, und die Namensnennung ist in Hilfe und Impressum auffindbar.

  @req-2.5
  Szenariogrundriss: DB-IP und Lizenz sind in der Hilfe und im Impressum genannt
    Angenommen die Zugangseinstellung liefert synthetische Daten
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/verwaltung/einstellungen/zugang» öffne
    Und ich mich anmelde
    Dann ist die Zugangsseite ohne Überlauf oder axe-Befund
    Dann nennt Impressum und Hilfe DB-IP und CC BY 4.0

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-2.5
  Szenariogrundriss: Die Namensnennung ist für alle Rollen sichtbar
    Angenommen Keycloak kennt mich als «<rolle>» im Mandanten «<mandant>»
    Wenn ich die Seite «/» öffne
    Und ich mich anmelde
    Dann nennt Impressum und Hilfe DB-IP und CC BY 4.0

    Beispiele:
      | rolle            | mandant |
      | mitarbeiter      | urinet  |
      | treuhaender      | urinet  |
      | geschaeftsstelle | urinet  |
      | geschaeftsstelle | vhf-gsk |

  @req-6.6
  Szenariogrundriss: Vor dem Einschalten werden Folgen und Webseiten-Ausnahme bestätigt
    Angenommen die Zugangseinstellung liefert synthetische Daten
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/verwaltung/einstellungen/zugang» öffne
    Und ich mich anmelde
    Und ich die Zugangsbeschränkung mit der Tastatur einschalte
    Und ich die Änderungen mit der Tastatur speichern möchte
    Dann nennt die Zugangsbestätigung die Folgen und Webseiten-Ausnahme

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  Szenariogrundriss: Laden und Fehler der Zugangseinstellung sind zugänglich
    Angenommen die Zugangseinstellung lädt verzögert und schlägt fehl
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/verwaltung/einstellungen/zugang» öffne
    Und ich mich anmelde
    Dann sind Laden, Fehler und Wiederholen zugänglich

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |

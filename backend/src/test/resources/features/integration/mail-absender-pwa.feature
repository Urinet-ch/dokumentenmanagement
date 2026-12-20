# language: de
@spec-02 @browser @attrappe @mail-absender-pwa
Funktionalität: Absenderliste in den Einstellungen

  @teilnachweis-16.6 @teilnachweis-16.8
  Szenariogrundriss: Inhaber pflegt Absender bei unterschiedlichen Bildschirmgrössen
    Angenommen die Einstellungen liefern synthetische Daten
    Und der E-Mail-Eingang liefert synthetische Daten
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/verwaltung/einstellungen» öffne
    Und ich mich anmelde
    Und ich auf «E-Mail-Eingang» klicke
    Dann ist die Absenderliste bedienbar und ohne Überlauf oder axe-Befund

    Beispiele:
      | breite | schema |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @teilnachweis-16.6 @teilnachweis-16.8
  Szenario: Geschäftsstelle sieht die Absenderliste nicht
    Angenommen der E-Mail-Eingang liefert synthetische Daten
    Und Keycloak kennt mich als «geschaeftsstelle» im Mandanten «vhf-gsk»
    Wenn ich die Seite «/verwaltung/einstellungen» öffne
    Und ich mich anmelde
    Dann ist die Absenderliste für die Geschäftsstelle nicht erreichbar

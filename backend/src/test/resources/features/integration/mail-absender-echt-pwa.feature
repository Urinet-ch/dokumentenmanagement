# language: de
@spec-02 @browser @mail-absender-echt-pwa
Funktionalität: Berechtigung für die Absenderliste im Browser

  @teilnachweis-16.6 @teilnachweis-16.8
  Szenario: Geschäftsstelle erhält bei einer Absenderanfrage 403
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und Keycloak kennt mich als «geschaeftsstelle» im Mandanten «vhf-gsk»
    Wenn ich die Seite «/verwaltung/einstellungen» öffne
    Und ich mich anmelde
    Dann ist die Absenderliste für die Geschäftsstelle nicht erreichbar und das Archiv lehnt ihre Anfrage ab

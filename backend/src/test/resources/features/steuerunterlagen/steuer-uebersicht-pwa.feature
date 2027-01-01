# language: de
@spec-11 @browser @attrappe @steuer-pwa @infra-steuermappe-testsetup
Funktionalität: Steuerübersicht in der PWA
  Die Browserprobe verwendet synthetische Antworten; Rechte, Summen und Historie prüft das Backend.

  @teilnachweis-4.1 @teilnachweis-4.2 @responsive
  Szenariogrundriss: Übersicht mit Quellen auf verschiedenen Bildschirmen (<breite> px, <schema>)
    Angenommen das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und die Steuerübersicht enthält zwei synthetische Werte
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Steuerübersicht» wähle
    Dann zeigt die Steuerübersicht beide Werte, Summen und Quellen
    Und ist die Steuerübersicht ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @teilnachweis-3.7
  Szenario: Eine gemeinsame Änderung übermittelt beide Versionen und zeigt einen Konflikt
    Angenommen die Steuerübersicht enthält zwei synthetische Werte
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Steuerübersicht» wähle
    Und ich beide Steuerwerte gemeinsam ändere
    Dann übermittelt die PWA beide Versionen und zeigt den Versionskonflikt

  @teilnachweis-5.5 @teilnachweis-6.5
  Szenario: Der Mail-Link öffnet den Status und den Download der Mappe nach Anmeldung
    Angenommen die Steuerübersicht enthält zwei synthetische Werte
    Und eine fertige synthetische Steuermappe ist verfügbar
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Und ich öffne die Seite «/steuer?mappe=288f8fb7-43dd-45d5-a040-9a9d8b8b8506» vor der Anmeldung
    Wenn ich mich anmelde
    Dann zeigt der Mappenlink Status und authentifizierten Download

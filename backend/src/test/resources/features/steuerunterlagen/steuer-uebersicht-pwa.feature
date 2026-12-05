# language: de
@spec-11 @browser @attrappe @steuer-pwa
Funktionalität: Steuerübersicht in der PWA
  Die Browserprobe verwendet synthetische Antworten; Rechte, Summen und Historie prüft das Backend.

  @teilnachweis-4.1 @teilnachweis-4.2
  Szenariogrundriss: Übersicht mit Quellen auf verschiedenen Bildschirmen (<breite> px, <schema>)
    Angenommen das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und die Steuerübersicht enthält zwei synthetische Werte
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Steuerübersicht» wähle
    Dann zeigt die Steuerübersicht beide Werte, Summen und Quellen
    Und ist die Steuerübersicht ohne Überlauf und axe-Befund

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

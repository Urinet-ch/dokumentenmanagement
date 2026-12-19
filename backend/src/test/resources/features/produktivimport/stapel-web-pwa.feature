# language: de
# Stapel-Seite im Browser mit synthetischer API-Antwort; REST-Rechte und Datenisolation belegt stapel-web.feature.
@spec-09 @browser @attrappe
Funktionalität: Stapel in der Web-App

  @req-5.7
  Szenariogrundriss: Die Stapel-Seite ist barrierefrei und ohne Überlauf (<breite> px, <schema>)
    Angenommen das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und die Stapel-Schnittstelle ist eine Attrappe
    Und ich bin als «treuhaender» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Stapel» wähle
    Dann zeigt die Stapel-Seite den leeren Zustand
    Und ist die Seite «Stapel» ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

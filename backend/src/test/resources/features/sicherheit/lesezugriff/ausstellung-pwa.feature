# language: de
@spec-15 @browser
Funktionalität: Lese-Tokens in der PWA ausstellen

  @req-2.7
  Szenariogrundriss: Inhaber bestätigt den Umfang vor der Ausstellung
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und ich im Menü «API-Tokens» wähle
    Wenn ich ein Lese-Token mit der Tastatur zur Ausstellung vorbereite
    Dann ist die Ausstellung bis zur ausdrücklichen Bestätigung gesperrt
    Wenn ich den Umfang des Lese-Tokens mit der Tastatur bestätige und es ausstelle
    Dann bleibt das Geheimnis nach zweimal Enter angezeigt und ist vollständig kopierbar ohne Überlauf oder axe-Befund
    Dann wird das Lese-Token nur einmal angezeigt und anschliessend widerrufen

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |

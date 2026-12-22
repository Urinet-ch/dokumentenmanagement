# language: de
@spec-15 @browser
Funktionalität: Lese-Tokens in der PWA ausstellen

  @req-2.7
  Szenario: Inhaber bestätigt den Umfang vor der Ausstellung
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und ein Bildschirm mit 375 Pixel Breite
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und ich im Menü «API-Tokens» wähle
    Wenn ich ein Lese-Token zur Ausstellung vorbereite
    Dann ist die Ausstellung bis zur ausdrücklichen Bestätigung gesperrt
    Wenn ich den Umfang des Lese-Tokens bestätige und es ausstelle
    Dann wird das Lese-Token nur einmal angezeigt und anschliessend widerrufen

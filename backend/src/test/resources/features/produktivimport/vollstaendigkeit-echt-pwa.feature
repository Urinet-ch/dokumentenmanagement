# language: de
@spec-09 @browser @vollstaendigkeit-echt
Funktionalität: Vollständigkeitsbericht in der PWA und im echten Jahresexport

  @req-12.5
  Szenario: Die Berichtsseite und beide Exportdateien verwenden das echte Archiv
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Vollständigkeit» wähle
    Dann zeigt die Berichtsseite das Geschäftsjahr 2003 aus dem Archiv
    Und der echte Jahresexport 2003 enthält JSON und PDF des Vollständigkeitsberichts

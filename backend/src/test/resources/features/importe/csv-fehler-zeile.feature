# language: de
@spec-01
Funktionalität: Zeilennummern bei CSV-Formatfehlern
  @req-13.1
  Szenario: Parserfehler nennt die physische Dateizeile ohne CSV-Inhalt auszugeben
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und der CSV-Import schneidet das Log mit
    Wenn «inhaber-urinet» diese Kontakt-CSV hochlädt:
      """
      Name;Notiz;PLZ
      Vorhanden;"erste Zeile
      zweite Zeile";6000
      "GEHEIM"x;Alarm;6460
      """
    Dann lehnt der CSV-Import mit Status 422 und Fehlercode «CSV_UNGUELTIG» ab
    Und nennt die Meldung «Dateizeile 4»
    Und enthält die Antwort den CSV-Wert «GEHEIM» nicht
    Und enthält das Log keinen der Werte «GEHEIM» und «Alarm»

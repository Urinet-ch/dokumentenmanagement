# language: de
@spec-15 @lese-stream-zeitlimit
Funktionalität: Gesamtdauer eines Lese-Token-Streams nach Widerruf und Ablauf
  Das Testprofil verkürzt das Gesamtlaufzeitlimit auf acht Sekunden; der Leerlauf bleibt länger.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und für «urinet» gibt es das Lese-Token «mac»
    Und im Mandanten «urinet» liegen für das Lese-Token diese Dokumente:
      | name     | vertraulichkeit | bestaetigt | erfasser       | person | status     | dateien |
      | L_NORMAL | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa    |
    Und «L_NORMAL» hat eine Datei von 32 MB

  @req-2.3 @req-3.5 @req-7.2
  Szenario: Ein beim Widerruf laufender Stream endet spätestens mit dem Gesamtlaufzeitlimit
    Wenn das Lese-Token «mac» einen Stream für «L_NORMAL» öffnet und nur den Anfang liest
    Dann liefert der Stream des Lese-Tokens Status 200
    Und belegen die Lese-Tokens nach höchstens 1 Sekunden noch 1 Plätze für Streams
    Wenn das Lese-Token «mac» widerrufen wird
    Und das Lese-Token «mac» die Metadaten von «L_NORMAL» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Und belegen die Lese-Tokens nach höchstens 12 Sekunden noch 0 Plätze für Streams
    Und ist der erste Stream des Lese-Tokens unvollständig beendet
    Wenn der Benutzer «inhaber-urinet» die Datei von «L_NORMAL» als JSON verlangt
    Dann erhält der Benutzer die Download-Adresse als JSON

  @req-2.3 @req-3.5 @req-7.2
  Szenario: Ein beim Ablauf laufender Stream endet spätestens mit dem Gesamtlaufzeitlimit
    Wenn das Lese-Token «mac» einen Stream für «L_NORMAL» öffnet und nur den Anfang liest
    Dann liefert der Stream des Lese-Tokens Status 200
    Und belegen die Lese-Tokens nach höchstens 1 Sekunden noch 1 Plätze für Streams
    Wenn das Ablaufdatum des Lese-Tokens «mac» vorbei ist
    Und das Lese-Token «mac» die Metadaten von «L_NORMAL» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Und belegen die Lese-Tokens nach höchstens 12 Sekunden noch 0 Plätze für Streams
    Und ist der erste Stream des Lese-Tokens unvollständig beendet

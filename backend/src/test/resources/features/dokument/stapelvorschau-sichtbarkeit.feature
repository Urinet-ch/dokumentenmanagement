# language: de
@spec-01
Funktionalität: Sichtbarkeit unbestätigter Dokumente in der Stapelvorschau

  @req-2.21 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Treuhänder kann Vorschauseite eines unbestätigten Dokuments nicht abrufen
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des vhf-gsk Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite von «vhf-gsk» verweist auf ein unbestätigtes Dokument
    Und der Stand der Stapel-Zugriffsprotokolle von «vhf-gsk» ist gemerkt
    Wenn «treuhaender-vhf-gsk» die Vorschau des eigenen Stapels abruft
    Dann die Vorschau antwortet mit HTTP 404 ohne Protokolleintrag

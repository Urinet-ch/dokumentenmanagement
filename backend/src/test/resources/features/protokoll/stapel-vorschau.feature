# language: de
@spec-01
Funktionalität: Protokollierte Stapelvorschau

  @req-10.2
  Szenario: SR-B3-01: Seitenvorschau und Protokoll
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des urinet Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite verweist auf ein archiviertes Dokument
    Und der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «inhaber-urinet» die Vorschau des eigenen Stapels zweimal abruft
    Dann sind 2 Seitenvorschau-Einträge für «inhaber-urinet» vorhanden

  @req-10.2
  Szenario: SR-B3-01: Seitenvorschau ohne Proxy-Header
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des urinet Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite verweist auf ein archiviertes Dokument
    Und der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «inhaber-urinet» die Vorschau des eigenen Stapels ohne Proxy-Header abruft
    Dann antwortet die Vorschau mit HTTP 200 und Inhaltstyp «image/png»
    Und ist die Verbindungsadresse als Quell-IP der Seitenvorschau protokolliert

  @req-10.2
  Szenario: SR-B3-01: Seitenvorschau ohne Dokumentverweis
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des urinet Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite verweist auf ein archiviertes Dokument
    Und die Vorschauseite hat keinen Dokumentverweis
    Und der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «inhaber-urinet» die Vorschau des eigenen Stapels abruft
    Dann antwortet die Vorschau mit HTTP 200 und Inhaltstyp «image/png»
    Und ist eine Seitenvorschau ohne Dokumentverweis protokolliert

  @req-10.8
  Szenario: SR-B3-01: Transaktion der Seitenvorschau
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des urinet Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite verweist auf ein archiviertes Dokument
    Und der Stand des Zugriffsprotokolls von «urinet» ist gemerkt
    Und der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Und im Schema von «urinet» scheitert jeder neue Eintrag ins Zugriffsprotokoll beim Festschreiben
    Wenn «inhaber-urinet» die Vorschau des eigenen Stapels abruft
    Dann antwortet die Vorschau mit HTTP 500 ohne Bild
    Und das Zugriffsprotokoll von «urinet» hat keinen neuen Eintrag

# language: de
@spec-01
Funktionalität: Protokollierte Stapelvorschau

  @req-10.2
  Szenario: SR-B3-01: Eine Anzeige wird genau einmal mit Rolle, Dokument und Zeitpunkt protokolliert
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des urinet Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite verweist auf ein archiviertes Dokument
    Und der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «inhaber-urinet» die Vorschau des eigenen Stapels mit Cache-Anfrage abruft
    Dann ist genau ein Seitenvorschau-Eintrag für «inhaber-urinet» vorhanden

  @req-10.8
  Szenario: SR-B3-01: Ohne Protokolleintrag wird kein Vorschaubild ausgegeben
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

# language: de
@spec-09
Funktionalität: Jahresfreigabe der Stapelvorschau

  @req-15.1 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: SR-B3-01: Treuhänder sieht die Vorschau mit aktiver Jahresfreigabe
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und urinet ist für die Stapelprüfung als Privatmandant konfiguriert
    Und das Original des urinet Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite verweist auf ein archiviertes Dokument
    Und die Vorschauseite ist für ein synthetisches Steuerjahr markiert
    Und eine synthetische Jahresfreigabe für den Treuhänder der Vorschau ist aktiv
    Und der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» die Vorschau des eigenen Stapels abruft
    Dann sind 1 Seitenvorschau-Einträge für «treuhaender-urinet» vorhanden

  @req-15.1 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: SR-B3-01: Treuhänder ohne Jahresfreigabe erhält 404 ohne Protokolleintrag
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und urinet ist für die Stapelprüfung als Privatmandant konfiguriert
    Und das Original des urinet Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite verweist auf ein archiviertes Dokument
    Und die Vorschauseite ist für ein synthetisches Steuerjahr markiert
    Und der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» die Vorschau des eigenen Stapels abruft
    Dann die Vorschau antwortet mit HTTP 404 ohne Protokolleintrag

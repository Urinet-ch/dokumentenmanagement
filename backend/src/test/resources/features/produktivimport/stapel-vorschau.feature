# language: de
@spec-09
Funktionalität: Jahresfreigabe der Stapelvorschau

  @req-15.1 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Treuhänder sieht keine Seiten unbestätigter Dokumente im Firmenmandanten
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des vhf-gsk Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite von «vhf-gsk» verweist auf ein unbestätigtes Dokument
    Und der Stand der Stapel-Zugriffsprotokolle von «vhf-gsk» ist gemerkt
    Wenn «treuhaender-vhf-gsk» die Vorschau des eigenen Stapels abruft
    Dann die Vorschau antwortet mit HTTP 404 ohne Protokolleintrag

  @req-15.1 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Treuhänder sieht die Seite eines bestätigten Dokuments im Firmenmandanten
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des vhf-gsk Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite von «vhf-gsk» verweist auf ein bestätigtes Dokument
    Und der Stand der Stapel-Zugriffsprotokolle von «vhf-gsk» ist gemerkt
    Wenn «treuhaender-vhf-gsk» die Vorschau des eigenen Stapels abruft
    Dann sind 1 Seitenvorschau-Einträge für «treuhaender-vhf-gsk» vorhanden

  @req-15.1 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Geschäftsstelle sieht die Seite eines unbestätigten Dokuments im Firmenmandanten
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des vhf-gsk Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite von «vhf-gsk» verweist auf ein unbestätigtes Dokument
    Und der Stand der Stapel-Zugriffsprotokolle von «vhf-gsk» ist gemerkt
    Wenn «geschaeftsstelle-vhf-gsk» die Vorschau des eigenen Stapels abruft
    Dann sind 1 Seitenvorschau-Einträge für «geschaeftsstelle-vhf-gsk» vorhanden

  @req-15.1 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Inhaber sieht die Seite eines unbestätigten Dokuments im Firmenmandanten
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des vhf-gsk Stapels ist für die Vorschau hinterlegt
    Und die Vorschauseite von «vhf-gsk» verweist auf ein unbestätigtes Dokument
    Und der Stand der Stapel-Zugriffsprotokolle von «vhf-gsk» ist gemerkt
    Wenn «inhaber-vhf-gsk» die Vorschau des eigenen Stapels abruft
    Dann sind 1 Seitenvorschau-Einträge für «inhaber-vhf-gsk» vorhanden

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

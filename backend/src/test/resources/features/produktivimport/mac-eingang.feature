# language: de
@spec-09 @mac-eingang @infra-mac-eingang-testsetup @infra-mac-eingang-testaufraeumen
Funktionalität: Dateien über den Mac-Eingangsordner importieren
  Der LaunchAgent und alle Dateien in diesen Szenarien sind synthetisch und temporär.

  @req-8.1 @infra-mandant-bericht-planung-testaufraeumen
  Szenario: Einrichtung schreibt den LaunchAgent für den Anmeldebeginn
    Wenn der Mac-Eingang eingerichtet wird
    Dann startet der LaunchAgent beim Anmelden und bleibt aktiv
    Und meldet der Mac-Eingang den Status «eingerichtet»

  @req-8.2 @req-8.3 @req-8.6 @req-8.7
  Szenario: Eine stabile Datei wird mit Quelle übertragen und unverändert verschoben
    Angenommen der Unterordner «Rechnungen» ist der Quelle «rechnungen» zugeordnet
    Und eine synthetische PDF-Datei «Beleg.pdf» liegt im Unterordner «Rechnungen»
    Wenn das Archiv den Upload als neu annimmt
    Und der Mac-Eingang die stabile Datei überträgt
    Dann liegt die Datei unter «hochgeladen/2026-11/Beleg.pdf»
    Und enthält der Upload den Hinweis «Mac-Eingang; Ordner: Rechnungen» und die Quelle «rechnungen»
    Und wird der Dateiname nur als Multipart-Dateiname gesendet
    Und enthält weder die Protokollausgabe noch der LaunchAgent das Token

  @req-8.4
  Szenario: Eine vom Archiv abgelehnte Datei wird mit Grund verschoben
    Angenommen der Unterordner «Rechnungen» ist der Quelle «rechnungen» zugeordnet
    Und eine synthetische PDF-Datei «Ungueltig.pdf» liegt im Unterordner «Rechnungen»
    Wenn das Archiv den Upload mit HTTP 422 ablehnt
    Und der Mac-Eingang die stabile Datei überträgt
    Dann liegt die Datei unter «Rechnungen/fehler/Ungueltig.pdf»
    Und steht der Ablehnungscode und die Meldung in der Grunddatei

  @req-8.5
  Szenario: Bei einer zu langen HTTP-429-Wartezeit bleibt die Datei liegen und wird später erneut übertragen
    Angenommen der Unterordner «Rechnungen» ist der Quelle «rechnungen» zugeordnet
    Und eine synthetische PDF-Datei «Spaeter.pdf» liegt im Unterordner «Rechnungen»
    Wenn das Archiv mit HTTP 429 antwortet
    Und der Mac-Eingang die stabile Datei überträgt
    Dann bleibt die Originaldatei mit ihrem Inhalt im Eingangsordner
    Wenn das Archiv wieder verfügbar ist
    Und der Mac-Eingang später erneut scannt
    Dann liegt die Datei unter «hochgeladen/2026-11/Spaeter.pdf»

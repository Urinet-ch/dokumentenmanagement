# language: de
@spec-11 @infra-steuermappe-testsetup
Funktionalität: Schutz des Tabellenexports vor Formeln

  @steuer-export @req-5.3 @infra-steuer-export-testaufraeumen
  Szenario: Partnertexte werden in beiden Tabellenformaten als Daten ausgegeben
    Angenommen eine Steuerexportzeile mit einem formelartigen Partnertext "=1+1"
    Wenn ich diese Zeile als CSV und XLSX ausgebe
    Dann enthalten beide Tabellen den neutralisierten Partnertext und den präzisen Betrag

  @steuer-export @req-5.4 @infra-steuer-export-testaufraeumen
  Szenario: Ein Tabellenexport wird ohne Beleginhalt protokolliert
    Angenommen ein synthetischer Steuerexport für den angemeldeten Inhaber ist vorbereitet
    Wenn der Inhaber den Steuerexport als CSV herunterlädt
    Dann hält das Zugriffsprotokoll Benutzer, Zeitpunkt, Jahr und Ergebnis ohne Beleginhalt fest

  @steuer-export @req-5.1 @req-5.5 @infra-steuer-export-testaufraeumen
  Szenario: CSV wird direkt mit einem neutralen Dateinamen gestreamt
    Angenommen ein synthetischer Steuerexport für den angemeldeten Inhaber ist vorbereitet
    Wenn der Inhaber den Steuerexport als CSV herunterlädt
    Dann enthält der Download nur den Tabelleninhalt und keinen gespeicherten Exportlink
    Und der Dateiname enthält weder Partner- noch Personendaten

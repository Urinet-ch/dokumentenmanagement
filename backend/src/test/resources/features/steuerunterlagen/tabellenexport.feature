# language: de
@spec-11
Funktionalität: Schutz des Tabellenexports vor Formeln

  @req-5.3
  Szenario: Partnertexte werden in beiden Tabellenformaten als Daten ausgegeben
    Angenommen eine Steuerexportzeile mit einem formelartigen Partnertext "=1+1"
    Wenn ich diese Zeile als CSV und XLSX ausgebe
    Dann enthalten beide Tabellen den neutralisierten Partnertext und den präzisen Betrag

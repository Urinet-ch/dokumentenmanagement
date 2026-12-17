# language: de
@spec-14
Funktionalität: Rechnungsnummer anhand der QRR prüfen (Aufgabe 48.1)
  Der Abgleich verwendet nur gültige QRR eines eigenen Belegs und ersetzt nie die vorgeschlagene Rechnungsnummer.
  Belegnummern und Inhalte sind synthetisch; das Sprachmodell ist ein WireMock.

  Hintergrund:
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit

  @req-8.1
  Szenario: Eine passende QRR bestätigt die vorgeschlagene Rechnungsnummer
    Angenommen ein eigener Rechnungsbeleg nur mit QRR «2026-003»
    Und das Sprachmodell schlägt «AUSGANGSRECHNUNG» mit Belegnummer «2026-003» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann die Belegnummer bleibt «2026-003» und wird nicht ersetzt
    Und die Sicherheit von «belegnummer» ist 1

  @req-8.1
  Szenario: Eine QRR im Widerspruch zu S1 senkt die Sicherheit und ersetzt die Nummer nicht
    Angenommen ein eigener Rechnungsbeleg mit QRR «2026-003» und S1-Nummer «2026-004»
    Und das Sprachmodell schlägt «AUSGANGSRECHNUNG» mit Belegnummer «2026-004» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann die Belegnummer bleibt «2026-004» und wird nicht ersetzt
    Und die Sicherheit von «belegnummer» ist höchstens 0.7

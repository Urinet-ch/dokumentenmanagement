# language: de
@spec-14 @browser @attrappe
Funktionalität: Herkunft und Hinweise aus QR-Codes im Eingangskorb
  Der Eingangskorb zeigt die Quelle übernommener Werte und verständliche Hinweise zu ungültigen Codes.
  Alle Beispielwerte sind synthetisch.

  @req-6.1 @req-6.2
  Szenario: QR-Herkunft und Prüfgrund sind als Text sichtbar
    Angenommen der Eingangskorb enthält:
      | titel            | art                 | datum      | belegnummer | betrag | qrReferenz          |
      | QR-Rechnung      | LIEFERANTENRECHNUNG | 2026-11-02 | R-77        | 12.50  | 2100000000000000123 |
      | QR-Code prüfen   | LIEFERANTENRECHNUNG |            |             |        |                     |
      | Weitere Herkunft| LIEFERANTENRECHNUNG | 2026-11-03 | R-78        | 10.00  |                     |
    Und der Vorschlag «QR-Rechnung» hat QR-Herkunftsfelder:
      | feld       | herkunft |
      | datum      | QR_S1    |
      | belegnummer| QR_S1    |
      | betrag     | QR       |
      | qrReferenz | QR_S1    |
    Und der Vorschlag «QR-Code prüfen» enthält einen ungültigen QR-Code «QR_REFERENZ»
    Und der Vorschlag «Weitere Herkunft» hat QR-Herkunftsfelder:
      | feld  | herkunft           |
      | datum | LOKAL_VORBEREITET  |
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Eingangskorb die QR-Herkunft und den QR-Prüfhinweis

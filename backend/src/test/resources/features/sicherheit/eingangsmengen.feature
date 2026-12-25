# language: de
@spec-13
Funktionalität: Eingangsmengen

  @req-7.4
  Szenario: Zugelassene Mail wird trotz begrenzter Quarantänemenge verarbeitet
    Angenommen ein synthetisches Postfach enthält 11 nicht zugelassene Nachrichten und danach eine zugelassene
    Wenn der IMAP-Abruf zugelassene Nachrichten bevorzugt und Quarantäne separat begrenzt
    Dann wird die zugelassene Nachricht zuerst verarbeitet und freie Zugelassenen-Plätze werden der Quarantäne zugerechnet

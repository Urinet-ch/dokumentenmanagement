# language: de
@spec-15
Funktionalität: Feldbeschränkte Kontaktabfrage mit Lese-Token
  Der Scope «lesen» darf nur die aktiven Kontakte des Token-Mandanten über «?suche=» finden. Die Antwort enthält
  ausschliesslich die sechs freigegebenen Felder; die Suchanfrage folgt denselben Grenzen, dem Tailnet-Zugangsweg und
  dem synchronen Protokoll wie die übrigen Lese-Endpunkte.

  Hintergrund:
    Angenommen in den Mandanten «urinet» und «vhf-gsk» gibt es keine Kontakte
    Und im Mandanten «urinet» gibt es die Kontakte:
      | typ          | name                  | email                                | uid                    | iban                        | ort    | kategorie |
      | ORGANISATION | Lese-Partner Probe AG | kontakt-lese-private@example.invalid | CHE-123.456.789 MWST   | CH93 0076 2011 6238 5295 7 | Altdorf | Lieferant |
      | ORGANISATION | Ruhender Partner AG   | ruhend@example.invalid               |                        |                             | Bürglen | Kunde     |
    Und im Mandanten «vhf-gsk» gibt es die Kontakte:
      | typ          | name                  | email                               | uid                  | iban |
      | ORGANISATION | Fremder Partner AG    | fremd@example.invalid               | CHE-987.654.321 MWST |      |
    Und der Kontakt «Ruhender Partner AG» im Mandanten «urinet» ist inaktiv
    Und für «urinet» gibt es das Lese-Token «mac»

  @req-12.1 @req-12.3 @req-12.4
  Szenario: Das Lese-Token erhält nur aktive Kontakte und freigegebene Felder des eigenen Mandanten
    Wenn das Lese-Token «mac» die Kontakte mit Suche «Partner» sucht
    Dann findet die Kontaktabfrage genau «Lese-Partner Probe AG»
    Und enthält jeder Kontakt nur die freigegebenen Felder
    Und enthält die Kontaktantwort weder E-Mail noch IBAN noch Adresse
    Und steht für das Lese-Token «mac» in «urinet» genau eine Kontaktsuche im Protokoll

  @req-12.1 @req-12.2
  Szenario: Die Kontaktabfrage verlangt genau einen gültigen Suchtext
    Wenn das Lese-Token «mac» die Kontakte ohne Suchtext liest
    Dann antwortet die Kontaktabfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn das Lese-Token «mac» die Kontakte mit Suche «Partner» und Zusatzparameter q «Partner» sucht
    Dann antwortet die Kontaktabfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»

  @req-12.1
  Szenario: Ein angemeldeter Benutzer mit Recht A6 nutzt dieselbe feldbeschränkte Abfrage
    Wenn «inhaber-urinet» die Kontakte mit Suche «Partner» sucht
    Dann findet die Kontaktabfrage genau «Lese-Partner Probe AG»
    Und enthält jeder Kontakt nur die freigegebenen Felder
    Und enthält die Kontaktantwort weder E-Mail noch IBAN noch Adresse

  @req-12.1
  Szenario: Die Geschäftsstelle sucht Kontakte ihres eigenen Mandanten
    Wenn «geschaeftsstelle-vhf-gsk» die Kontakte mit Suche «Partner» sucht
    Dann findet die Kontaktabfrage genau «Fremder Partner AG»
    Und enthält jeder Kontakt nur die freigegebenen Felder

  @req-12.1
  Szenario: Ein Benutzer ohne Recht A6 erreicht die Kontaktabfrage nicht
    Wenn «mitarbeiter-urinet» die Kontakte mit Suche «Partner» sucht
    Dann antwortet die Kontaktabfrage mit Status 403 und Fehlercode «NICHT_ERLAUBT»

  @req-12.2 @req-8.1
  Szenario: Das Lese-Token erreicht die Kontaktabfrage nur über den Tailnet-Zugangsweg
    Wenn das Lese-Token «mac» den Pfad «/api/v1/kontakte?suche=Partner» ohne Zugangsweg liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»

  @req-12.2 @req-7.1
  Szenario: Die Kontaktabfrage unterliegt den Lese-Token-Suchgrenzen
    Wenn das Lese-Token «mac» die Kontakte sucht, bis eine Anfrage abgelehnt wird
    Dann wurde die erste Anfrage des Lese-Tokens zwischen der 7. und der 41. abgelehnt
    Und ist die Ablehnung 429 «ZU_VIELE_ANFRAGEN» mit «Retry-After» und dem Grund «SUCHE», ohne das Token zu nennen
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» so viele Einträge «SUCHEN» wie angenommene Suchen

  @req-12.1
  Szenario: Die feldbeschränkte Kontaktabfrage liefert höchstens 25 Treffer
    Angenommen im Mandanten «urinet» gibt es 30 aktive Kontakte mit «Treffergrenze»
    Wenn das Lese-Token «mac» die Kontakte mit Suche «Treffergrenze» sucht
    Dann ist die Kontaktabfrage auf höchstens 25 Treffer begrenzt

# language: de
@spec-14
Funktionalität: Ungültiger Swiss QR Code im KI-Vorschlag (Aufgabe 47.3)
  Ein Code, der die Prüfungen der Spec 14 nicht besteht, kommt nicht in den Prompt, bestimmt weder Konto noch Art
  und macht den Vorschlag unsicher. Alle Belege, Kennungen und Antworten sind synthetisch; das Sprachmodell ist ein
  WireMock.

  Hintergrund:
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit

  @req-1.2 @req-1.6
  Szenario: Ein gültiger Code bleibt unverändert im Prompt und im Vorschlag
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und einem Swiss QR Code über CHF 250.50
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «F-77» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann der Aufruf enthält die IBAN «CH4431999123000889012» aus dem Swiss QR Code
    Und der Aufruf enthält den vollständigen Inhalt des Swiss QR Codes
    Und der Vorschlag hat Betrag 250.50, Währung «CHF», IBAN «CH4431999123000889012» und Partner «Lieferant GmbH»
    Und die Sicherheit von «betrag» ist 1

  @req-1.4
  Szenario: Adresstyp K allein macht einen Zahlteil nicht ungültig
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und einem Swiss QR Code über CHF 250.50 mit Adresstyp K
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «F-77» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann der Aufruf enthält die IBAN «CH4431999123000889012» aus dem Swiss QR Code
    Und der Aufruf enthält den vollständigen Inhalt des Swiss QR Codes
    Und der Vorschlag hat Betrag 250.50, Währung «CHF», IBAN «CH4431999123000889012» und Partner «Lieferant GmbH»
    Und die Sicherheit von «betrag» ist 1

  @req-1.3 @req-1.6
  Szenario: Eine ungültige Prüfziffer der Referenz hält den Code aus dem Prompt und macht den Vorschlag unsicher
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und einem Swiss QR Code über CHF 250.50 mit falscher Prüfziffer der Referenz
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «F-77» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann der Aufruf nennt keinen Swiss QR Code und enthält die IBAN «CH4431999123000889012» nicht
    Und der Vorschlag hat keine IBAN und der Swiss QR Code ist als ungültig vermerkt
    Und die Sicherheit von «art» ist 0

  @req-1.3 @req-1.6
  Szenario: Eine IBAN mit falscher Prüfziffer wird weder Partner-IBAN noch Konto des Ausstellers
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und einem Swiss QR Code über CHF 80.00 mit falscher Prüfziffer der IBAN
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «F-78» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann der Aufruf nennt keinen Swiss QR Code und enthält die IBAN «CH4531999123000889012» nicht
    Und der Vorschlag hat keine IBAN und der Swiss QR Code ist als ungültig vermerkt

  @req-1.7
  Szenario: Ein Lieferantenbeleg mit ungültigem Code ohne IBAN und Fälligkeit bleibt Lieferantenbeleg
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und einem Swiss QR Code über CHF 80.00 mit falscher Prüfziffer der Referenz
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «F-79» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»

  @req-2.2 @req-2.7 @req-2.8 @req-3.2
  Szenario: Ein fremder Beleg im eigenen Nummernmuster übernimmt die Rechnungsinformationen
    Angenommen ein synthetischer Kontakt ist über seine UID bekannt
    Und ein Beleg als gescanntes PDF mit synthetischen Rechnungsinformationen S1
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «ALT» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»
    Und der Vorschlag übernimmt Nummer, Datum, UID und Fälligkeit aus S1
    Und der synthetische Kontakt ist über seine UID verknüpft
    Und der Zahlungspflichtige ist nicht der Partner

  @req-3.1 @req-3.3
  Szenario: Ein eigener Beleg übernimmt den Zahlungspflichtigen und gleicht ihn mit Kontakten ab
    Angenommen ein synthetischer Kunde ist als Kontakt erfasst
    Und ein eigener Beleg mit einem Zahlungspflichtigen im Swiss QR Code
    Und der Mandant ist als Kontakt mit seiner UID erfasst
    Und das Sprachmodell schlägt die UID des Mandanten als Partner vor
    Und der KI-Log wird mitgeschnitten
    Wenn der Worker die Aufträge bearbeitet
    Dann ist der Zahlungspflichtige als Partner vorgeschlagen und mit dem Kontakt verknüpft
    Und die Sicherheit von «partnerName» ist 1
    Und die Adresse des Zahlungspflichtigen steht weder im Vorschlag noch im Modellaufruf

  @req-4.2
  Szenario: Mehrere verschiedene Codes: Werte des ersten Codes, Betrag und Referenz zu prüfen
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und zwei verschiedenen Swiss QR Codes über CHF 250.50 und CHF 125.25
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «F-80» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann der Vorschlag nennt 2 Swiss QR Codes und hat Betrag 250.50
    Und die Sicherheit von «betrag» ist 0
    Und die Sicherheit von «qrReferenz» ist 0

  @req-5.1 @req-5.4
  Szenario: Zwei Belege mit gleichem Code und gleichem Belegdatum sind eine sichere Dublette
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit
    Wenn zwei Belege mit demselben Swiss QR Code über CHF 310.00 am 2026-05-04 und am 2026-05-04 verarbeitet werden
    Dann legt das Archiv für beide Belege eine sichere Dublette mit der Regel QR_KONTO_REFERENZ an
    Und bleiben beide Belege im Eingangskorb

  @req-5.5
  Szenario: Zwei Monatsrechnungen mit gleicher Referenz und gleichem Betrag sind keine Dublette
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit
    Wenn zwei Belege mit demselben Swiss QR Code über CHF 320.00 am 2026-05-04 und am 2026-06-04 verarbeitet werden
    Dann legt das Archiv für beide Belege keine Dublette mit der Regel QR_KONTO_REFERENZ an und beide lassen sich bestätigen

  @req-7.1
  Szenario: Logs und Kennzahlen enthalten keine QR-Belegdaten
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und einem Swiss QR Code über CHF 250.50
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «F-77» und Vertraulichkeit «INTERN» vor
    Und der KI-Log wird mitgeschnitten
    Wenn der Worker die Aufträge bearbeitet
    Dann enthalten Logs und Kennzahlen keine QR-Belegdaten

  @req-7.2
  Szenariogrundriss: Ein erneuter QR-Auftrag verändert keinen bestehenden Stand
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und einem Swiss QR Code über CHF 250.50
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «F-77» und Vertraulichkeit «INTERN» vor
    Und der QR-Vorschlag ist bereits erstellt und das Dokument ist <zustand>
    Wenn ein weiterer QR-Vorschlagsauftrag für denselben Beleg läuft
    Dann bleiben Dokument und Vorschlag unverändert und der Code setzt keinen Zahlstatus

    Beispiele:
      | zustand       |
      | bestätigt     |
      | unbestätigt   |

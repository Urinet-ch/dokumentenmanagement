# language: de
@spec-09
Funktionalität: Jahreszuordnung nach Belegdatum
  Das Geschäftsjahr folgt dem Belegdatum. Das Steuerjahr wird daraus vorbelegt und bleibt änderbar.
  Ohne Belegdatum gilt der Eingang in Zürich.
  Alle Dokumente sind synthetisch.

  Hintergrund:
    Angenommen die Archivierung ist bereit

  @req-16.8 @infra-export-privat-jahreszuordnung
  Szenario: Ein konfigurierter privater Mandant ordnet Bestätigung und Änderung nach dem Belegdatum zu
    Angenommen der Betreiber die Mandanten «urinet» und «steuer-privat» anlegt
    Und im Mandanten «steuer-privat» liegt das Dokument «PRIVAT-SPAET» im Status «EINGANGSKORB», erfasst von «inhaber-steuer-privat»
    Und das Dokument «PRIVAT-SPAET» ging am "2027-01-05T00:30:00Z" ein
    Und die Eingangsdateien von «PRIVAT-SPAET» liegen im Eingangsjahr 2027
    Wenn «inhaber-steuer-privat» das Dokument «PRIVAT-SPAET» so bestätigt:
      | art            | STEUERTEST |
      | titel          | Probe privat 29-11 |
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2027       |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «PRIVAT-SPAET» diese Werte:
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2026       |
    Wenn der Worker die Archivierung ausführt
    Und «inhaber-steuer-privat» das Dokument «PRIVAT-SPAET» so ändert:
      | geschaeftsjahr | 2027                 |
      | grund          | Geschäftsjahr prüfen |
    Dann meldet das Archiv Status 200
    Und hat das Dokument «PRIVAT-SPAET» diese Werte:
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2026       |
    Und der Vollständigkeitsbericht von «inhaber-steuer-privat» für 2026 berücksichtigt den Märzbeleg
    Und im Mandanten «steuer-privat» gibt es keinen offenen Export
    Wenn «inhaber-steuer-privat» den Jahresexport 2026 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 202 und Status «OFFEN»
    Und der Worker die Aufträge abarbeitet
    Dann enthält der Jahresexport von «steuer-privat» den bestätigten Beleg «Probe privat 29-11»

  @req-16.8
  Szenario: Der Generator eines konfigurierten privaten Mandanten verwendet das Belegdatum
    Angenommen der Betreiber die Mandanten «urinet» und «steuer-privat» anlegt
    Und der Generator ist bereit
    Und der Generator von «steuer-privat» hat ein API-Token
    Wenn der Generator die PDF «GEN_PRIVAT» mit diesen Metadaten sendet:
      """
      { "art": "STEUERTEST", "titel": "Probe", "datum": "2026-12-17", "geschaeftsjahr": 2027 }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «GEN_PRIVAT»
    Und hat das Generator-Dokument «GEN_PRIVAT» diese Werte:
      | datum          | 2026-12-17 |
      | geschaeftsjahr | 2026       |

  @req-16.5 @req-16.8
  Szenario: Der Generator nimmt einen Beleg mit älterem Belegdatum an und ordnet ihn dessen Jahr zu
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Wenn der Generator die PDF «GEN_ALT_DATUM» mit diesen Metadaten sendet:
      """
      { "art": "QUITTUNG", "titel": "Probe", "datum": "2026-03-10",
        "finanz": {"richtung": "AUSGABE", "betrag": "12.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «GEN_ALT_DATUM»
    Und hat das Generator-Dokument «GEN_ALT_DATUM» diese Werte:
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2026       |

  @req-16.8
  Szenario: Ein Beleg mit Datum 2026 wird auch bei Eingang 2027 dem Geschäftsjahr 2026 zugeordnet
    Angenommen im Mandanten «urinet» liegt das Dokument «SPÄT» im Status «EINGANGSKORB», erfasst von «mitarbeiter-urinet»
    Und das Dokument «SPÄT» ging am "2027-01-05T00:30:00Z" ein
    Wenn «inhaber-urinet» das Dokument «SPÄT» so bestätigt:
      | art      | QUITTUNG   |
      | titel    | Probe      |
      | datum    | 2026-12-17 |
      | geschaeftsjahr | 2027 |
      | richtung | AUSGABE    |
      | betrag   | 12.00      |
      | waehrung | CHF        |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «SPÄT» diese Werte:
      | datum          | 2026-12-17 |
      | geschaeftsjahr | 2026       |

  @req-16.8
  Szenario: Eine manuell gesetzte Jahreszahl überschreibt das Belegdatum nicht
    Angenommen im Mandanten «urinet» liegt das Dokument «KORREKTUR» im Status «EINGANGSKORB», erfasst von «mitarbeiter-urinet»
    Wenn «inhaber-urinet» das Dokument «KORREKTUR» so bestätigt:
      | art      | QUITTUNG   |
      | titel    | Probe      |
      | datum    | 2026-03-10 |
      | geschaeftsjahr | 2027 |
      | richtung | AUSGABE    |
      | betrag   | 12.00      |
      | waehrung | CHF        |
    Und der Worker die Archivierung ausführt
    Und «inhaber-urinet» das Dokument «KORREKTUR» so ändert:
      | geschaeftsjahr | 2027                 |
      | grund           | Geschäftsjahr prüfen |
    Dann meldet das Archiv Status 200
    Und hat das Dokument «KORREKTUR» diese Werte:
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2026       |

  @req-16.8 @infra-export-mail-testaufraeumen
  Szenario: Ein Beleg von 2026 mit Eingang 2027 bleibt im Jahresexport 2026
    Angenommen im Mandanten «urinet» gibt es keinen offenen Export
    Und im Mandanten «urinet» liegen diese Belege:
      | name     | art      | datum      | jahr | status     | partner | belegnummer | richtung | betrag | vertraulichkeit | pdfa_fehlt | eingang              |
      | B_BELEG  | QUITTUNG | 2026-03-10 | 2026 | ARCHIVIERT |         |             | AUSGABE  | 12.00  | NORMAL          | nein       | 2027-01-05T00:30:00Z |
    Wenn «inhaber-urinet» den Jahresexport 2026 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 1 Belegen
    Und die Belegliste enthält das Dokument «B_BELEG»

  @req-16.8
  Szenario: Ein korrigiertes Geschäftsjahr verlängert bei einer anderen Änderung die Aufbewahrung
    Angenommen im Mandanten «urinet» liegt das Dokument «ALT» im Status «EINGANGSKORB», erfasst von «inhaber-urinet»
    Und «inhaber-urinet» das Dokument «ALT» so bestätigt:
      | art      | QUITTUNG   |
      | titel    | Probe      |
      | datum    | 2025-03-10 |
      | richtung | AUSGABE    |
      | betrag   | 12.00      |
      | waehrung | CHF        |
    Und der Worker die Archivierung ausführt
    Und die Sperren der Dateien von «ALT» sind gemerkt
    Und das Belegdatum von «ALT» ist nachträglich auf "2026-03-10" gesetzt
    Wenn «inhaber-urinet» das Dokument «ALT» so ändert:
      | titel | Probe korrigiert |
      | grund | Titel korrigiert |
    Dann meldet das Archiv Status 200
    Und hat das Dokument «ALT» diese Werte:
      | geschaeftsjahr | 2026       |
      | aufbewahren_bis | 2036-12-31 |
    Und sind die Sperren der Dateien von «ALT» verlängert

  @req-16.8
  Szenario: Ein vor dem Stichtag datierter Beleg wird nach dem Stichtag angenommen
    Angenommen im Mandanten «urinet» liegt das Dokument «NACH-STICHTAG» im Status «EINGANGSKORB», erfasst von «mitarbeiter-urinet»
    Und das Dokument «NACH-STICHTAG» ging am "2026-12-19T00:30:00Z" ein
    Wenn «inhaber-urinet» das Dokument «NACH-STICHTAG» so bestätigt:
      | art      | QUITTUNG   |
      | titel    | Probe      |
      | datum    | 2026-12-17 |
      | richtung | AUSGABE    |
      | betrag   | 12.00      |
      | waehrung | CHF        |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «NACH-STICHTAG» diese Werte:
      | datum          | 2026-12-17 |
      | geschaeftsjahr | 2026       |

  @req-16.8
  Szenario: Ohne Belegdatum bestimmt der Eingang in Zürich das Geschäftsjahr
    Angenommen im Mandanten «urinet» liegt das Dokument «OHNE-DATUM» im Status «EINGANGSKORB», erfasst von «mitarbeiter-urinet»
    Und das Dokument «OHNE-DATUM» ging am "2027-01-05T00:30:00Z" ein
    Wenn «inhaber-urinet» das Dokument «OHNE-DATUM» so bestätigt:
      | art     | PROJEKTDOKUMENT |
      | titel   | Probe           |
      | projekt | Probe           |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «OHNE-DATUM» diese Werte:
      | datum          | null |
      | geschaeftsjahr | 2027 |

  @req-16.8
  Szenario: Der Generator ordnet ein Dokument trotz abweichendem Feld dem Belegjahr zu
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Und im Mandanten «urinet» gibt es den CRM-Kontakt «Probe AG» mit der crmId «K-PROBE-4711»
    Wenn der Generator die PDF «GEN_JAHR» mit diesen Metadaten sendet:
      """
      { "art": "QUITTUNG", "titel": "Probe", "datum": "2026-03-10", "geschaeftsjahr": 2027,
        "finanz": {"richtung": "AUSGABE", "betrag": "12.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «GEN_JAHR»
    Und hat das Generator-Dokument «GEN_JAHR» diese Werte:
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2026       |

  @req-16.8
  Szenariogrundriss: Der Generator ordnet Belege am Jahreswechsel zu
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Wenn der Generator die PDF «GEN_JAHRESWECHSEL» mit diesen Metadaten sendet:
      """
      { "art": "QUITTUNG", "titel": "Probe", "datum": "<datum>",
        "finanz": {"richtung": "AUSGABE", "betrag": "12.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «GEN_JAHRESWECHSEL»
    Und hat das Generator-Dokument «GEN_JAHRESWECHSEL» diese Werte:
      | datum          | <datum> |
      | geschaeftsjahr | <jahr>  |

    Beispiele:
      | datum      | jahr |
      | 2026-12-31 | 2026 |
      | 2027-01-01 | 2027 |

  @req-16.8
  Szenariogrundriss: Bestätigung am und nach einem abweichenden Geschäftsjahresende
    Angenommen das Geschäftsjahresende von «urinet» ist für das Szenario "06-30"
    Und im Mandanten «urinet» liegt das Dokument «GRENZE» im Status «EINGANGSKORB», erfasst von «mitarbeiter-urinet»
    Und das Dokument «GRENZE» ging am "2026-07-02T10:00:00Z" ein
    Wenn «inhaber-urinet» das Dokument «GRENZE» so bestätigt:
      | art            | QUITTUNG |
      | titel          | Probe    |
      | datum          | <datum>  |
      | geschaeftsjahr | 2028     |
      | richtung       | AUSGABE  |
      | betrag         | 12.00    |
      | waehrung       | CHF      |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «GRENZE» diese Werte:
      | datum          | <datum> |
      | geschaeftsjahr | <jahr>  |
      | aufbewahren_bis | <frist> |

    Beispiele:
      | datum      | jahr | frist      |
      | 2026-06-30 | 2026 | 2036-06-30 |
      | 2026-07-01 | 2027 | 2037-06-30 |

  @req-16.8
  Szenariogrundriss: Ohne Belegdatum zählt der Jahreswechsel in Zürich
    Angenommen das Geschäftsjahresende von «urinet» ist "12-31"
    Und im Mandanten «urinet» liegt das Dokument «ZEITGRENZE» im Status «EINGANGSKORB», erfasst von «mitarbeiter-urinet»
    Und das Dokument «ZEITGRENZE» ging am "<eingang>" ein
    Wenn «inhaber-urinet» das Dokument «ZEITGRENZE» so bestätigt:
      | art     | PROJEKTDOKUMENT |
      | titel   | Probe           |
      | projekt | Probe           |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «ZEITGRENZE» diese Werte:
      | datum          | null   |
      | geschaeftsjahr | <jahr> |

    Beispiele:
      | eingang              | jahr |
      | 2026-12-31T22:59:59Z | 2026 |
      | 2026-12-31T23:00:00Z | 2027 |

  @req-16.8
  Szenariogrundriss: Ohne Belegdatum zählt auch der Geschäftsjahreswechsel in Zürich
    Angenommen das Geschäftsjahresende von «urinet» ist für das Szenario "06-30"
    Und im Mandanten «urinet» liegt das Dokument «SOMMERGRENZE» im Status «EINGANGSKORB», erfasst von «mitarbeiter-urinet»
    Und das Dokument «SOMMERGRENZE» ging am "<eingang>" ein
    Wenn «inhaber-urinet» das Dokument «SOMMERGRENZE» so bestätigt:
      | art     | PROJEKTDOKUMENT |
      | titel   | Probe           |
      | projekt | Probe           |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «SOMMERGRENZE» diese Werte:
      | datum          | null   |
      | geschaeftsjahr | <jahr> |

    Beispiele:
      | eingang              | jahr |
      | 2026-06-30T21:59:59Z | 2026 |
      | 2026-06-30T22:00:00Z | 2027 |

  @req-16.8
  Szenario: Eine Datumsänderung verschiebt das Geschäftsjahr, nicht die bestätigte Steuermarkierung
    Angenommen das Geschäftsjahresende von «urinet» ist für das Szenario "06-30"
    Und im Mandanten «urinet» liegt das Dokument «STEUER» im Status «EINGANGSKORB», erfasst von «inhaber-urinet»
    Und «inhaber-urinet» das Dokument «STEUER» so bestätigt:
      | art      | QUITTUNG   |
      | titel    | Probe      |
      | datum    | 2026-06-30 |
      | richtung | AUSGABE    |
      | betrag   | 12.00      |
      | waehrung | CHF        |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «STEUER» diese Werte:
      | geschaeftsjahr | 2026 |
    Wenn der Worker die Archivierung ausführt
    Und das Dokument «STEUER» hat eine bestätigte synthetische Steuermarkierung für 2025
    Und «inhaber-urinet» das Dokument «STEUER» so ändert:
      | datum | 2026-07-01       |
      | grund | Datum korrigiert |
    Dann meldet das Archiv Status 200
    Und hat das Dokument «STEUER» diese Werte:
      | datum           | 2026-07-01 |
      | geschaeftsjahr  | 2027       |
      | aufbewahren_bis | 2037-06-30 |
    Und bleibt die bestätigte Steuermarkierung von «STEUER» unverändert im Jahr 2025

  @req-16.8
  Szenario: Ein anderer Mandant behält sein manuell gewähltes Geschäftsjahr
    Angenommen im Mandanten «vhf-gsk» liegt das Dokument «VERBAND» im Status «EINGANGSKORB», erfasst von «geschaeftsstelle-vhf-gsk»
    Wenn «geschaeftsstelle-vhf-gsk» das Dokument «VERBAND» so bestätigt:
      | art            | SONSTIGES  |
      | titel          | Probe      |
      | datum          | 2026-06-30 |
      | geschaeftsjahr | 2028       |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «VERBAND» diese Werte:
      | datum          | 2026-06-30 |
      | geschaeftsjahr | 2028       |
    Wenn der Worker die Archivierung ausführt
    Und «geschaeftsstelle-vhf-gsk» das Dokument «VERBAND» so ändert:
      | datum | 2027-07-01       |
      | grund | Datum korrigiert |
    Dann meldet das Archiv Status 200
    Und hat das Dokument «VERBAND» diese Werte:
      | datum          | 2027-07-01 |
      | geschaeftsjahr | 2028       |

  @req-16.8
  Szenariogrundriss: Der Generator berücksichtigt ein abweichendes Geschäftsjahresende
    Angenommen das Geschäftsjahresende von «urinet» ist für das Szenario "06-30"
    Und der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Wenn der Generator die PDF «GEN_GRENZE» mit diesen Metadaten sendet:
      """
      { "art": "QUITTUNG", "titel": "Probe", "datum": "<datum>", "geschaeftsjahr": 2028,
        "finanz": {"richtung": "AUSGABE", "betrag": "12.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «GEN_GRENZE»
    Und hat das Generator-Dokument «GEN_GRENZE» diese Werte:
      | datum          | <datum> |
      | geschaeftsjahr | <jahr>  |

    Beispiele:
      | datum      | jahr |
      | 2026-06-30 | 2026 |
      | 2026-07-01 | 2027 |

  @req-16.8
  Szenario: Der Generator eines anderen Mandanten übernimmt das gewählte Geschäftsjahr
    Angenommen der Generator ist bereit
    Und der Generator von «vhf-gsk» hat ein API-Token
    Wenn der Generator die PDF «GEN_VERBAND» mit diesen Metadaten sendet:
      """
      { "art": "SONSTIGES", "titel": "Probe", "datum": "2026-06-30", "geschaeftsjahr": 2028 }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «GEN_VERBAND»
    Und hat das Generator-Dokument «GEN_VERBAND» diese Werte:
      | datum          | 2026-06-30 |
      | geschaeftsjahr | 2028       |

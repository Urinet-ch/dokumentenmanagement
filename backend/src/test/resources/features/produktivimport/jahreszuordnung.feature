# language: de
@spec-09
Funktionalität: Jahreszuordnung nach Belegdatum
  Das Geschäftsjahr folgt dem Belegdatum. Das Steuerjahr wird daraus vorbelegt und bleibt änderbar.
  Ohne Belegdatum gilt der Eingang in Zürich.
  Alle Dokumente sind synthetisch.

  Hintergrund:
    Angenommen die Archivierung ist bereit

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

  @req-16.8 @req-9.7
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

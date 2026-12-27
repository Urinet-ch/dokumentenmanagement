# language: de
@spec-09
Funktionalität: Online-Vorschlag bei lokaler Klassifizierung
  Hintergrund:
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit

  @req-18.13 @req-18.14 @req-18.19
  Szenario: Ein lokaler Vorschlag kann durch einen Online-Vorschlag ersetzt werden
    Angenommen die KI-Freigabe des Mandanten ist eingeschaltet
    Und ein Beleg als digitales PDF mit «Muster Online-Ersatz AG» und «Online-Ersatz 2026-198»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-198» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»
    Wenn «mitarbeiter-urinet» für den lokalen Beleg einen Online-Vorschlag anfordert
    Dann wird die Online-Anforderung mit Status 404 und Fehlercode «NICHT_GEFUNDEN» abgelehnt
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Wenn die berechtigte Person für den Beleg den Online-Vorschlag anfordert
    Dann wird die Online-Anforderung mit Status 409 und Fehlercode «KI_NICHT_FREIGEGEBEN» abgelehnt
    Angenommen die KI-Freigabe des Mandanten ist eingeschaltet
    Wenn die berechtigte Person den Titel «Manuell geprüfter Titel» ändert
    Dann wird die Titeländerung mit Status 200 angenommen
    Wenn die berechtigte Person für den Beleg den Online-Vorschlag anfordert
    Dann wird die Online-Anforderung mit Status 202 angenommen
    Und für den Beleg ist ein Auftrag «KI_VORSCHLAG» eingereiht
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 1-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»
    Und der Beleg behält den manuell geänderten Titel «Manuell geprüfter Titel»
    Und der Online-Vorschlag ersetzt den lokalen Betrag
    Und der lokale Rohvorschlag bleibt gespeichert
    Und die Herkunft des Vorschlags ist «ONLINE»
    Wenn die berechtigte Person für den Beleg den Online-Vorschlag anfordert
    Dann wird die Online-Anforderung mit Status 409 und Fehlercode «STATUS_KONFLIKT» abgelehnt

  @req-18.14
  Szenario: Der Online-Vorschlag ohne Kontakttreffer behält einen importierten Partnernamen
    Angenommen die KI-Freigabe des Mandanten ist eingeschaltet
    Und ein Beleg als digitales PDF mit «Muster Online-Ersatz AG» und «Online-Ersatz 2026-198»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-198» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Und der Beleg trägt den importierten Partnernamen «Import Partner GmbH» ohne Kontakt
    Und die berechtigte Person für den Beleg den Online-Vorschlag anfordert
    Dann wird die Online-Anforderung mit Status 202 angenommen
    Wenn der Worker die Aufträge bearbeitet
    Dann die Herkunft des Vorschlags ist «ONLINE»
    Und der Beleg behält den Partnernamen «Import Partner GmbH» ohne Kontakt
    Und der Online-Vorschlag hat keinen KI-Partner

  @req-18.14
  Szenario: Der Online-Vorschlag mit Kontakttreffer behält einen importierten Partnernamen
    Angenommen die KI-Freigabe des Mandanten ist eingeschaltet
    Und im Mandanten gibt es den Kontakt «Muster Bürobedarf AG» mit der IBAN «CH9300762011623852957»
    Und ein Beleg als digitales PDF mit «Muster Online-Ersatz AG» und «Online-Ersatz 2026-198»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-198» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Und der Beleg trägt den importierten Partnernamen «Import Partner GmbH» ohne Kontakt
    Und die berechtigte Person für den Beleg den Online-Vorschlag anfordert
    Dann wird die Online-Anforderung mit Status 202 angenommen
    Wenn der Worker die Aufträge bearbeitet
    Dann die Herkunft des Vorschlags ist «ONLINE»
    Und der Beleg behält den Partnernamen «Import Partner GmbH» ohne Kontakt
    Und der Online-Vorschlag hat den Kontakt nur als KI-Partner vermerkt

  @req-18.14
  Szenario: Eine Benutzeränderung vor dem Aufruf verhindert den Online-Vorschlag nicht
    Angenommen die KI-Freigabe des Mandanten ist eingeschaltet
    Und ein Beleg als digitales PDF mit «Muster Online-Ersatz AG» und «Online-Ersatz 2026-198»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-198» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Und die berechtigte Person für den Beleg den Online-Vorschlag anfordert
    Dann wird die Online-Anforderung mit Status 202 angenommen
    Wenn die berechtigte Person den Titel «Nach der Anforderung geändert» ändert
    Dann wird die Titeländerung mit Status 200 angenommen
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 1-mal aufgerufen
    Und die Herkunft des Vorschlags ist «ONLINE»
    Und der Online-Vorschlag ersetzt den lokalen Betrag
    Und der Beleg behält den manuell geänderten Titel «Nach der Anforderung geändert»

  @req-18.14
  Szenario: Eine Benutzeränderung während des Aufrufs verhindert den Online-Vorschlag nicht
    Angenommen die KI-Freigabe des Mandanten ist eingeschaltet
    Und ein Beleg als digitales PDF mit «Muster Online-Ersatz AG» und «Online-Ersatz 2026-198»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-198» und Vertraulichkeit «INTERN» erst nach 3 Sekunden vor
    Wenn der Worker die Aufträge bearbeitet
    Und die berechtigte Person für den Beleg den Online-Vorschlag anfordert
    Dann wird die Online-Anforderung mit Status 202 angenommen
    Wenn der Worker die Aufträge bearbeitet und das Dokument während des Aufrufs geändert wird
    Dann wurde das Sprachmodell 1-mal aufgerufen
    Und die Herkunft des Vorschlags ist «ONLINE»
    Und der Online-Vorschlag ersetzt den lokalen Betrag
    Und der Beleg behält den manuell geänderten Titel «Titel des Benutzers»

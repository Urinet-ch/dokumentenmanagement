# language: de
@spec-09
Funktionalität: Online-Vorschlag bei lokaler Klassifizierung
  Hintergrund:
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit

  @req-18.13
  Szenario: Ein lokaler Vorschlag kann durch einen Online-Vorschlag ersetzt werden
    Angenommen die KI-Freigabe des Mandanten ist eingeschaltet
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-196»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»
    Wenn «inhaber-urinet» für das Dokument «A» einen Online-Vorschlag anfordert
    Dann meldet das Archiv Status 202
    Und ist für das Dokument «A» ein Auftrag «KI_VORSCHLAG» eingereiht
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 1-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»

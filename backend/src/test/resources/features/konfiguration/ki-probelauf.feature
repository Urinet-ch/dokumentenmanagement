# language: de
@spec-05
Funktionalität: KI-Probelauf und Abnahmenachweis
  Der Probelauf bleibt mandantengebunden, verwendet ausschliesslich den KI-WireMock und übernimmt Vorschläge nicht
  automatisch.

  Hintergrund:
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit

  @req-8.10
  Szenario: Offene Probeläufe zweier Mandanten bleiben in ihren getrennten Schemas
    Angenommen der Betreiber startet gleichzeitig je einen Probelauf in zwei Mandanten
    Dann liegen die Probeläufe ausschliesslich in ihren jeweiligen Mandantenschemas

  @req-8.10 @req-8.13
  Szenario: Ein gespeicherter Probelauf bleibt nach einem Neustart auswertbar
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Wenn ein neuer Verwaltungsdienst den gespeicherten Probelauf liest
    Dann ist der gespeicherte Probelauf weiterhin offen und unbenutzt

  @req-8.10
  Szenario: Parallele Worker reservieren unterschiedliche Dokumente atomar und eindeutig
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und zwei Dokumente werden für parallele Reservierungen vorbereitet
    Wenn beide Dokumente parallel im Probelauf reserviert werden
    Dann sind beide Dokumente je einmal im Probelauf reserviert

  @req-8.10
  Szenario: Zwei parallele Starts öffnen genau einen Probelauf
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Wenn der Betreiber zwei Probeläufe gleichzeitig startet
    Dann ist genau ein Probelauf offen

  @req-8.4 @req-8.10
  Szenario: Ohne Freigabe und ohne aktiven Probelauf wird kein KI-Aufruf gestartet
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung ohne Probelauf»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-191» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» ohne Vorschlag

  @req-8.10
  Szenario: Die Dokumentbegrenzung schliesst den Lauf nach 20 verschiedenen Reservierungen
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und 21 synthetische Dokumente werden für den Probelauf vorbereitet
    Wenn die 21 Dokumente reserviert werden
    Dann sind genau 20 Dokumente im Probelauf reserviert
    Und der Betreiber den Probelauf beendet
    Und der Probelauf ist als abgebrochen gespeichert

  @req-8.10 @req-8.13
  Szenario: Ein abgelaufener Lauf wird beim nächsten Start abgeschlossen
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und der Probelauf ist abgelaufen
    Wenn der Betreiber einen neuen Probelauf startet
    Dann ist der frühere Probelauf abgelaufen und der neue offen

  @req-8.10 @req-8.13
  Szenario: Nach der Dokumentgrenze wird kein weiterer KI-Aufruf zugelassen und ein neuer Lauf startet
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und 21 synthetische Dokumente werden für den Probelauf vorbereitet
    Wenn die 21 Dokumente reserviert werden
    Dann sind genau 20 Dokumente im Probelauf reserviert
    Und wird für das Dokument ausserhalb der Grenze kein weiterer KI-Aufruf erlaubt
    Wenn der Betreiber einen neuen Probelauf startet
    Dann ist der frühere Probelauf abgeschlossen und für weitere KI-Aufrufe gesperrt

  @req-8.10 @req-8.11 @req-8.12 @req-8.13
  Szenario: Ein freizugebender Mandant erhält einen markierten und nicht übernommenen Probelauf-Vorschlag
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-186»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-186» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 1-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»
    Und der gespeicherte KI-Vorschlag trägt den Probe-Marker des gestarteten Laufs
    Und eine Wiederholung reserviert dasselbe Dokument im selben Probelauf
    Und der Betreiber den Probelauf beendet
    Und der gespeicherte KI-Vorschlag trägt den Probe-Marker des gestarteten Laufs
    Und die Auswertung zählt 0 Dokument ohne KI-Ergebnis

  @req-8.11 @req-8.12
  Szenario: Eine Probe-Bestätigung ohne Bewertungen wird abgelehnt
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-189»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-189» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Und die berechtigte Person den Probelaufvorschlag ausdrücklich ohne Bewertungen bestätigt
    Dann bleibt der Probelaufvorschlag unbestätigt

  @req-8.11 @req-8.12
  Szenario: Eine Probe-Bestätigung mit unvollständigen Bewertungen wird abgelehnt
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-189»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-189» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Und die berechtigte Person den Probelaufvorschlag ausdrücklich mit unvollständigen Bewertungen bestätigt
    Dann bleibt der Probelaufvorschlag unbestätigt

  @req-8.11 @req-8.12 @req-8.13
  Szenario: Eine Probe-Bestätigung mit vollständigen Bewertungen gelingt
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-189»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-189» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Und die berechtigte Person den Probelaufvorschlag mit vollständigen Bewertungen bestätigt
    Dann ist der Probelaufvorschlag bestätigt

  @req-8.11 @req-8.12
  Szenario: QR-Rechnung als Probe: bewerten und bestätigen
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein synthetischer Kontakt ist über seine UID bekannt
    Und ein Beleg als gescanntes PDF mit synthetischen Rechnungsinformationen S1
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «ALT» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann die Probe-Feldliste schliesst die QR-Währung aus
    Und der eindeutige Kontakt ist bei der Probe nicht verknüpft
    Wenn die berechtigte Person den Probelaufvorschlag mit vollständigen Bewertungen bestätigt
    Dann die Probe ist bestätigt und nur die gelieferten Felder sind bewertet

  @req-8.11 @req-8.12
  Szenario: Eine Probe mit Dateinamen-Regel wird mit den gelieferten Feldern bestätigt
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-191»
    Und die Dateinamen-Regel schlägt den Partner «Dateiname» vor
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-191» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann die Probe-Feldliste schliesst den Dateinamen-Partner aus
    Wenn die berechtigte Person den Probelaufvorschlag mit vollständigen Bewertungen bestätigt
    Dann die Probe ist bestätigt und nur die gelieferten Felder sind bewertet

  @req-8.11 @req-8.12
  Szenario: Eine Probe-Art ausserhalb des Laufs benötigt keine Feldbewertungen
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-192»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-192» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Und die Probe-Art liegt ausserhalb der gespeicherten Laufarten
    Und die berechtigte Person den Probelaufvorschlag mit vollständigen Bewertungen bestätigt
    Dann die Probe ist bestätigt und nur die gelieferten Felder sind bewertet

  @req-8.11 @req-8.12
  Szenario: Eine unzulässige Einzelbewertung wird abgelehnt
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-193»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-193» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Und die berechtigte Person ein fehlendes Probe-Feld als unverändert bewertet
    Dann bleibt der Probelaufvorschlag unbestätigt

  @req-8.10 @req-8.13
  Szenario: Eine abgelaufene Frist verhindert eine neue Reservierung und einen Modellaufruf
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und der Probelauf ist abgelaufen
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-187»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-187» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» ohne Vorschlag
    Und der Probelauf ist als abgelaufen gespeichert
    Und die Auswertung zählt 0 Dokument ohne KI-Ergebnis

  @req-8.10 @req-8.13
  Szenario: Ein abgebrochener Lauf stoppt einen noch ausstehenden Modellaufruf
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-188»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-188» und Vertraulichkeit «INTERN» vor
    Wenn der Worker nur den aktuellen Auftrag bearbeitet
    Und der Betreiber den Probelauf beendet
    Und der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und der Probelauf ist als abgebrochen gespeichert
    Und das Dokument ist «EINGANGSKORB» ohne Vorschlag
    Und die Auswertung zählt 1 Dokument ohne KI-Ergebnis

  @req-8.10 @req-8.13
  Szenario: Eine geänderte Konfigurationsversion verhindert ausstehende KI-Aufrufe
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und der Betreiber startet einen Probelauf für den Mandanten
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-190»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-190» und Vertraulichkeit «INTERN» vor
    Wenn der Worker nur den aktuellen Auftrag bearbeitet
    Und die Konfigurationsversion des Probelaufs ändert sich nach der Reservierung
    Und der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» ohne Vorschlag
    Und die Auswertung zählt 1 Dokument ohne KI-Ergebnis

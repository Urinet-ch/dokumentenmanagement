# language: de
@spec-09
Funktionalität: Verarbeitung lokal vorbereiteter Vorschläge
  Hintergrund:
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit

  @req-17.9 @lokaler-vorschlag
  Szenario: Ohne lokale Modelladresse wird das Original nicht ausgewertet
    Angenommen ein lokales Vorschlagskommando und ein synthetisches Original
    Wenn das Vorschlagskommando ohne lokale Modelladresse ausgeführt wird
    Dann wird die lokale Auswertung abgelehnt, bevor das Original verändert oder das Modell aufgerufen wird

  @req-17.3 @lokaler-vorschlag
  Szenario: Ein lokaler Vorschlag wird ohne KI-Freigabe und ohne Modellaufruf verarbeitet
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-123»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»
    Und der Auftrag «KI_VORSCHLAG» des Belegs ist «FERTIG»
    Und enthält der Auftrag keinen lokalen Vorschlag

  @req-17.12 @lokaler-vorschlag
  Szenario: Ein Upload ohne lokalen Vorschlag verwendet weiterhin den bisherigen KI-Weg
    Angenommen die KI-Freigabe des Mandanten ist eingeschaltet
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-123»
    Und das Sprachmodell schlägt «LIEFERANTENBELEG» mit Belegnummer «2026-123» und Vertraulichkeit «INTERN» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 1-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»
    Und der Auftrag «KI_VORSCHLAG» des Belegs ist «FERTIG»

  @req-17.5 @lokaler-vorschlag
  Szenario: Der Swiss QR Code hat Vorrang vor dem lokalen Vorschlag
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und einem Swiss QR Code über CHF 250.50
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und der Vorschlag hat Betrag 250.50, Währung «CHF», IBAN «CH4431999123000889012» und Partner «Lieferant GmbH»
    Und die Sicherheit von «betrag» ist 1

  @req-17.5 @lokaler-vorschlag
  Szenario: Die Partnerangaben stammen nur aus der höchsten Quelle
    Angenommen ein Beleg als gescanntes PDF mit «Lieferant GmbH» und einem Swiss QR Code über CHF 250.50
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und die Dateinamen-Regel schlägt den Partner «Dateiname» vor
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und stammt der Partner nur aus dem Dateinamen

  @req-17.7 @lokaler-vorschlag
  Szenario: Eine Korrektur eines lokalen Vorschlags zählt getrennt und erzeugt kein Beispiel
    Angenommen die Zähler der Korrekturquote sind abgelesen
    Und der Partner «Muster Bürobedarf AG» ist als Kontakt mit der IBAN «CH4431999123000889012» erfasst
    Und der Beleg «A» als digitales PDF mit «Muster Buerobedarf AG» und «IBAN CH44 3199 9123 0008 8901 2»
    Und der Beleg «A» hat einen lokalen Vorschlag
    Und der Worker die Aufträge bearbeitet
    Wenn «inhaber-urinet» den Beleg «A» mit dem Titel «Lernprobe Bueromaterial» und der Vertraulichkeit «INTERN» bestätigt
    Dann «ki_beispiel» enthält keine Zeile für den Beleg «A»
    Und die lokale Korrekturquote zählt für «titel» 1 Bestätigung und 1 Korrektur
    Und die Korrekturquote zählt für «titel» 0 Bestätigungen und 0 Korrekturen
    Und wurde das Sprachmodell 0-mal aufgerufen

  @req-17.2 @req-17.6 @lokaler-vorschlag
  Szenario: Entfernte Zusatzfelder entfallen und fehlende Sicherheit verlangt Prüfung
    Angenommen ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-123»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und der lokale Vorschlag enthält ein entferntes Zusatzfeld und einen Titel ohne Sicherheit
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das entfernte Zusatzfeld fehlt im lokalen Vorschlag
    Und die Sicherheit von «titel» ist 0

  @req-17.4 @lokaler-vorschlag
  Szenario: Auch ohne PDF/A wird der lokale Vorschlag verarbeitet
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Und ein Beleg als verschlüsseltes PDF
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»
    Und der Auftrag «KI_VORSCHLAG» des Belegs ist «FERTIG»

  @req-17.2 @lokaler-vorschlag
  Szenario: Eine nach dem Export deaktivierte Art wird nicht übernommen
    Angenommen ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-123»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und der lokale Vorschlag enthält ein entferntes Zusatzfeld und einen Titel ohne Sicherheit
    Und die vorgeschlagene Art ist inzwischen deaktiviert
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und der Vorschlag enthält keine Art und kein entferntes Zusatzfeld
    Und die Sicherheit von «art» ist 0

  @req-17.8 @lokaler-vorschlag
  Szenario: Auch bei aktiven Steuerkategorien enthält der lokale Vorschlag keine Steuervorschläge
    Angenommen die Steuerfunktion mit der aktiven Kategorie AUFWAND ist freigeschaltet
    Und ein Beleg als digitales PDF mit «Muster Buerobedarf AG» und «Rechnung 2026-123»
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Wenn der Worker die Aufträge bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» mit der Art «LIEFERANTENBELEG» und der Vertraulichkeit «INTERN»
    Und enthält der lokale Vorschlag keine Steuervorschläge

  @req-17.4 @lokaler-vorschlag
  Szenario: Eine Benutzeränderung vor der Wiederholung bleibt erhalten
    Angenommen ein Beleg als verschlüsseltes PDF
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und das Lesen des lokalen Vorschlags schlägt fehl
    Wenn der Worker die Aufträge bearbeitet
    Dann ist der Auftrag «KI_VORSCHLAG» nach 1 Versuch «OFFEN»
    Und der Auftrag «KI_VORSCHLAG» trägt die Version des Dokuments nach der Verarbeitung
    Wenn «inhaber-urinet» den Titel des Dokuments auf «Titel des Benutzers» ändert
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und der Auftrag «KI_VORSCHLAG» wieder fällig wird und der Worker ihn bearbeitet
    Dann wurde das Sprachmodell 0-mal aufgerufen
    Und das Dokument ist «EINGANGSKORB» ohne Vorschlag und in der Version des Benutzers
    Und das Dokument hat den Titel «Titel des Benutzers»

  @req-17.4 @lokaler-vorschlag
  Szenariogrundriss: Nach endgültig gescheiterter Übernahme bleibt der Eingangskorb ohne Vorschlag (<typ>)
    Angenommen ein lokaler Beleg vom Typ <typ>
    Und der Beleg trägt einen lokal vorbereiteten Vorschlag
    Und das Lesen des lokalen Vorschlags schlägt fehl
    Wenn der Worker die Aufträge bearbeitet
    Dann ist der Auftrag «KI_VORSCHLAG» nach 1 Versuch «OFFEN»
    Wenn der Auftrag «KI_VORSCHLAG» zweimal wieder fällig wird und der Worker ihn bearbeitet
    Dann ist der Auftrag «KI_VORSCHLAG» nach 3 Versuchen «FEHLER»
    Und bleibt der <typ> Beleg ohne Vorschlag im Eingangskorb
    Und wurde das Sprachmodell 0-mal aufgerufen

    Beispiele:
      | typ           |
      | digital       |
      | verschlüsselt |

  @req-17.4 @lokaler-vorschlag
  Szenario: Nach endgültig gescheiterter Verarbeitung bleibt der lokale Vorschlag gespeichert
    Angenommen ein Dokument mit einem schiefen Foto «Synthetischer Beleg»
    Und das Dokument hat einen gespeicherten lokalen Vorschlag
    Und die gespeicherte Prüfsumme des Originals passt nicht zur Datei im Object Storage
    Wenn der Worker die Aufträge bearbeitet
    Dann ist der Auftrag «VERARBEITEN» nach 1 Versuch wieder offen und das Dokument «VERARBEITUNG»
    Wenn der Auftrag «VERARBEITEN» zweimal wieder fällig wird und der Worker ihn bearbeitet
    Dann ist der Auftrag «VERARBEITEN» «FEHLER» nach 3 Versuchen
    Und ist das Dokument «FEHLER» mit einem Fehlertext, der die Fehler-ID des Auftrags nennt
    Und bleibt der lokale Vorschlag gespeichert
    Wenn die Verarbeitung mit der ursprünglichen Prüfsumme wiederholt wird
    Dann ist der lokale Vorschlag nach der Wiederholung übernommen

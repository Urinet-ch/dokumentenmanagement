# language: de
@spec-09 @infra-klassifizierung-testcleanup
Funktionalität: Abholen, Sperren und Zurückschreiben lokaler Vorschläge
  Das Archiv übermittelt nur notwendige Klassifizierungseingaben und behandelt ein zurückgeschriebenes Ergebnis
  weiterhin als unbestätigten Vorschlag. Die Dokumente sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und die lokale Erstklassifizierung ist aktiviert

  @req-18.3 @req-18.4 @req-18.13 @req-18.14
  Szenario: Abholung ist begrenzt und eine abgelaufene Sperre wird neu erteilt
    Angenommen die KI-Freigabe des Mandanten ist eingeschaltet
    Angenommen es gibt 5 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Dann enthält die Abholung höchstens fünf Dokumente mit nur Text- und QR-Eingaben
    Wenn der Inhaber für das abgeholte Dokument einen Online-Vorschlag anfordert
    Dann ist die Online-Anforderung für das abgeholte Dokument angenommen
    Wenn das Klassifizierungstoken «mac» denselben Vorschlag nochmals zurückschreibt
    Dann antwortet der Klassifizierungs-Endpunkt mit 409 «SPERRE_UNGUELTIG»
    Wenn das Klassifizierungstoken «mac» nochmals abholt
    Dann ist die Abholung leer
    Wenn die offenen Klassifizierungssperren des Tokens «mac» ablaufen
    Und das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Dann werden die abgelaufenen Dokumente mit neuen Zehn-Minuten-Sperren abgeholt
    Und enthält die Abholung das Dokument mit offenem Online-Auftrag nicht

  @req-18.4
  Szenario: Abgelaufene Sperren zählen nicht als fehlgeschlagene Versuche
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Angenommen ein bereitgestelltes Dokument hat drei abgelaufene Klassifizierungssperren
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Dann wird das Dokument trotz der abgelaufenen Sperren weiter abgeholt
    Und kennzeichnet der Eingangskorb das Dokument nicht als OHNE_ERGEBNIS
    Und sind abgelaufene Sperren mit Kennungen protokolliert

  @req-18.4
  Szenario: Drei ausdrückliche Freigaben ohne Ergebnis zeigen «lokal ohne Ergebnis»
    Angenommen ein bereitgestelltes Dokument hat drei ausdrückliche Freigaben ohne Ergebnis
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Dann ist die Abholung leer
    Und kennzeichnet der Eingangskorb das Dokument als lokal ohne Ergebnis

  @req-18.20
  Szenario: Höchstens fünf offene Sperren je Token auch über mehrere Abholungen
    Angenommen es gibt 6 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Dann enthält die Abholung höchstens fünf Dokumente mit nur Text- und QR-Eingaben
    Wenn das Klassifizierungstoken «mac» nochmals abholt
    Dann ist die Abholung leer

  @req-18.20
  Szenario: Abholungsdrossel liefert nach ausgeschöpftem Zeitfenster eine leere Antwort
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Und das Klassifizierungstoken «mac» hat sechs Abholungen im letzten Zeitfenster
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Dann ist die Abholung leer

  @req-18.20
  Szenario: Inhaber kann den Zustand «lokal ohne Ergebnis» zurücksetzen
    Angenommen ein bereitgestelltes Dokument des Mitarbeiters hat drei ausdrückliche Freigaben ohne Ergebnis
    Wenn der Mitarbeiter die lokale Klassifizierung zurücksetzt
    Dann ist die lokale Klassifizierung mit 403 abgewiesen
    Wenn der Inhaber die lokale Klassifizierung zurücksetzt
    Dann wird die lokale Klassifizierung zurückgesetzt und der Eingangskorb zeigt wieder «wartet»

  @req-18.20
  Szenario: Ein Inhaber kann eine mandantenfremde lokale Klassifizierung nicht zurücksetzen
    Angenommen ein Dokument liegt nur im Mandanten «vhf-gsk»
    Wenn der Inhaber die fremde lokale Klassifizierung zurücksetzt
    Dann ist die fremde lokale Klassifizierung mit 404 abgewiesen

  @req-18.4
  Szenario: Drei Modellantworten ohne Ergebnis scheitern, das jüngere Dokument wird weiter abgeholt
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» das älteste Dokument dreimal ohne Ergebnis freigibt
    Dann kommen nur neuere Dokumente dran und das ältere gilt als lokal ohne Ergebnis

  @req-18.5 @req-18.11 @req-18.16
  Szenario: Zurückschreiben protokolliert Kennungen und bestätigt das Dokument nicht
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» den gültigen Vorschlag zurückschreibt
    Dann bleibt der lokale Vorschlag unbestätigt und ist im Zugriffsprotokoll nur mit Kennungen erfasst

  @req-18.6
  Szenario: Zurückschreiben prüft die Modellangabe und behält den bisherigen Fehlercode
    Angenommen es gibt 2 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» einen Vorschlag mit erlaubter Modellangabe zurückschreibt
    Dann wurde der Klassifizierungsvorschlag angenommen
    Wenn das Klassifizierungstoken «mac» einen Vorschlag mit unzulässiger Modellangabe zurückschreibt
    Dann antwortet der Klassifizierungs-Endpunkt mit 422 «VORSCHLAG_UNGUELTIG»
    Und ist für das zweite Dokument kein lokaler Vorschlag gespeichert

  @req-18.3
  Szenario: Ein Mensch kann vor der ersten Abholung ändern, ohne dass der Vorschlag seine Werte überschreibt
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und ein Mensch den Titel vor der ersten Abholung ändert
    Und ein Mensch vor der ersten Abholung einen Partner setzt
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» den gültigen Vorschlag mit einem anderen Partner zurückschreibt
    Und der Worker den lokalen Vorschlag verarbeitet
    Dann bleibt der menschlich geänderte Titel erhalten
    Und bleibt der vom Menschen gesetzte Partner erhalten

  @req-18.3
  Szenario: Ein neuer Partnername bleibt nie beim alten Kontakt
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und das bereitgestellte Dokument hat Kontakt A als bisherigen KI-Partner
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» den gültigen Vorschlag mit einem anderen Partner zurückschreibt
    Und der Worker den lokalen Vorschlag verarbeitet
    Dann werden Kontakt und Name gemeinsam durch den Vorschlag ersetzt

  @req-18.3
  Szenario: Ein importierter Partnername ohne Kontakt wird nicht durch einen Kontakttreffer ersetzt
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und ein Mensch vor der ersten Abholung nur einen Partnernamen ohne Kontakt setzt
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» den gültigen Vorschlag mit einem anderen Partner zurückschreibt
    Und der Worker den lokalen Vorschlag verarbeitet
    Dann bleibt der vom Menschen gesetzte Partner erhalten

  @req-18.3 @req-18.5
  Szenario: Eine Benutzeränderung zwischen Zurückschreiben und Nachbearbeitung verhindert den Vorschlag nicht
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» den gültigen Vorschlag zurückschreibt
    Und ein Mensch den Titel nach dem Zurückschreiben ändert
    Und der Worker den lokalen Vorschlag verarbeitet
    Dann bleibt der menschlich geänderte Titel erhalten

  @req-18.3 @req-18.6 @req-18.7
  Szenario: Ein fremdes Klassifizierungstoken kann eine fremde Sperre nicht verwenden
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Und das Klassifizierungstoken «anderes» ist ausgestellt
    Wenn das Klassifizierungstoken «anderes» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» versucht, die fremde Sperre für Seite, Vorschlag und Freigabe zu verwenden
    Dann werden fremde Seiten und Vorschläge abgewiesen und die fremde Sperre bleibt bestehen

  @req-18.3 @req-18.6 @req-18.7
  Szenario: Zurückschreiben nach Freigabe oder ein zweites Mal wird abgewiesen
    Angenommen es gibt 2 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» den gültigen Vorschlag zurückschreibt
    Dann bleibt der lokale Vorschlag unbestätigt und ist im Zugriffsprotokoll nur mit Kennungen erfasst
    Wenn das Klassifizierungstoken «mac» denselben Vorschlag nochmals zurückschreibt
    Dann antwortet der Klassifizierungs-Endpunkt mit 409 «SPERRE_UNGUELTIG»
    Wenn das Klassifizierungstoken «mac» die zweite Sperre freigibt
    Und das Klassifizierungstoken «mac» denselben Vorschlag für die zweite Sperre zurückschreibt
    Dann antwortet der Klassifizierungs-Endpunkt mit 409 «SPERRE_UNGUELTIG»

  @req-18.3
  Szenario: Ein Klassifizierungstoken liest weder Dokumentmetadaten noch Originale
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die Dokumentmetadaten und das Original anfordert
    Dann werden Dokumentmetadaten und Original mit 403 abgewiesen

  @req-18.2
  Szenario: Ein Klassifizierungstoken kann keine Dokumente eines anderen Mandanten abrufen
    Angenommen ein Dokument liegt nur im Mandanten «vhf-gsk»
    Wenn der Inhaber des Mandanten «urinet» dieses fremde Dokument abruft
    Dann ist das fremde Dokument für den Mandanten «urinet» nicht auffindbar

  @req-18.3 @req-18.6 @req-18.7
  Szenario: Ein Klassifizierungstoken kann keine Sperre aus einem anderen Mandanten verwenden
    Angenommen ein Dokument liegt nur im Mandanten «vhf-gsk»
    Und das Klassifizierungstoken «vhf» ist im Mandanten «vhf-gsk» ausgestellt
    Und das Dokument im Mandanten «vhf-gsk» ist mit dem Klassifizierungstoken «vhf» gesperrt
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» versucht, die mandantenfremde Sperre für Seite, Vorschlag und Freigabe zu verwenden
    Dann werden fremde Seiten und Vorschläge abgewiesen und die mandantenfremde Sperre bleibt bestehen

  @req-18.3 @req-18.5
  Szenario: Abweichender erwarteter Mandant wird protokolliert und abgewiesen
    Angenommen das Klassifizierungstoken «vhf» ist im Mandanten «vhf-gsk» ausgestellt
    Wenn das Klassifizierungstoken «vhf» den Abgleich mit dem erwarteten Mandanten «urinet» aufruft
    Dann wird der abweichende Mandant nur mit Kennungen im Zugriffsprotokoll erfasst

  @req-18.3
  Szenario: Ein gültiges Klassifizierungstoken ohne Tailnet-Zugangsweg erhält 401
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» ohne Tailnet-Zugangsweg abholt
    Dann antwortet die öffentliche Klassifizierung mit 401 als Problem-Details
    Und die abgewiesene Klassifizierungsanfrage des Tokens «mac» steht mit Grund und Pfadklasse im Zugriffsprotokoll

  @req-18.6 @req-18.7
  Szenario: Versionen und Sperre werden vor dem Zurückschreiben geprüft
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» mit veralteter Promptversion zurückschreibt
    Dann antwortet der Klassifizierungs-Endpunkt mit 409 «VERSION_ABWEICHEND»
    Und ist kein lokaler Vorschlag gespeichert
    Wenn die Klassifizierungssperre des Tokens «mac» abgelaufen ist
    Dann antwortet der Klassifizierungs-Endpunkt mit 409 «SPERRE_UNGUELTIG»
    Und ist kein lokaler Vorschlag gespeichert
    Und ist die abgelaufene Sperre nur mit Kennungen protokolliert

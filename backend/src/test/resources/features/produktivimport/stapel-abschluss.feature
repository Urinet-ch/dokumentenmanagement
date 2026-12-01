# language: de
@spec-09
Funktionalität: Lebenszyklus des Stapel-Originals
  Solange nicht alle Dokumente eines Stapels entschieden sind, liegt das Stapel-Original ohne Sperre unter eingang/.
  Danach kopiert der Abschluss es geprüft nach archiv/ und sperrt es bei gesetzlicher Pflicht, oder er löscht es,
  wenn alle Dokumente verworfen sind (Aufgabe 28.9). Tages-Manifest und Prüflauf nehmen das archivierte Original
  wie andere archivierte Dateien auf. Nur synthetische Testdaten (Req 16.15).

  Hintergrund:
    Angenommen der Stapel-Abschluss ist bereit

  @req-5.3
  Szenario: Solange ein Dokument offen ist, bleibt das Original ohne Sperre unter eingang/
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» mit gesetzlicher Pflicht bis «31.12.2037»
    Und zum Stapel «S» gehört das Dokument «B» im Eingangskorb
    Wenn der Abschluss für den Stapel «S» läuft
    Dann ist der Stapel «S» im Status «GETRENNT»
    Und liegt das Original von «S» ohne Sperre unter eingang/
    Und liegt unter archiv/ nichts von Stapel «S»

  @req-5.4 @req-5.8
  Szenario: Alle Dokumente entschieden, eines archiviert: das Original liegt geprüft und gesperrt unter archiv/
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» mit gesetzlicher Pflicht bis «31.12.2037»
    Und zum Stapel «S» gehört das archivierte Dokument «C» ohne gesetzliche Pflicht
    Und zum Stapel «S» gehört das verworfene Dokument «B»
    Wenn der Abschluss für den Stapel «S» läuft
    Dann ist der Stapel «S» im Status «ABGESCHLOSSEN»
    Und liegt das Original von «S» mit derselben Prüfsumme unter archiv/, gesperrt im Modus GOVERNANCE
    Und lässt sich das archivierte Original von «S» nicht löschen
    Und ist der Eingang von Stapel «S» leer
    Und nennt das Stapelprotokoll von «S» die Prüfsumme und "archiviert"

  @req-5.4
  Szenario: Ohne gesetzliche Pflicht wird das Original archiviert, aber nicht gesperrt
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «C» ohne gesetzliche Pflicht
    Und zum Stapel «S» gehört das verworfene Dokument «B»
    Wenn der Abschluss für den Stapel «S» läuft
    Dann ist der Stapel «S» im Status «ABGESCHLOSSEN»
    Und liegt das Original von «S» mit derselben Prüfsumme unter archiv/, ohne Sperre
    Und ist der Eingang von Stapel «S» leer

  @req-5.4
  Szenario: Eine spätere Aufbewahrungsfrist verlängert die Sperre des Stapel-Originals
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» mit gesetzlicher Pflicht bis «31.12.2037»
    Wenn der Abschluss für den Stapel «S» läuft
    Und die Sperre des Stapel-Originals von «S» ist gemerkt
    Und die Aufbewahrung des archivierten Dokuments «A» bis «2038-12-31» verlängert wird
    Dann ist die Sperre des Stapel-Originals von «S» verlängert und bis «2038-12-31» nachgeführt

  @req-5.4
  Szenario: Eine frühere Aufbewahrungsfrist verkürzt die Sperre des Stapel-Originals nicht
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» mit gesetzlicher Pflicht bis «31.12.2037»
    Wenn der Abschluss für den Stapel «S» läuft
    Und die Sperre des Stapel-Originals von «S» ist gemerkt
    Und eine frühere Aufbewahrung bis «2036-12-31» für das archivierte Dokument «A» nachgeführt wird
    Dann ist die Sperre des Stapel-Originals von «S» unverändert und die Vorgabe bleibt «2037-12-31»

  @req-5.4
  Szenario: Eine neu entstehende gesetzliche Pflicht setzt die Sperre des Stapel-Originals
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» ohne gesetzliche Pflicht
    Wenn der Abschluss für den Stapel «S» läuft
    Und liegt das Original von «S» mit derselben Prüfsumme unter archiv/, ohne Sperre
    Und die gesetzliche Pflicht des archivierten Dokuments «A» bis «2037-12-31» neu entsteht
    Dann ist das Stapel-Original von «S» gesperrt und die Vorgabe bis «2037-12-31» nachgeführt

  @req-5.4
  Szenario: Ein zweiter Abschluss desselben Stapels ändert nichts
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» mit gesetzlicher Pflicht bis «31.12.2037»
    Wenn der Abschluss für den Stapel «S» läuft
    Und der Abschluss für den Stapel «S» läuft
    Dann ist der Stapel «S» im Status «ABGESCHLOSSEN»
    Und liegt das Original von «S» mit derselben Prüfsumme unter archiv/, gesperrt im Modus GOVERNANCE
    Und ist der Eingang von Stapel «S» leer

  @req-5.4
  Szenario: Das Verwerfen des letzten offenen Dokuments löst den Abschluss aus
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» mit gesetzlicher Pflicht bis «31.12.2037»
    Und zum Stapel «S» gehört das Dokument «B» im Eingangskorb
    Wenn «inhaber-urinet» das Dokument «B» des Stapels verwirft
    Dann ist für den Stapel «S» ein Abschluss eingereiht
    Wenn die Aufträge abgearbeitet sind
    Dann ist der Stapel «S» im Status «ABGESCHLOSSEN»
    Und liegt das Original von «S» mit derselben Prüfsumme unter archiv/, gesperrt im Modus GOVERNANCE

  @req-5.4
  Szenario: Ein endgültig gescheiterter Abschluss wird von der Überwachung gemeldet
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» mit gesetzlicher Pflicht bis «31.12.2037»
    Und zum Stapel «S» gehört das verworfene Dokument «B»
    Dann meldet die Überwachung für den Stapel «S» einen offenen Abschluss
    Wenn der Abschluss für den Stapel «S» läuft
    Dann meldet die Überwachung für den Stapel «S» nichts

  @req-5.4
  Szenario: Ein offener Stapel wird nicht gemeldet, ein doppelter Auftrag meldet nach dem Abschluss nichts
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» mit gesetzlicher Pflicht bis «31.12.2037»
    Und zum Stapel «S» gehört das Dokument «B» im Eingangskorb
    Dann meldet die Überwachung für den Stapel «S» nichts
    Wenn «inhaber-urinet» das Dokument «B» des Stapels verwirft
    Und die Aufträge abgearbeitet sind
    Und ein doppelter Abschluss des Stapels «S» nach dem letzten Fehlversuch aufgibt
    Dann ist der Stapel «S» im Status «ABGESCHLOSSEN»
    Und nennt das Stapelprotokoll von «S» keinen gescheiterten Abschluss

  @req-5.4
  Szenario: Ein Abschluss im anderen Mandanten findet den Stapel nicht und ändert nichts
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das archivierte Dokument «A» mit gesetzlicher Pflicht bis «31.12.2037»
    Wenn der Abschluss für den Stapel «S» im Mandanten «vhf-gsk» eingereiht und abgearbeitet wird
    Dann ist der Abschluss im fremden Mandanten nicht erledigt
    Und ist der Stapel «S» im Status «GETRENNT»
    Und liegt das Original von «S» ohne Sperre unter eingang/
    Und liegt unter archiv/ nichts von Stapel «S»

  @req-5.5
  Szenario: Sind alle Dokumente verworfen, löscht das Archiv das Original und protokolliert die Prüfsumme
    Angenommen im Mandanten «urinet» liegt der getrennte Stapel «S»
    Und zum Stapel «S» gehört das verworfene Dokument «B»
    Und zum Stapel «S» gehört das verworfene Dokument «C»
    Wenn der Abschluss für den Stapel «S» läuft
    Dann ist der Stapel «S» im Status «VERWORFEN»
    Und ist der Eingang von Stapel «S» leer
    Und liegt unter archiv/ nichts von Stapel «S»
    Und nennt das Stapelprotokoll von «S» die Prüfsumme und "alle Dokumente verworfen"

  @req-5.6
  Szenario: Das Tages-Manifest enthält das archivierte Original, der Prüflauf findet keine Abweichung
    Angenommen ein eigener Mandant «pl-stapel-a» für den Manifest-Prüflauf
    Und im Mandanten «pl-stapel-a» ist das Stapel-Original «S» am «10.01.2026» um «09:15» archiviert
    Wenn für den Testmandanten das Tages-Manifest bis «10.01.2026» erzeugt wird
    Und der Prüflauf für den Testmandanten läuft
    Dann ist der Prüflauf im Testmandanten abgeschlossen
    Und enthält das Tages-Manifest im Mandanten «pl-stapel-a» das Original von «S» mit seiner Prüfsumme
    Und meldet der Prüflauf im Mandanten «pl-stapel-a» für den Stapel «S» keine Abweichung

  @req-5.6
  Szenario: Der Prüflauf prüft das archivierte Original mit und meldet eine abweichende Prüfsumme
    Angenommen ein eigener Mandant «pl-stapel-b» für den Manifest-Prüflauf
    Und im Mandanten «pl-stapel-b» ist das Stapel-Original «S» am «10.01.2026» um «09:15» archiviert
    Und die gespeicherte Prüfsumme des Stapels «S» wird verfälscht
    Wenn für den Testmandanten das Tages-Manifest bis «10.01.2026» erzeugt wird
    Und der Prüflauf für den Testmandanten läuft
    Dann ist der Prüflauf im Testmandanten abgeschlossen
    Und meldet der Prüflauf im Mandanten «pl-stapel-b» für den Stapel «S» «PRUEFSUMME» und «MANIFEST_PRUEFSUMME»

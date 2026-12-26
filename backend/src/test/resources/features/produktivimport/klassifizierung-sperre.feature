# language: de
@spec-09 @infra-konfigurationsgrenzen-testsetup @infra-einstellungen-rest-testaufraeumen
@infra-klassifizierung-testcleanup
Funktionalität: Abholen, Sperren und Zurückschreiben lokaler Vorschläge
  Das Archiv übermittelt nur notwendige Klassifizierungseingaben und behandelt ein zurückgeschriebenes Ergebnis
  weiterhin als unbestätigten Vorschlag. Die Dokumente sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und die Ausgangsstände der Einstellungen sind gemerkt

  @req-18.3 @req-18.4
  Szenario: Abholung ist begrenzt und eine abgelaufene Sperre wird neu erteilt
    Wenn der Inhaber die Erstklassifizierung auf «lokal-zuerst» setzt
    Angenommen es gibt 5 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Dann enthält die Abholung höchstens fünf Dokumente mit nur Text- und QR-Eingaben
    Wenn das Klassifizierungstoken «mac» nochmals abholt
    Dann ist die Abholung leer
    Wenn die offenen Klassifizierungssperren des Tokens «mac» ablaufen
    Und das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Dann werden die abgelaufenen Dokumente mit neuen Zehn-Minuten-Sperren abgeholt

  @req-18.4
  Szenario: Nach drei abgelaufenen Sperren zeigt der Eingangskorb den Fehlerhinweis
    Wenn der Inhaber die Erstklassifizierung auf «lokal-zuerst» setzt
    Angenommen ein bereitgestelltes Dokument hat drei abgelaufene Klassifizierungssperren
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Dann ist die Abholung leer
    Und kennzeichnet der Eingangskorb das Dokument als lokal gescheitert

  @req-18.5 @req-18.11 @req-18.16
  Szenario: Zurückschreiben protokolliert Kennungen und bestätigt das Dokument nicht
    Wenn der Inhaber die Erstklassifizierung auf «lokal-zuerst» setzt
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» den gültigen Vorschlag zurückschreibt
    Dann bleibt der lokale Vorschlag unbestätigt und ist im Zugriffsprotokoll nur mit Kennungen erfasst

  @req-18.6 @req-18.7
  Szenario: Versionen und Sperre werden vor dem Zurückschreiben geprüft
    Wenn der Inhaber die Erstklassifizierung auf «lokal-zuerst» setzt
    Angenommen es gibt 1 bereitgestellte Klassifizierungsdokumente
    Und das Klassifizierungstoken «mac» ist ausgestellt
    Wenn das Klassifizierungstoken «mac» die bereitgestellten Dokumente abholt
    Und das Klassifizierungstoken «mac» mit veralteter Promptversion zurückschreibt
    Dann antwortet der Klassifizierungs-Endpunkt mit 409 «VERSION_ABWEICHEND»
    Und ist kein lokaler Vorschlag gespeichert
    Wenn die Klassifizierungssperre des Tokens «mac» abgelaufen ist
    Dann antwortet der Klassifizierungs-Endpunkt mit 409 «SPERRE_UNGUELTIG»
    Und ist kein lokaler Vorschlag gespeichert

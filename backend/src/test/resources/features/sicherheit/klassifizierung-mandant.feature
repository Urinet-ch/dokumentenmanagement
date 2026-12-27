# language: de
@spec-13 @infra-konfigurationsgrenzen-testsetup @infra-einstellungen-rest-testaufraeumen
@infra-klassifizierung-testcleanup
Funktionalität: Mandantengrenze für Klassifizierungstoken
  Die Laufzeitprüfung verwendet synthetische Dokumente und echte Testrollen und -mandanten.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und die Ausgangsstände der Einstellungen sind gemerkt

  @req-5.2 @mf-47
  Szenario: Ein Klassifizierungstoken erhält keine fremden Dokumentdaten über die allgemeine API
    Angenommen ein Dokument liegt nur im Mandanten «urinet»
    Und das Klassifizierungstoken «vhf» ist im Mandanten «vhf-gsk» ausgestellt
    Wenn das Klassifizierungstoken «vhf» die fremde Dokument-ID anfordert
    Dann werden fremde und unbekannte Dokument-IDs gleich abgewiesen

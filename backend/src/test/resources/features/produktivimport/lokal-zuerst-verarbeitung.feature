# language: de
@spec-09 @infra-konfigurationsgrenzen-testsetup @infra-einstellungen-rest-testaufraeumen
Funktionalität: Erstklassifizierung nach dem Mandantenmodus
  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und die Ausgangsstände der Einstellungen sind gemerkt
    Und die Verarbeitung ist bereit

  @req-18.2
  Szenario: Lokal zuerst stellt den Upload ohne automatischen KI-Auftrag bereit
    Wenn der Inhaber die Erstklassifizierung auf «lokal-zuerst» setzt
    Angenommen ein Dokument mit einem digitalen PDF «synthetischer Upload lokal zuerst»
    Wenn der Worker die Aufträge bearbeitet
    Dann für das Dokument lief kein Auftrag «KI_VORSCHLAG»
    Und ist das Dokument ohne Vorschlag lokal bereitgestellt

  @req-18.19
  Szenario: Online behält den bisherigen KI-Verarbeitungspfad
    Wenn der Inhaber die Erstklassifizierung auf «online» setzt
    Angenommen ein Dokument mit einem digitalen PDF «synthetischer Upload online»
    Wenn der Worker die Aufträge bearbeitet
    Dann für das Dokument lief genau ein Auftrag «KI_VORSCHLAG»

# language: de
@spec-11 @infra-steuermappe-testsetup
Funktionalität: Asynchrone PDF-Mappe
  Die Mappe enthält nur archivierte PDF/A-Dateien, wird im Hintergrund erstellt und bleibt
  mandantengebunden sowie zeitlich begrenzt abrufbar.
  Ein fremder Mandanten-Header beim Anfordern beeinflusst den Mandanten aus dem Token nicht.
  Der Teilnachweis zu 5.5 belegt die Mappe; die Behandlung aller Steuer-Artefakte nach OD-8 bleibt offen.

  @teilnachweis-5.5 @req-6.1 @req-6.2 @req-6.3 @req-6.5 @infra-steuermappe-freigabe-test
  @req-8.1 @req-8.2 @req-8.4 @req-9.1 @infra-mandant-bericht-planung-testaufraeumen
  Szenario: Sortierte Mappe mit Inhaltsverzeichnis und Mail ohne Dokumentinhalte
    Angenommen ein anderer bestätigter Beleg für 2026 existiert
    Und folgende synthetische Belege sind vorhanden:
      | dokument       | datum      | code        | kategorie                   | betrag | markierungsstatus | dokumentstatus | steuerjahrversatz |
      | belegg-a       | 2026-03-01 | A1          | Kategorie A                 | 1.00   | BESTAETIGT        | ARCHIVIERT     | 0                 |
      | belegg-a       | 2026-03-01 | Z           | Kategorie Z                 | 2.00   | BESTAETIGT        | ARCHIVIERT     | 0                 |
      | belegg-a       | 2026-03-01 | JAHR_FOLGE  | Andere Jahreskategorie      | 99.00  | BESTAETIGT        | ARCHIVIERT     | 1                 |
      | belegg-a-spaet | 2026-03-02 | A1          | Kategorie A später          | 1.50   | BESTAETIGT        | ARCHIVIERT     | 0                 |
      | belegg-b       | 2026-03-03 | B           | Kategorie B                 | 3.00   | BESTAETIGT        | ARCHIVIERT     | 0                 |
      | belegg-c       | 2026-03-04 | C           | Nicht bestätigte Kategorie  | 4.00   | VORGESCHLAGEN     | ARCHIVIERT     | 0                 |
      | belegg-d       | 2026-03-05 | D           | Nicht archivierte Kategorie | 5.00   | BESTAETIGT        | VERARBEITUNG   | 0                 |
    Wenn der Inhaber die PDF-Mappe für das isolierte Testjahr anfordert und der Worker sie verarbeitet
    Dann enthält die fertige Mappe 3 Dokumente und 4 Seiten
    Und die Mappe gehört trotz fremdem Header zum Mandanten des Tokens
    Und das Inhaltsverzeichnis ist nach Kategorie sortiert und zeigt beide Markierungen
    Und nicht bestätigte und nicht archivierte Belege fehlen
    Und die Benachrichtigung enthält nur Export-ID und Link

  @req-6.5 @req-9.2 @infra-steuermappe-freigabe-test
  Szenario: Fremder Mandant erhält keine Mappe
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Wenn der Inhaber des Mandanten «vhf-gsk» die Mappe abfragt
    Dann wird die Mappe mit 404 verborgen

  @req-6.1 @req-6.5 @infra-steuermappe-freigabe-test
  Szenario: Ein fremder Testauftrag blockiert die Mappe nicht
    Angenommen ein anderer Testauftrag wartet in der Auftragsschlange
    Und eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Dann ist der andere Testauftrag unverändert offen

  @teilnachweis-5.5 @req-6.5 @infra-steuermappe-freigabe-test
  Szenario: Download nach 24 Stunden ist gesperrt
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Und die Abruffrist der Mappe ist abgelaufen
    Dann ist der Status «ABGELAUFEN» und der Download mit 404 gesperrt

  @req-6.1 @req-10.1 @infra-steuermappe-freigabe-test
  Szenario: Mappenauftrag und Download protokollieren die tatsächlich enthaltenen Quellen
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Und ein weiterer bestätigter Beleg wird nach der Erstellung hinzugefügt
    Wenn der Inhaber die fertige Mappe erneut herunterlädt
    Dann sind Auftrag und Download mit den ursprünglichen Quellen protokolliert

  @req-6.1 @teilnachweis-10.2 @infra-steuermappe-freigabe-test
  Szenario: Bei einem Protokollfehler wird die Mappe nicht heruntergeladen
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Und das Zugriffsprotokoll ist nicht schreibbar
    Wenn der Inhaber die fertige Mappe herunterzuladen versucht
    Dann wird der Download ohne PDF mit 500 abgewiesen

  @req-6.1 @teilnachweis-10.1 @infra-steuermappe-freigabe-test
  Szenario: Eine ältere Mappe ohne Quellenliste wird nicht heruntergeladen
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Und die Quellenliste der Mappe fehlt
    Wenn der Inhaber die fertige Mappe herunterzuladen versucht
    Dann wird der Download ohne PDF mit 500 abgewiesen

  @req-6.5 @req-8.3 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten @infra-steuermappe-freigabe-test
  Szenario: Treuhänder nutzt A34 für genau das freigegebene Steuerjahr
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Und der Inhaber hat dem Treuhänder das isolierte Steuerjahr freigegeben
    Wenn der Treuhänder die Mappe mit A34 für das isolierte Steuerjahr nutzt
    Dann ist die Mappe nur für das freigegebene Jahr erreichbar

  @req-6.5 @req-8.2 @req-8.3 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  @infra-steuermappe-freigabe-test
  Szenario: Die aktuelle Dokumentsicht gilt bei Status und Download einer fertigen PDF-Mappe
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Und der Inhaber hat dem Treuhänder das isolierte Steuerjahr freigegeben
    Und die Bestätigung eines Dokuments der fertigen Mappe wird zurückgesetzt
    Wenn der Treuhänder die fertige Mappe herunterzuladen versucht
    Dann wird die Mappe für den Treuhänder ohne PDF verweigert
    Und beide Statusabfragen verweigern dem Treuhänder die Mappe ohne Kennzahlen
    Wenn der Inhaber die fertige Mappe herunterlädt
    Dann erhält der Inhaber die Mappe mit der Quelle

  @req-6.5 @req-8.3 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  @infra-steuermappe-freigabe-test
  Szenario: Eine fertige Mappe bleibt nach geänderter und abgelehnter Markierung abrufbar
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Und der Inhaber hat dem Treuhänder das isolierte Steuerjahr freigegeben
    Und die Steuermarkierung der fertigen Mappe wird geändert und abgelehnt
    Wenn der Treuhänder die fertige Mappe herunterlädt
    Dann ist die Mappe für den Treuhänder mit Jahresfreigabe weiterhin abrufbar

  @req-6.5 @req-8.3 @infra-steuermappe-freigabe-test
  Szenario: Treuhänder ohne Jahresfreigabe erhält bei Status und Download 404
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Wenn der Treuhänder ohne gültige Jahresfreigabe die Mappe anfordert und abfragt
    Dann werden alle Mappe-Zugriffe mit VERWEIGERT abgewiesen

  @req-6.5 @req-8.3 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten @infra-steuermappe-freigabe-test
  Szenario: Widerrufene Jahresfreigabe sperrt die Mappe und wird protokolliert
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Und der Inhaber hat die Jahresfreigabe für das isolierte Steuerjahr widerrufen
    Wenn der Treuhänder ohne gültige Jahresfreigabe die Mappe anfordert und abfragt
    Dann werden alle Mappe-Zugriffe mit VERWEIGERT abgewiesen

  @req-6.5 @infra-steuermappe-freigabe-test
  Szenario: Mitarbeiter und Geschäftsstelle erhalten für bekannte und unbekannte Mappen 403
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Dann sind Anforderung, Status und Download für die anderen Rollen verboten

  @req-6.1 @req-6.5 @req-8.1 @req-8.4 @req-8.5 @infra-steuermappe-freigabe-test @infra-mandant-bericht-planung-testaufraeumen
  Szenario: Personalunterlagen in der Mappe und Zugriff anderer Rollen
    Angenommen ein bestätigtes PERSONAL-Dokument mit Steuermarkierung liegt vor
    Wenn der Inhaber die PDF-Mappe für das isolierte Testjahr anfordert und der Worker sie verarbeitet
    Dann enthält die fertige Mappe die PERSONAL-Unterlage des berechtigten Inhabers
    Und Mitarbeiter und Geschäftsstelle erhalten keinen Mappen- oder Summenzugriff
    Und der Zugriff auf die PERSONAL-Datei folgt dem Dokumentrecht

  @req-6.4
  Szenariogrundriss: Jede Betriebsgrenze bricht kontrolliert ab
    Wenn die Grenze «<grenze>» überschritten wird
    Dann wird der Auftrag kontrolliert mit «<grund>» abgebrochen
    Beispiele:
      | grenze       | grund        |
      | DOKUMENTE    | DOKUMENTE    |
      | SEITEN       | SEITEN       |
      | EINGABEDATEI | EINGABEDATEI |
      | EINGABEN     | EINGABEN     |
      | AUSGABE      | AUSGABE      |

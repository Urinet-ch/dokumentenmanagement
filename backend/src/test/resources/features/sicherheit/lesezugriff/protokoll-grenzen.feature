# language: de
@spec-15
Funktionalität: Protokoll und Grenzen für Lese-Tokens (Aufgaben 50.4, 50.5 und 51.4)
  Jedes Anzeigen und Herunterladen über ein Lese-Token steht wie bei Benutzern im Zugriffsprotokoll, jede Suche als
  «SUCHEN» nur mit Modus, Seite und Trefferzahl (OD-7). Ohne Protokolleintrag gibt es keine Antwort. Anfragen, Suchen
  und gleichzeitige Streams sind je Token begrenzt wie bei den Lese-Schlüsseln der Webseiten-Schnittstelle (OD-12); die
  Szenarien laufen mit den kleinen Testwerten des Profils test (Anfragen Spitze 40, Suche Spitze 6, 2 Streams je Token)
  und einem Stream-Leerlauf von 60 s: Ein Platz, der binnen 2 s frei wird, belegt die sofortige Freigabe.
  Alle Dokumente, Dateien und Tokens sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und für «urinet» gibt es das Lese-Token «mac»
    Und im Mandanten «urinet» liegen für das Lese-Token diese Dokumente:
      | name      | vertraulichkeit | bestaetigt | erfasser       | person | status     | dateien       |
      | P_NORMAL  | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa,original |
      | P_INTERN  | INTERN          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa          |
      | P_EINGANG | PERSONAL        | nein       | inhaber-urinet |        | EINGANGSKORB | original    |

  @req-6.1
  @req-6.2
  Szenario: Tailnet-Login bei Abrufen zuordnen
    Wenn das Lese-Token «mac» mit Tailnet-Login «probe@example.invalid» «P_NORMAL» abruft
    Dann stehen die Tailnet-Abrufe des Lese-Tokens «mac» in «urinet» mit Login «probe@example.invalid» im Protokoll
    Wenn das Lese-Token «mac» ohne Tailnet-Login «P_NORMAL» abruft
    Dann stehen die Tailnet-Abrufe des Lese-Tokens «mac» in «urinet» auch ohne Login im Protokoll

  @req-8.1 @req-6.1
  Szenario: Zuordnung nur mit eindeutigem Zugangsweg und Login
    Wenn das Lese-Token «mac» mit mehrdeutigem Tailnet-Login «P_NORMAL» abruft
    Dann stehen die Tailnet-Abrufe des Lese-Tokens «mac» in «urinet» auch ohne Login im Protokoll
    Wenn das Lese-Token «mac» mit Login ohne Zugangsweg die Dokumentarten liest
    Dann steht die Ablehnung des Lese-Tokens «mac» in «urinet» ohne Tailnet-Login im Protokoll

  @req-6.1
  Szenario: Anzeigen und Herunterladen stehen mit Token-Kennung, Dokument und IP im Protokoll
    Wenn das Lese-Token «mac» die Metadaten von «P_INTERN» von der Adresse «192.0.2.41» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 200
    Wenn das Lese-Token «mac» die Datei von «P_NORMAL» von der Adresse «192.0.2.41» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A P_NORMAL» ohne Object-Storage-Adresse
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 1 Eintrag/Einträge «ANZEIGEN» für «P_INTERN»
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 1 Eintrag/Einträge «HERUNTERLADEN» für «P_NORMAL»
    Und ist jeder Eintrag des Lese-Tokens «mac» im Zugriffsprotokoll von «urinet» ohne Rolle und mit IP-Spalte
    Und sind die Anzeige- und Datei-Einträge des Lese-Tokens «mac» in «urinet» mit Adresse «192.0.2.41» protokolliert

  @req-6.1 @req-6.2 @req-3.7
  Szenario: Lässt sich das Protokoll nicht schreiben, erhält das Lese-Token weder Treffer noch Metadaten noch Datei
    Angenommen im Schema von «urinet» scheitert jeder neue Eintrag ins Zugriffsprotokoll beim Festschreiben
    Wenn das Lese-Token «mac» die Dokumente sucht mit «q=Probebeleg»
    Dann antwortet das Archiv dem Lese-Token mit Status 500 und Fehlercode «INTERNER_FEHLER»
    Wenn das Lese-Token «mac» die Metadaten von «P_NORMAL» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 500 und Fehlercode «INTERNER_FEHLER»
    Wenn das Lese-Token «mac» die Datei von «P_NORMAL» mit «» holt
    Dann antwortet das Archiv dem Lese-Token mit Status 500 und Fehlercode «INTERNER_FEHLER»
    Wenn das Lese-Token «mac» die Kontakte mit Suche «Partner» sucht
    Dann antwortet das Archiv dem Lese-Token mit Status 500 und Fehlercode «INTERNER_FEHLER»
    Und belegen die Lese-Tokens nach höchstens 2 Sekunden noch 0 Plätze für Streams

  @req-6.2
  Szenario: Jede Suche des Lese-Tokens steht als SUCHEN ohne Suchbegriff und Filterwerte im Protokoll
    Wenn das Lese-Token «mac» die Dokumente von der Adresse «192.0.2.42» sucht mit «q=Probebeleg&status=ARCHIVIERT&groesse=1&seite=1»
    Dann antwortet das Archiv dem Lese-Token mit Status 200
    Und steht zuletzt für das Lese-Token «mac» im Zugriffsprotokoll von «urinet» «SUCHEN» mit Modus «volltext», Seite 1, 1 Treffern und der Adresse «192.0.2.42», ohne Suchbegriff und Filterwerte
    Wenn das Lese-Token «mac» die Dokumente von der Adresse «192.0.2.42» sucht mit «status=VERWORFEN»
    Dann steht zuletzt für das Lese-Token «mac» im Zugriffsprotokoll von «urinet» «SUCHEN» mit Modus «volltext», Seite 0, 0 Treffern und der Adresse «192.0.2.42», ohne Suchbegriff und Filterwerte
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 2 Eintrag/Einträge «SUCHEN» ohne Dokument
    Wenn das Lese-Token «mac» die Dokumente sucht mit «groesse=101»
    Dann antwortet das Archiv dem Lese-Token mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 2 Eintrag/Einträge «SUCHEN» ohne Dokument
    Wenn «inhaber-urinet» die Dokumente 2 Mal sucht
    Dann hat das Zugriffsprotokoll von «urinet» keinen Eintrag «SUCHEN» eines Benutzers

  @req-6.4
  Szenario: Der Inhaber filtert das Zugriffsprotokoll nach dem Lese-Token
    Angenommen für «urinet» gibt es das Lese-Token «zweites»
    Wenn das Lese-Token «mac» die Dokumente sucht mit «q=Probebeleg»
    Und das Lese-Token «mac» die Metadaten von «P_NORMAL» liest
    Und das Lese-Token «mac» die Datei von «P_NORMAL» mit «» holt
    Und das Lese-Token «zweites» die Dokumente sucht mit «»
    Und «inhaber-urinet» das Zugriffsprotokoll nach dem Lese-Token «mac» filtert
    Dann enthält die Protokollseite nur Einträge des Lese-Tokens «mac» mit den Aktionen «SUCHEN, ANZEIGEN, HERUNTERLADEN»
    Wenn «inhaber-urinet» das Zugriffsprotokoll nach dem Lese-Token «mac» und der Aktion «SUCHEN» filtert
    Dann enthält die Protokollseite nur Einträge des Lese-Tokens «mac» mit den Aktionen «SUCHEN»

  @req-7.1 @req-3.1
  Szenario: Die Suche hat je Lese-Token die strengere Grenze der Webseiten-Suche
    Angenommen für «urinet» gibt es das Lese-Token «zweites»
    Wenn das Lese-Token «mac» die Dokumente sucht, bis eine Anfrage abgelehnt wird
    Dann wurde die erste Anfrage des Lese-Tokens zwischen der 7. und der 8. abgelehnt
    Und ist die Ablehnung 429 «ZU_VIELE_ANFRAGEN» mit «Retry-After» und dem Grund «SUCHE», ohne das Token zu nennen
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» so viele Einträge «SUCHEN» wie angenommene Suchen
    Und zählt die Kennzahl der Lese-Token-Grenzen für «SUCHE» mindestens 1, nur mit dem Grund als Tag
    Wenn das Lese-Token «mac» die Metadaten von «P_NORMAL» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 200
    Wenn das Lese-Token «zweites» die Dokumente sucht mit «q=Probebeleg»
    Dann antwortet das Archiv dem Lese-Token mit Status 200
    Wenn «inhaber-urinet» die Dokumente 10 Mal sucht

  @req-7.1
  Szenario: Verweigerungen haben eine eigene Grenze je Lese-Token
    Angenommen für «urinet» gibt es das Lese-Token «zweites»
    Wenn das Lese-Token «mac» die Metadaten von «P_NORMAL» 12 Mal erfolgreich liest
    Wenn das Lese-Token «mac» zehnmal abgewiesen wird und eine weitere Verweigerung auslöst
    Dann ist die Ablehnung 429 «ZU_VIELE_ANFRAGEN» mit «Retry-After» und dem Grund «ANFRAGEN», ohne das Token zu nennen
    Wenn das Lese-Token «mac» erneut einen nicht erlaubten Endpunkt liest
    Dann ist die Ablehnung 429 «ZU_VIELE_ANFRAGEN» mit «Retry-After» und dem Grund «ANFRAGEN», ohne das Token zu nennen
    Und sind für das Lese-Token «mac» in «urinet» 12 Verweigerungen protokolliert
    Und zählt die Kennzahl der Verweigerungsgrenze mindestens 1 ohne Tags
    Wenn das Lese-Token «mac» die Metadaten von «P_NORMAL» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 200
    Wenn das Lese-Token «zweites» einen nicht erlaubten Endpunkt liest
    Dann antwortet das Archiv dem Lese-Token mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Und erhält «inhaber-urinet» für 12 unbekannte Dokumente weiterhin 404

  @req-7.1
  Szenario: Alle Anfragen eines Lese-Tokens sind wie die Lese-Anfragen eines Webseiten-Schlüssels begrenzt
    Angenommen für «urinet» gibt es das Lese-Token «zweites»
    Wenn das Lese-Token «mac» die Metadaten von «P_NORMAL» liest, bis eine Anfrage abgelehnt wird
    Dann wurde die erste Anfrage des Lese-Tokens zwischen der 41. und der 44. abgelehnt
    Und ist die Ablehnung 429 «ZU_VIELE_ANFRAGEN» mit «Retry-After» und dem Grund «ANFRAGEN», ohne das Token zu nennen
    Und zählt die Kennzahl der Lese-Token-Grenzen für «ANFRAGEN» mindestens 1, nur mit dem Grund als Tag
    Wenn das Lese-Token «zweites» die Metadaten von «P_NORMAL» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 200

  @req-7.2 @req-3.5
  Szenario: Je Lese-Token laufen höchstens 2 Streams, der dritte wird ohne Protokoll mit 429 abgewiesen
    Angenommen für «urinet» gibt es das Lese-Token «zweites»
    Und «P_INTERN» hat eine Datei von 32 MB
    Wenn das Lese-Token «mac» einen Stream für «P_INTERN» öffnet und nur den Anfang liest
    Dann liefert der Stream des Lese-Tokens Status 200
    Wenn das Lese-Token «mac» einen Stream für «P_INTERN» öffnet und nur den Anfang liest
    Dann liefert der Stream des Lese-Tokens Status 200
    Wenn das Lese-Token «mac» einen Stream für «P_INTERN» öffnet und nur den Anfang liest
    Dann lehnt der Stream des Lese-Tokens mit 429 «ZU_VIELE_ANFRAGEN», Retry-After 5 und dem Grund «LAEUFT» ab
    Und hat das Zugriffsprotokoll von «urinet» für das Lese-Token «mac» 2 Eintrag/Einträge «HERUNTERLADEN» für «P_INTERN»
    Und belegen die Lese-Tokens nach höchstens 1 Sekunden noch 2 Plätze für Streams
    Und zählt die Kennzahl der Lese-Token-Grenzen für «LAEUFT» mindestens 1, nur mit dem Grund als Tag
    Wenn das Lese-Token «zweites» einen Stream für «P_INTERN» öffnet und nur den Anfang liest
    Dann liefert der Stream des Lese-Tokens Status 200
    Wenn der Client den ersten offenen Stream des Lese-Tokens schliesst
    Dann belegen die Lese-Tokens nach höchstens 2 Sekunden noch 2 Plätze für Streams
    Wenn das Lese-Token «mac» einen Stream für «P_INTERN» öffnet und nur den Anfang liest
    Dann liefert der Stream des Lese-Tokens Status 200

  @req-7.3
  Szenario: Je Suchseite gelten die bestehenden Obergrenzen
    Wenn das Lese-Token «mac» die Dokumente sucht mit «groesse=100»
    Dann antwortet das Archiv dem Lese-Token mit Status 200
    Wenn das Lese-Token «mac» die Dokumente sucht mit «groesse=101»
    Dann antwortet das Archiv dem Lese-Token mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn das Lese-Token «mac» die Dokumente sucht mit «modus=hybrid&q=Probebeleg&seite=1»
    Dann antwortet das Archiv dem Lese-Token mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn das Lese-Token «mac» die Dokumente sucht mit «modus=hybrid&q=Probebeleg&groesse=50»
    Dann antwortet das Archiv dem Lese-Token mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»

  @req-7.5
  Szenario: Ein Abrufhinweis wird ab fünf verschiedenen Dokumenten einmal vorgemerkt
    Angenommen im Mandanten «urinet» liegen für das Lese-Token diese Dokumente:
      | name     | vertraulichkeit | bestaetigt | erfasser       | person | status     | dateien |
      | LEE_1    | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa    |
      | LEE_2    | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa    |
      | LEE_3    | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa    |
      | LEE_4    | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa    |
      | LEE_5    | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa    |
      | LEE_6    | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa    |
    Wenn das Lese-Token «mac» die Datei von «LEE_1» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A LEE_1» ohne Object-Storage-Adresse
    Wenn das Lese-Token «mac» die Datei von «LEE_2» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A LEE_2» ohne Object-Storage-Adresse
    Wenn das Lese-Token «mac» die Datei von «LEE_3» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A LEE_3» ohne Object-Storage-Adresse
    Wenn das Lese-Token «mac» die Datei von «LEE_4» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A LEE_4» ohne Object-Storage-Adresse
    Wenn das Lese-Token «mac» die Datei von «LEE_1» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A LEE_1» ohne Object-Storage-Adresse
    Und ist für das Lese-Token «mac» kein Abrufhinweis vorgemerkt
    Wenn das Lese-Token «mac» die Datei von «LEE_5» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A LEE_5» ohne Object-Storage-Adresse
    Und ist für das Lese-Token «mac» ein Abrufhinweis vorgemerkt
    Wenn das Lese-Token «mac» die Datei von «LEE_6» mit «» holt
    Dann erhält das Lese-Token den Datei-Stream «PDF/A LEE_6» ohne Object-Storage-Adresse
    Und ist für das Lese-Token «mac» ein Abrufhinweis vorgemerkt

  @req-7.4 @infra-lese-token-pruefgrenze-testaufraeumen
  Szenario: Fehlgeschlagene Prüfungen von Lese-Tokens werden je Quelle gedrosselt
    Angenommen die Schlüsselprüfung lässt je Quelle 10 Fehlversuche in Folge zu und füllt sich kaum nach
    Wenn 10 unbekannte Lese-Tokens von der Quelle «192.0.2.151» die Dokumente suchen
    Dann werden alle unbekannten Lese-Tokens mit 401 «NICHT_ANGEMELDET» abgelehnt
    Wenn ein weiteres unbekanntes Lese-Token von der Quelle «192.0.2.151» die Dokumente sucht
    Dann wird die Schlüsselprüfung für das Lese-Token mit 429 und dem Grund «SCHLUESSELPRUEFUNG» abgelehnt
    Wenn das Lese-Token «mac» die Dokumente von der Adresse «198.51.100.151» sucht mit «»
    Dann antwortet das Archiv dem Lese-Token mit Status 200

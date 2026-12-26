# language: de
@spec-03
Funktionalität: Mandantentrennung bei Quellläufen und Jahreszuordnung
  Alle Dokumente sind synthetisch.

  @req-1.4 @req-9.1 @kbisolation-vorschlag
  Szenario: Import-Token und Vorschlag verwenden den jeweiligen Mandanten
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Dann bleiben Vorschläge mit Import-Token beim jeweiligen Mandanten

  @req-1.4 @req-9.1 @infra-quellenregister-testaufraeumen
  Szenario: Ein Quelllauf gehört zum Mandanten des Import-Tokens
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und ein Werkzeug von «urinet» hat ein Token vom Scope «import»
    Wenn das Werkzeug einen Lauf «ECHT» der Quelle «drive» startet
    Dann antwortet das Quellenregister mit Status 201
    Und bleiben Quellen und Läufe von urinet für vhf-gsk unbekannt
    Angenommen ein Werkzeug von «vhf-gsk» hat ein Token vom Scope «import»
    Wenn das Werkzeug die Datei «V» in den Lauf hochlädt
    Dann lehnt das Archiv den Upload in den Quelllauf mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG» ab
    Angenommen ein Werkzeug von «urinet» hat ein Token vom Scope «import»
    Wenn das Werkzeug die Datei «V» mit gültigem Vorschlag in den Lauf hochlädt
    Dann ist die Datei im Upload «NEU»
    Und ist der Vorschlag im Upload angenommen
    Wenn das Werkzeug den Lauf mit 0 übersprungenen Dateien abschliesst
    Dann antwortet das Quellenregister mit Status 200
    Und hat der Lauf die Zähler gefunden 1, neu 1, Dublette nach Prüfsumme 0, übersprungen 0, Fehler 0, und sie gehen auf

  @req-1.4 @req-9.1
  Szenario: Die Jahreszuordnung folgt der Regel des jeweiligen Mandanten
    Angenommen die Archivierung ist bereit
    Und im Mandanten «urinet» liegt das Dokument «JAHR_A» im Status «EINGANGSKORB», erfasst von «inhaber-urinet»
    Und im Mandanten «vhf-gsk» liegt das Dokument «JAHR_B» im Status «EINGANGSKORB», erfasst von «geschaeftsstelle-vhf-gsk»
    Wenn «inhaber-urinet» das Dokument «JAHR_A» so bestätigt:
      | art            | QUITTUNG   |
      | titel          | Probe A    |
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2028       |
      | richtung       | AUSGABE    |
      | betrag         | 12.00      |
      | waehrung       | CHF        |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «JAHR_A» diese Werte:
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2026       |
    Wenn «geschaeftsstelle-vhf-gsk» das Dokument «JAHR_B» so bestätigt:
      | art            | SONSTIGES  |
      | titel          | Probe B    |
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2028       |
    Dann meldet das Archiv Status 202
    Und hat das Dokument «JAHR_B» diese Werte:
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2028       |
    Und hat das Dokument «JAHR_A» diese Werte:
      | datum          | 2026-03-10 |
      | geschaeftsjahr | 2026       |

  @req-1.4 @req-9.1 @lokaler-vorschlag
  Szenario: Lokale Korrekturen zählen nur für den eigenen Mandanten
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit
    Und die Zähler der Korrekturquote sind abgelesen
    Und die lokale Korrekturquote für «vhf-gsk» und Feld «titel» ist abgelesen
    Und der Partner «Muster Bürobedarf AG» ist als Kontakt mit der IBAN «CH4431999123000889012» erfasst
    Und der Beleg «A» als digitales PDF mit «Muster Buerobedarf AG» und «IBAN CH44 3199 9123 0008 8901 2»
    Und der Beleg «A» hat einen lokalen Vorschlag
    Und der Worker die Aufträge bearbeitet
    Wenn «inhaber-urinet» den Beleg «A» mit dem Titel «Lernprobe Bueromaterial» und der Vertraulichkeit «INTERN» bestätigt
    Dann die lokale Korrekturquote zählt für «titel» 1 Bestätigung und 1 Korrektur
    Und die lokale Korrekturquote für «vhf-gsk» und Feld «titel» bleibt unverändert
    Und «ki_beispiel» enthält keine Zeile für den Beleg «A»

  @req-1.4 @req-9.1 @qr-mandanten-isolation
  Szenario: QR-Konto und Referenz ergeben nur innerhalb desselben Mandanten eine Dublette
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit
    Wenn zwei Belege mit demselben Swiss QR Code über CHF 310.00 am 2026-05-04 und am 2026-05-04 verarbeitet werden
    Dann legt das Archiv für beide Belege eine sichere Dublette mit der Regel QR_KONTO_REFERENZ an
    Und derselbe QR-Code im anderen Mandanten erzeugt keine mandantenübergreifende Dublette

  @req-1.4 @req-9.1 @isolation-123e
  Szenario: Lese-Tokens werden im Mandanten des Inhabers ausgestellt und verwaltet
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und im Benutzerverzeichnis von «urinet» steht «inhaber-urinet» zuletzt als «inhaber-urinet» mit Rolle «INHABER»
    Und im Benutzerverzeichnis von «vhf-gsk» steht «inhaber-vhf-gsk» zuletzt als «inhaber-vhf-gsk» mit Rolle «INHABER»
    Wenn «inhaber-urinet» das Lese-Token «lesen-urinet» mit Ablauf «morgen» und Bestätigung true anlegt
    Dann enthält die Antwort das Token «lesen-urinet» genau dieses eine Mal, nicht zwischenspeicherbar
    Und das Lese-Token «lesen-urinet» ist dem Inhaber «inhaber-urinet» zugeordnet und nur als Prüfwert gespeichert
    Wenn «inhaber-vhf-gsk» das Lese-Token «lesen-vhf-gsk» mit Ablauf «morgen» und Bestätigung true anlegt
    Dann enthält die Antwort das Token «lesen-vhf-gsk» genau dieses eine Mal, nicht zwischenspeicherbar
    Und das Lese-Token «lesen-vhf-gsk» ist dem Inhaber «inhaber-vhf-gsk» zugeordnet und nur als Prüfwert gespeichert
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann die Lese-Token-Liste enthält «lesen-urinet» mit Halter «inhaber-urinet» und ohne Geheimnis
    Und enthält die Liste das Token «lesen-vhf-gsk» nicht
    Wenn «inhaber-vhf-gsk» das Token «lesen-urinet» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Und ist die Token-Ablehnung wie bei einer unbekannten ID
    Wenn «inhaber-vhf-gsk» die Tokens auflistet
    Dann die Lese-Token-Liste enthält «lesen-vhf-gsk» mit Halter «inhaber-vhf-gsk» und ohne Geheimnis
    Und enthält die Liste das Token «lesen-urinet» nicht
    Wenn «inhaber-urinet» das Token «lesen-vhf-gsk» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Und ist die Token-Ablehnung wie bei einer unbekannten ID
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann die Lese-Token-Liste enthält «lesen-urinet» mit Halter «inhaber-urinet» und ohne Geheimnis
    Wenn «inhaber-urinet» das Token «lesen-urinet» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Und das Lese-Token «lesen-urinet» hat im Protokoll von «urinet» die Aktion «SCHLUESSEL_WIDERRUF» mit Halter und Ablauf
    Wenn «inhaber-vhf-gsk» das Token «lesen-vhf-gsk» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Und das Lese-Token «lesen-vhf-gsk» hat im Protokoll von «vhf-gsk» die Aktion «SCHLUESSEL_WIDERRUF» mit Halter und Ablauf

  @req-1.4 @req-9.1 @infra-zugang-testdaten @isolation-123e
  Szenario: Die Zugangseinstellung ist nur im Betreiber-Mandanten lesbar
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und der Stand des Zugriffsprotokolls von «vhf-gsk» ist gemerkt
    Wenn «inhaber-vhf-gsk» die Zugangseinstellung abfragt
    Dann ist die Zugangsantwort HTTP 403 mit Fehlercode «NICHT_ERLAUBT»
    Und das Zugriffsprotokoll von «vhf-gsk» hat genau einen neuen Eintrag:
      | benutzer        | rolle   | aktion     | dokument | ip             | grund | fehlercode   |
      | inhaber-vhf-gsk | INHABER | VERWEIGERT |          | QUELLADRESSE   | A14   | NICHT_ERLAUBT |
    Wenn «inhaber-urinet» die Zugangseinstellung abfragt
    Dann ist der Zugangszustand «nurTailnet» «false» und «ausnahmeWebseiten» «true»

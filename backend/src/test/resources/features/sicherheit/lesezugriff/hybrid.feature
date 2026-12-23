# language: de
@spec-15
Funktionalität: Hybride Suche per Lese-Token (Aufgaben 50.1 und 50.4)
  Ein Lese-Token sucht auch im Modus «hybrid» (OD-4), mit der Sicht der Rolle «inhaber» im Mandanten des Tokens.
  Embedding-Modell und Reranker sind WireMocks wie in der Hybridsuche (Spec 02); jeder Aufruf steht wie bei Benutzern
  mit Zweck SUCHE in «ki_verbrauch». Alle Daten sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und die Hybridsuche ist bereit
    Und für «urinet» gibt es das Lese-Token «mac»

  @req-3.1 @req-4.2 @req-10.1 @req-6.2
  Szenario: Das Lese-Token findet hybrid dieselben Dokumente wie der Inhaber, verbucht den Verbrauch und protokolliert die Suche
    Angenommen im Mandanten «urinet» liegen diese Hybrid-Dokumente:
      | name       | art          | text                   | abschnitte | vertraulichkeit | person             |
      | H_POLICE   | VERSICHERUNG | Police UVG Prämie 2026 | 0.1@1-1    | NORMAL          |                    |
      | H_PERSONAL | VERSICHERUNG | Police Lohn Prämie     | 0.2@1-1    | PERSONAL        | mitarbeiter-urinet |
    Wenn das Lese-Token «mac» hybrid sucht mit:
      | q | Unfallversicherung |
    Dann ist die Hybridsuche nicht degradiert
    Und enthält die Hybridsuche genau diese Treffer:
      | name       | fundstelle |
      | H_POLICE   | 1/1-1      |
      | H_PERSONAL | 1/1-1      |
    Und hält «ki_verbrauch» im Mandanten «urinet» je eine Zeile «SUCHE» für das Embedding-Modell und den Reranker fest
    Und hält «ki_verbrauch» im Mandanten «vhf-gsk» keine neue Zeile fest
    Und steht zuletzt für das Lese-Token «mac» im Zugriffsprotokoll von «urinet» «SUCHEN» mit Modus «hybrid», Seite 0 und 2 Treffern, ohne «Unfallversicherung»

  @req-4.1 @req-4.3 @req-3.1
  Szenario: Verworfene und fremde Dokumente bleiben in Treffern, Facetten, Auszügen und beim Reranker verborgen
    Aufgabe 51.3 (B16): Ein verworfenes Dokument im eigenen Mandanten und ein Dokument eines anderen Mandanten mit
    demselben Text und Vektor tauchen weder hybrid noch im Volltext auf, auch nicht über Dateiname oder Facetten.
    Wenn «inhaber-urinet» legt die Klassifikation mit dem aktuellen Stand an:
      """
      {"code":"fachgebiet","name":"Fachgebiet","werte":[{"code":"bau","name":"Bau"},{"code":"elektro","name":"Elektro"}],
       "mehrfach":true,"kiVorschlag":false,"suchfilter":true,"oeffentlichFilter":false}
      """
    Dann antwortet die Klassifikationsverwaltung mit Status 201
    Angenommen im Mandanten «urinet» liegen diese Hybrid-Dokumente:
      | name        | art          | status     | text                                 | dateiname          | abschnitte |
      | H_SICHTBAR  | VERSICHERUNG | ARCHIVIERT | Police UVG Prämie 2026               | police.pdf         | 0.1@1-1    |
      | H_VERWORFEN | VERSICHERUNG | VERWORFEN  | Police UVG Prämie 2026 Verwurfvermerk | verwurfvermerk.pdf | 0.1@1-1    |
    Und im Mandanten «vhf-gsk» liegen diese Hybrid-Dokumente:
      | name    | art | status     | text                              | dateiname        | abschnitte |
      | H_FREMD |     | ARCHIVIERT | Police UVG Prämie 2026 Fremdvermerk | fremdvermerk.pdf | 0.1@1-1    |
    Und haben diese Hybrid-Dokumente diese Klassifikationen:
      | name        | klassifikation | wert    |
      | H_SICHTBAR  | fachgebiet     | bau     |
      | H_VERWORFEN | fachgebiet     | elektro |
    Wenn das Lese-Token «mac» hybrid sucht mit:
      | q | Unfallversicherung |
    Dann lauten die Hybridtreffer «H_SICHTBAR»
    Und erhielt der Reranker nur Texte von «H_SICHTBAR»
    Und zeigt die Hybridsuche diese Klassifikationsfacetten:
      | klassifikation | name       | wert    | wertName | anzahl |
      | fachgebiet     | Fachgebiet | bau     | Bau      | 1      |
      | fachgebiet     | Fachgebiet | elektro | Elektro  | 0      |
    Und enthält die Suchantwort nichts von «H_VERWORFEN, H_FREMD»
    Wenn das Lese-Token «mac» im Modus "" sucht mit:
      | q | Police |
    Dann ist die Gesamtzahl der Volltextsuche 1 mit 1 Treffern auf der Seite
    Und zeigt die Hybridsuche diese Klassifikationsfacetten:
      | klassifikation | name       | wert    | wertName | anzahl |
      | fachgebiet     | Fachgebiet | bau     | Bau      | 1      |
      | fachgebiet     | Fachgebiet | elektro | Elektro  | 0      |
    Und enthält die Suchantwort nichts von «H_VERWORFEN, H_FREMD»
    Wenn das Lese-Token «mac» im Modus "" sucht mit:
      | q | Verwurfvermerk |
    Dann ist die Gesamtzahl der Volltextsuche 0 mit 0 Treffern auf der Seite
    Und enthält die Suchantwort nichts von «H_VERWORFEN, H_FREMD»
    Wenn das Lese-Token «mac» im Modus "" sucht mit:
      | q | verwurfvermerk.pdf |
    Dann ist die Gesamtzahl der Volltextsuche 0 mit 0 Treffern auf der Seite
    Wenn das Lese-Token «mac» im Modus "" sucht mit:
      | klassifikation.fachgebiet | elektro |
    Dann ist die Gesamtzahl der Volltextsuche 0 mit 0 Treffern auf der Seite
    Und enthält die Suchantwort nichts von «H_VERWORFEN, H_FREMD»

  @req-7.1 @req-3.1 @req-6.2
  Szenario: Die Suchgrenze begrenzt auch die hybride Suche, ihre Kosten und den Abzug, und das Protokoll zeigt jede Suche
    Aufgabe 51.3 (B16, OD-12): Mit den Testwerten (Suche Spitze 6) nimmt das Archiv 6 bis 8 hybride Suchen an; jede
    angenommene verbucht genau einen Aufruf je Modell und steht als SUCHEN mit Trefferzahl im Protokoll.
    Angenommen im Mandanten «urinet» liegen diese Hybrid-Dokumente:
      | name     | art          | text                   | abschnitte |
      | H_POLICE | VERSICHERUNG | Police UVG Prämie 2026 | 0.1@1-1    |
    Wenn das Lese-Token «mac» hybrid sucht, bis eine Anfrage abgelehnt wird
    Dann wurde die hybride Suche des Lese-Tokens zwischen der 7. und der 9. mit 429 und dem Grund «SUCHE» abgelehnt
    Und hält «ki_verbrauch» im Mandanten «urinet» je angenommene hybride Suche eine Zeile für das Embedding-Modell und eine für den Reranker fest
    Und steht für jede angenommene hybride Suche des Lese-Tokens «mac» ein Eintrag «SUCHEN» mit Modus «hybrid» und Trefferzahl im Zugriffsprotokoll von «urinet»

  @req-6.2
  Szenario: Lässt sich das Protokoll nicht schreiben, liefert auch die hybride Suche keine Treffer
    Angenommen im Mandanten «urinet» liegen diese Hybrid-Dokumente:
      | name     | art          | text                   | abschnitte |
      | H_POLICE | VERSICHERUNG | Police UVG Prämie 2026 | 0.1@1-1    |
    Und im Schema von «urinet» scheitert jeder neue Eintrag ins Zugriffsprotokoll beim Festschreiben
    Wenn das Lese-Token «mac» hybrid sucht mit:
      | q | Unfallversicherung |
    Dann antwortet die Hybridsuche dem Lese-Token mit Status 500 und Fehlercode «INTERNER_FEHLER», ohne Treffer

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

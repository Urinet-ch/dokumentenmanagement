# language: de
@spec-01
Funktionalität: Jahresfreigabe in Chatquellen

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und der Chat nutzt den Agenten mit dem simulierten Sprachmodell
    Und der Mandant «urinet» ist als Privatmandant markiert
    Und im Mandanten «urinet» liegen diese Chat-Dokumente:
      | name        | titel                    | art     | datum      | vertraulichkeit | bestaetigt | erfasser       | person | status     | text                          | dateiname |
      | U_FREI      | Jahresbeleg freigegeben  | OFFERTE | 2025-03-14 | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | SYNTHETISCHE Jahresprobe 2025 |           |
      | U_GESPERRT  | Jahresbeleg gesperrt     | OFFERTE | 2024-06-02 | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | SYNTHETISCHE Jahresprobe 2024 |           |
    Und «inhaber-urinet» gibt das Jahr 2025 für «treuhaender-urinet» frei
    Und das simulierte Sprachmodell antwortet nacheinander:
      | antwort | art      | inhalt                                          | argumente                    | tokens |
      | 1       | werkzeug | dokumente_suchen                                | {"frage":"Jahresprobe"}      | 80/15  |
      | 2       | text     | Der freigegebene Beleg stammt aus dem Jahr 2025. |                               | 80/20  |

  @req-2.32
  Szenario: Quellen des Treuhänder-Chats enthalten nur Dokumente des freigegebenen Jahres
    Wenn «treuhaender-urinet» dem Agenten die Frage «Finde meine Jahresbelege» stellt
    Dann nennen die Quellen im Stream genau die Dokumente «Jahresbeleg freigegeben»
    Und enthält ein Werkzeugergebnis der Anfrage 2 «Jahresbeleg freigegeben»
    Und enthält kein Werkzeugergebnis der Anfrage 2 «Jahresbeleg gesperrt»

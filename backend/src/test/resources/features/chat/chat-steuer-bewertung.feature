# language: de
@spec-02
@req-15.3 @req-15.6 @req-15.11
Funktionalität: Steuerantwort ohne Chat-Inhalt bewerten
  Steuerantworten bleiben nicht persistiert; ihre Bewertung enthält keine Inhalte der Interaktion.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  Szenario: Eine Steuerantwort erhält eine inhaltsfreie Bewertung und bleibt mandantengetrennt
    Angenommen der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter                         | wert                   |
      | werkzeug | steuer_uebersicht |           |        |                                   |                        |
      | ergebnis | steuer_uebersicht |           | 0      | steuerjahr=2026; kategorie=SYNTH |                        |
      | text     |                   |           |        |                                   | SYNTH-STEUERANTWORT    |
      | ende     |                   |           |        |                                   | 5/2                    |
    Wenn «inhaber-urinet» die Frage «SYNTH-STEUERFRAGE» stellt
    Dann endet der Stream mit «fertig»
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":2,"freitext":"SYNTH-BEWERTUNGSTEXT"}»
    Dann ist die Steuerbewertungsanfrage mit Status 204 beantwortet
    Und ist nur die Steuerbewertung ohne Chat-Inhalte gespeichert
    Und ist die Steuerantwort-Bewertung im anderen Mandanten nicht erreichbar
    Wenn die Steuerbewertung älter als 12 Monate wird
    Dann ist die Steuerbewertung nicht mehr gespeichert

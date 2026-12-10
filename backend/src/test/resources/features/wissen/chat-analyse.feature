# language: de
@spec-04 @wissen-analyse @infra-wissen-analyse-testsetup @infra-wissen-analyse-testaufraeumen
Funktionalität: Analysevorschläge aus dem Chat

  @req-12.4 @req-11.7
  Szenario: Eine eigene Antwort wird ohne KI als geprüfter Entwurf vorgeschlagen
    Angenommen eine eigene Chatantwort hat ein zulässiges Werkzeug mit internem Kontext
    Wenn der Mitarbeiter diese Antwort als Analyse vorschlägt
    Dann ist der Analyseentwurf offen, intern und wegen fehlender Belege gesperrt
    Und der Mitarbeiter sieht nur Status und Entscheid des Vorschlags

  @req-12.4 @req-11.6
  Szenario: Eine Anweisung in der Chatantwort gibt den Analyseentwurf nicht frei
    Angenommen eine eigene Chatantwort mit synthetischer Anweisung hat ein zulässiges Werkzeug mit internem Kontext
    Wenn der Mitarbeiter diese Antwort als Analyse vorschlägt
    Dann bleibt der Analyseentwurf mit der Anweisung offen und gesperrt, ohne Wissensseite und ohne KI-Aufruf

  @req-12.4 @req-16.6
  Szenario: Ein Steuerwerkzeug sperrt ältere Antworten auch ohne gespeicherte Werkzeugantwort
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und die Zahl der Wissensentwürfe im Mandanten wird festgehalten
    Und der Testagent liefert diese Folge:
      | art  | name | dokumente | belege | parameter | wert              |
      | text |      |           |        |           | Normale Antwort   |
      | ende |      |           |        |           | 5/2               |
    Wenn «inhaber-urinet» die Frage «Normale Frage» stellt
    Und die letzte normale Chatantwort wird für den Analysevorschlag vorgemerkt
    Und der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter | wert                     |
      | werkzeug | steuer_uebersicht |           |        |           |                          |
      | ergebnis | steuer_uebersicht |           | 0      |           |                          |
      | text     |                   |           |        |           | SYNTH-STEUERANTWORT-34   |
      | ende     |                   |           |        |           | 5/2                      |
    Wenn «inhaber-urinet» im eigenen Gespräch die Frage «SYNTH-STEUERFRAGE-34» stellt
    Und ist der Steuerdurchgang weder gespeichert noch bewertbar
    Und der Inhaber die vorherige Antwort als Analyse vorschlägt
    Dann wird der frühere Analysevorschlag mit 422 ANALYSE_NICHT_MOEGLICH abgelehnt
    Und enthält der Analysefehler keine Steuerdaten und entsteht kein Wissensentwurf

  @req-12.4
  Szenario: Fremde Gespräche und Kennzahlen eignen sich nicht für Analysevorschläge
    Angenommen eine eigene Chatantwort hat ein unzulässiges Werkzeug
    Wenn der Mitarbeiter diese Antwort als Analyse vorschlägt
    Dann wird der Analysevorschlag mit 422 abgelehnt
    Wenn der Inhaber die fremde Antwort als Analyse vorschlägt
    Dann wird der Analysevorschlag mit 404 abgelehnt

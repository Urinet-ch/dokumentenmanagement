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

  @req-17.18
  Szenario: Dieselbe Chat-Analyse liefert nacheinander denselben Entwurf
    Angenommen eine eigene synthetische Chatantwort für die Wiederholungsprobe ist vorhanden
    Wenn der Mitarbeiter schlägt seine Chatantwort mit Idempotency-Key «00000000-0000-4000-8000-000000000201» als Analyse vor
    Dann die Analyseantwort hat Status 201
    Wenn der Mitarbeiter schlägt seine Chatantwort mit Idempotency-Key «00000000-0000-4000-8000-000000000201» als Analyse vor
    Dann die Analyseantwort hat Status 201
    Und die letzte Analyseantwort hat dieselbe ID wie die erste
    Und es gibt genau eine Wissensänderung für diesen Analyseentwurf

  @req-17.18
  Szenario: Gleichzeitige gleiche Chat-Analysen legen nur einen Entwurf an
    Angenommen eine eigene synthetische Chatantwort für die Wiederholungsprobe ist vorhanden
    Wenn der Mitarbeiter schlägt dieselbe Chatantwort zweimal gleichzeitig mit Idempotency-Key «00000000-0000-4000-8000-000000000202» vor
    Dann die letzte Analyseantwort hat dieselbe ID wie die erste
    Und es gibt genau eine Wissensänderung für diesen Analyseentwurf

  @req-17.18
  Szenario: Ein Schlüssel mit anderer Chatantwort wird abgelehnt
    Angenommen zwei eigene synthetische Chatantworten für die Wiederholungsprobe sind vorhanden
    Wenn der Mitarbeiter schlägt seine Chatantwort mit Idempotency-Key «00000000-0000-4000-8000-000000000203» als Analyse vor
    Dann die Analyseantwort hat Status 201
    Wenn der Mitarbeiter schlägt die andere Chatantwort mit demselben Idempotency-Key «00000000-0000-4000-8000-000000000203» vor
    Dann die Analyseantwort hat Status 409 und Fehlercode «STATUS_KONFLIKT»
    Und die letzte Analyseantwort hat dieselbe ID wie die erste
    Und es gibt genau eine Wissensänderung für diesen Analyseentwurf

  @req-17.18
  Szenario: Eine fremde Chatantwort wird trotz Wiederholungsschlüssel nicht sichtbar
    Angenommen eine eigene synthetische Chatantwort für die Wiederholungsprobe ist vorhanden
    Wenn der Mitarbeiter schlägt seine Chatantwort mit Idempotency-Key «00000000-0000-4000-8000-000000000204» als Analyse vor
    Dann die Analyseantwort hat Status 201
    Wenn der Inhaber versucht, die Mitarbeiterantwort mit Idempotency-Key «00000000-0000-4000-8000-000000000204» als Analyse vorzuschlagen
    Dann die fremde Chatantwort wird als nicht sichtbar abgelehnt
    Und die letzte Analyseantwort hat dieselbe ID wie die erste

  @req-17.18
  Szenario: Eine wiederholte verworfene Analyse bleibt im verworfenen Stand
    Angenommen eine synthetische Chatantwort des Inhabers für die Wiederholungsprobe ist vorhanden
    Wenn der Inhaber schlägt seine Antwort mit Idempotency-Key «00000000-0000-4000-8000-000000000205» als Analyse vor
    Dann die Analyseantwort hat Status 201
    Wenn der letzte Analyseentwurf ist inzwischen verworfen und dieselbe Anfrage wird wiederholt
    Dann der verworfene Analyseentwurf bleibt mit seinem heutigen Stand erhalten
    Und es gibt genau eine Wissensänderung für diesen Analyseentwurf

  @req-17.18
  Szenario: Ein neuer Schlüssel legt bewusst einen zweiten Chat-Analyseentwurf an
    Angenommen eine eigene synthetische Chatantwort für die Wiederholungsprobe ist vorhanden
    Wenn der Mitarbeiter schlägt seine Chatantwort mit Idempotency-Key «00000000-0000-4000-8000-000000000206» als Analyse vor
    Dann die Analyseantwort hat Status 201
    Wenn der Mitarbeiter schlägt seine Chatantwort mit Idempotency-Key «00000000-0000-4000-8000-000000000207» als Analyse vor
    Dann die Analyseantwort hat Status 201
    Und die letzte Analyseantwort hat eine andere ID als die erste

  @req-17.18
  Szenario: Ein ungültiger Idempotenzschlüssel verhindert den Analyseentwurf
    Angenommen eine eigene synthetische Chatantwort für die Wiederholungsprobe ist vorhanden
    Wenn der Mitarbeiter sendet seine Chatantwort mit ungültigem Idempotency-Key «kein-uuid» als Analysevorschlag
    Dann die Analyseantwort hat Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»

# language: de
@spec-01 @wissen-export @wissen-analyse @infra-wissen-wiederholung-testsetup @infra-wissen-wiederholung-testaufraeumen
Funktionalität: Wiederholungsschutz für die Wissensbasis

  @req-17.18
  Szenario: Derselbe Wissensexportversuch liefert nacheinander dieselbe Export-ID
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000101» an
    Dann die Wissensexportantwort hat Status 202
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000101» an
    Dann die Wissensexportantwort hat Status 202
    Und die letzte Exportantwort hat dieselbe ID wie die erste
    Und für den Export gibt es genau einen Eintrag und einen Auftrag

  @req-17.18
  Szenario: Gleichzeitige gleiche Wissensexportversuche starten nur einen Auftrag
    Wenn «inhaber-urinet» fordert denselben Wissensexport zweimal gleichzeitig mit Idempotency-Key «00000000-0000-4000-8000-000000000102» an
    Dann die letzte Exportantwort hat dieselbe ID wie die erste
    Und für den Export gibt es genau einen Eintrag und einen Auftrag

  @req-17.18
  Szenario: Wiederholungsschlüssel sind je Person und Mandant getrennt
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000103» an
    Dann die Wissensexportantwort hat Status 202
    Wenn «zwei-rollen-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000103» an
    Dann die Wissensexportantwort hat Status 202
    Und die letzte Exportantwort hat eine andere ID als die erste
    Wenn «inhaber-vhf-gsk» fordert im Mandanten «vhf-gsk» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000103» an
    Dann die Wissensexportantwort hat Status 202
    Und für alle Export-IDs gibt es je einen Eintrag und Auftrag

  @req-17.18
  Szenario: Ein fehlgeschlagener Wissensexport-Erstversuch hinterlässt keinen Schlüssel
    Angenommen der Export-Erstversuch in «urinet» schlägt vorübergehend fehl
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000104» an
    Dann die Wissensexportantwort hat Status 500
    Und für den fehlgeschlagenen Schlüssel ist kein Wiederholungseintrag gespeichert
    Wenn die vorübergehende Exportstörung in «urinet» entfernt wird
    Und «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000104» an
    Dann die Wissensexportantwort hat Status 202
    Und für den Export gibt es genau einen Eintrag und einen Auftrag

  @req-17.18
  Szenario: Ein neuer Schlüssel startet bewusst einen zweiten Wissensexport
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000105» an
    Dann die Wissensexportantwort hat Status 202
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000106» an
    Dann die Wissensexportantwort hat Status 202
    Und die letzte Exportantwort hat eine andere ID als die erste
    Und für alle Export-IDs gibt es je einen Eintrag und Auftrag

  @req-17.18
  Szenario: Ein ungültiger Idempotenzschlüssel verhindert den Wissensexport
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «kein-uuid» an
    Dann die Wissensexportantwort hat Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»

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

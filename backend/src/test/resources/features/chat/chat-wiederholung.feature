# language: de
@spec-01 @req-17.18 @infra-export-mail-testaufraeumen
Funktionalität: Wiederholte Chat-Fragen erkennen
  Dieselbe Frage mit demselben Idempotency-Key ergibt die gespeicherte Antwort, ohne zweiten Modellaufruf und ohne
  zweite Nachricht. Der Agent ist ein Testagent, der seine Läufe zählt. Alle Daten sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  Szenario: Eine abgeschlossene Frage liefert bei der Wiederholung die gespeicherte Antwort
    Angenommen im Mandanten «urinet» liegt das für «inhaber-urinet» sichtbare Chat-Dokument «D1»
    Und der Testagent liefert diese Folge:
      | art      | name            | dokumente | belege | parameter | wert          |
      | werkzeug | dokument_zeigen |           |        |           |               |
      | ergebnis | dokument_zeigen | D1        |        | id=D1     |               |
      | text     |                 |           |        |           | Erster Teil,  |
      | text     |                 |           |        |           | zweiter Teil. |
      | ende     |                 |           |        |           | 120/30        |
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «inhaber-urinet» die Frage «Ist die Rechnung bezahlt?» stellt
    Dann wird die Chat-Antwort für den Vergleich gemerkt
    Wenn «inhaber-urinet» die Frage «Ist die Rechnung bezahlt?» stellt
    Dann zeigt der Stream die Ereignisse «text, quellen, fertig»
    Und entspricht die Chat-Antwort der gemerkten
    Und lief der Testagent insgesamt 1 Mal
    Und sind im Mandanten «urinet» für «inhaber-urinet» 2 Chat-Nachrichten gespeichert
    Und sind alle Plätze für laufende Fragen wieder frei

  Szenario: Die Wiederholung zählt nicht für das Stundenlimit und gelingt auch, wenn es erreicht ist
    Angenommen «inhaber-urinet» hat im Mandanten «urinet» in den letzten 60 Minuten 99 Fragen gestellt, die älteste vor 50 Minuten
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «inhaber-urinet» die Frage «Hundertste Frage?» stellt
    Dann endet der Stream mit «fertig»
    Wenn «inhaber-urinet» die Frage «Hundertste Frage?» stellt
    Dann endet der Stream mit «fertig»
    Und hat «inhaber-urinet» im Mandanten «urinet» 100 Fragen in der letzten Stunde
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «B» tragen
    Und «inhaber-urinet» die Frage «Hundertste Frage?» stellt
    Dann lehnt das Archiv die Anfrage mit 429 «ZU_VIELE_ANFRAGEN» ab
    Und lief der Testagent insgesamt 1 Mal

  Szenario: Solange die erste Frage läuft, lehnt das Archiv die Wiederholung ab und liefert danach ihre Antwort
    Angenommen der Testagent hält die Antwort nach dem ersten Text an
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «inhaber-urinet» die Frage «Dauert das lange?» stellt, ohne das Ende abzuwarten
    Und «inhaber-urinet» die Frage «Dauert das lange?» stellt
    Dann lehnt das Archiv die Anfrage mit 429 «ZU_VIELE_ANFRAGEN» ab
    Und nennt die Ablehnung den Grund «LAEUFT»
    Wenn der Testagent die Antwort freigibt
    Dann endet der offene Stream mit «fertig»
    Wenn «inhaber-urinet» die Frage «Dauert das lange?» stellt
    Dann zeigt der Stream die Ereignisse «text, quellen, fertig»
    Und enthält der Stream den Text «Läuft noch.»
    Und lief der Testagent insgesamt 1 Mal
    Und sind im Mandanten «urinet» für «inhaber-urinet» 2 Chat-Nachrichten gespeichert

  Szenario: Derselbe Schlüssel mit anderer Frage oder anderem Gespräch wird abgelehnt
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «inhaber-urinet» die Frage «Erste Frage?» stellt
    Dann endet der Stream mit «fertig»
    Wenn «inhaber-urinet» die Frage «Andere Frage?» stellt
    Dann lehnt das Archiv die Anfrage mit 409 «STATUS_KONFLIKT» ab
    Wenn «inhaber-urinet» im eigenen Gespräch die Frage «Erste Frage?» stellt
    Dann lehnt das Archiv die Anfrage mit 409 «STATUS_KONFLIKT» ab
    Und lief der Testagent insgesamt 1 Mal

  Szenario: Schlüssel sind je Person und Mandant getrennt
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «inhaber-urinet» die Frage «Gleiche Frage?» stellt
    Und «mitarbeiter-urinet» die Frage «Gleiche Frage?» stellt
    Und «inhaber-vhf-gsk» die Frage «Gleiche Frage?» stellt
    Dann endet der Stream mit «fertig»
    Und lief der Testagent insgesamt 3 Mal
    Und sind im Mandanten «urinet» für «inhaber-urinet» 2 Chat-Nachrichten gespeichert
    Und sind im Mandanten «urinet» für «mitarbeiter-urinet» 2 Chat-Nachrichten gespeichert
    Und sind im Mandanten «vhf-gsk» für «inhaber-vhf-gsk» 2 Chat-Nachrichten gespeichert

  Szenario: Eine ausgefallene Antwort bleibt bei der Wiederholung ausgefallen, ein neuer Schlüssel fragt neu
    Angenommen der Testagent fällt nach dem Text «Teilweise» aus
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «inhaber-urinet» die Frage «Fällt das aus?» stellt
    Und «inhaber-urinet» die Frage «Fällt das aus?» stellt
    Dann zeigt der Stream die Ereignisse «text, fehler»
    Und enthält der Stream den Text «Teilweise»
    Und meldet «fehler» «Der Chat ist im Moment nicht verfügbar. Die Suche funktioniert weiterhin.» mit der ID des Gesprächs
    Und lief der Testagent insgesamt 1 Mal
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «B» tragen
    Und «inhaber-urinet» die Frage «Fällt das aus?» stellt
    Dann lief der Testagent insgesamt 2 Mal

  Szenario: Eine abgebrochene Antwort liefert bei der Wiederholung ihren gespeicherten Teil
    Angenommen der Testagent wartet nach dem Text «Bis hierher» auf den Abbruch
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «inhaber-urinet» die Frage «Bricht das ab?» stellt und den Stream nach dem ersten «text» schliesst
    Dann ist die Antwort im Mandanten «urinet» mit Status «ABGEBROCHEN» gespeichert
    Wenn «inhaber-urinet» die Frage «Bricht das ab?» stellt
    Dann endet die Chat-Antwort nach dem Text «Bis hierher» mit dem Hinweis auf den Abbruch
    Und lief der Testagent insgesamt 1 Mal

  Szenario: Ein abgelehnter erster Versuch hinterlässt keinen Schlüssel
    Angenommen «inhaber-urinet» hat im Mandanten «urinet» in den letzten 60 Minuten 100 Fragen gestellt, die älteste vor 59 Minuten
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «inhaber-urinet» die Frage «Zu früh?» stellt
    Dann lehnt das Archiv die Anfrage mit 429 «ZU_VIELE_ANFRAGEN» ab
    Wenn die Fragen von «inhaber-urinet» im Mandanten «urinet» 2 Minuten älter werden
    Und «inhaber-urinet» die Frage «Zu früh?» stellt
    Dann endet der Stream mit «fertig»
    Und lief der Testagent insgesamt 1 Mal

  Szenario: Eine Steuerantwort lässt sich nicht wiederholen und hinterlässt auch im Register keinen Inhalt
    Angenommen der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter       | wert                |
      | werkzeug | steuer_uebersicht |           |        |                 |                     |
      | ergebnis | steuer_uebersicht |           | 0      | steuerjahr=2026 |                     |
      | text     |                   |           |        |                 | SYNTH-STEUERANTWORT |
      | ende     |                   |           |        |                 | 5/2                 |
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «inhaber-urinet» die Frage «SYNTH-STEUERFRAGE» stellt
    Dann endet der Stream mit «fertig»
    Und bleiben zum Idempotenzschlüssel «A» im Mandanten «urinet» weder Prüfsumme noch Lauf-ID gespeichert
    Wenn «inhaber-urinet» die Frage «SYNTH-STEUERFRAGE» stellt
    Dann lehnt das Archiv die Anfrage mit 409 «STATUS_KONFLIKT» ab
    Und lief der Testagent insgesamt 1 Mal
    Und sind im Mandanten «urinet» für «inhaber-urinet» 0 Chat-Nachrichten gespeichert

  Szenario: Eine nicht mehr sichtbare Quelle erscheint auch bei der Wiederholung nicht
    Angenommen im Mandanten «urinet» liegt das für «mitarbeiter-urinet» sichtbare Chat-Dokument «D1»
    Und der Testagent liefert diese Folge:
      | art      | name            | dokumente | belege | parameter | wert             |
      | werkzeug | dokument_zeigen |           |        |           |                  |
      | ergebnis | dokument_zeigen | D1        |        | id=D1     |                  |
      | text     |                 |           |        |           | Aus dem Dokument |
      | ende     |                 |           |        |           | 10/2             |
    Wenn die nächsten Chat-Fragen den Idempotenzschlüssel «A» tragen
    Und «mitarbeiter-urinet» die Frage «Was steht darin?» stellt
    Dann enthält der Stream den Text «Aus dem Dokument»
    Wenn das Chat-Dokument «D1» auf INTERN umgestuft wird
    Und «mitarbeiter-urinet» die Frage «Was steht darin?» stellt
    Dann zeigt der Stream die Ereignisse «text, quellen, fertig»
    Und enthält die Chat-Antwort nur den Hinweis auf die ausgeblendete Antwort und keine Dokumentquelle
    Und lief der Testagent insgesamt 1 Mal

  Szenario: Ein ungültiger Schlüssel verhindert die Frage
    Wenn die nächsten Chat-Fragen den ungültigen Idempotency-Key «keine-uuid» tragen
    Und «inhaber-urinet» die Frage «Kommt das an?» stellt
    Dann lehnt das Archiv die Anfrage mit 400 «ANFRAGE_UNGUELTIG» ab
    Und lief der Testagent insgesamt 0 Mal
    Und im Mandanten «urinet» hat «inhaber-urinet» kein Gespräch

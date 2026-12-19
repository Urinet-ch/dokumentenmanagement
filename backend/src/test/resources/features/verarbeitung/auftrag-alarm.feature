# language: de
@spec-01 @auftrag-alarm
Funktionalität: Alarm für endgültig fehlgeschlagene Aufträge

  @req-16.4
  Szenariogrundriss: Ein Testalarm verändert keine Aufträge oder Alarmereignisse
    Angenommen ein Testalarm ist für den Fall «<fall>» vorbereitet
    Wenn das Testalarm-Kommando ausgeführt wird
    Dann endet das Testalarm-Kommando mit Code <code>
    Und Aufträge und Alarmspeicher sind unverändert

    Beispiele:
      | fall                | code |
      | Erfolg              | 0    |
      | Empfänger fehlt     | 1    |
      | Passwort fehlt      | 1    |
      | Mandant inaktiv     | 1    |
      | Versandfehler       | 3    |

  @req-16.4 @req-16.7
  Szenario: Beide Mandanten erhalten getrennte Bündel und höchstens eine Mail pro Stunde
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten sind 2 neue Fehleraufträge
    Wenn der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant 1 Auftragsalarm mit 2 eigenen Aufträgen erhalten
    Wenn in jedem Mandanten 1 neuer Fehlerauftrag entsteht
    Und der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant 1 Auftragsalarm mit 2 eigenen Aufträgen erhalten
    Wenn eine Stunde seit dem Auftragsalarm vergangen ist
    Und der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant 2 Auftragsalarme mit insgesamt 3 eigenen Aufträgen erhalten

  @req-16.4 @req-16.7
  Szenariogrundriss: Ein Versandfehler wird für jeden Mandanten nachgeholt
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten sind 1 neue Fehleraufträge
    Und der Auftragsalarm für «<mandant>» scheitert beim nächsten Versand
    Wenn der Auftragsalarm in Stufe «A» läuft
    Dann ist der Fehlerauftrag von «<mandant>» noch nicht gemeldet
    Wenn der Auftragsalarm in Stufe «A» läuft
    Und der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant 1 Auftragsalarm mit 1 eigenen Aufträgen erhalten

    Beispiele:
      | mandant |
      | urinet  |
      | vhf-gsk |

  @req-16.24 @req-16.7
  Szenario: In der Restore-Probe werden keine Auftragsalarme versandt
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten sind 1 neue Fehleraufträge
    Wenn der Auftragsalarm in Stufe «P» läuft
    Dann hat kein Mandant einen Auftragsalarm erhalten
    Wenn der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant 1 Auftragsalarm mit 1 eigenen Aufträgen erhalten

  @req-16.4 @req-16.7
  Szenario: Fehler ohne vorgemerktes Alarmereignis werden nicht nachträglich versandt
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten ist ein alter Fehlerauftrag ohne Alarmereignis
    Und in jedem Mandanten sind 1 neue Fehleraufträge
    Wenn der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant 1 Auftragsalarm mit 1 eigenen Aufträgen erhalten
    Und die alten Fehleraufträge sind in keiner Auftragsalarm-Mail

  @req-16.4 @req-16.7
  Szenario: Parallele Worker melden dasselbe Bündel nur einmal
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten sind 1 neue Fehleraufträge
    Wenn zwei Worker gleichzeitig Auftragsalarme für «urinet» melden
    Dann ist der Auftragsalarm für «urinet» genau einmal versandt und markiert

  @req-16.4 @req-16.7
  Szenario: Parallele Worker melden ohne bestehende Taktzeile dasselbe Bündel nur einmal
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten sind 1 neue Fehleraufträge
    Wenn zwei Worker gleichzeitig ohne Taktzeile Auftragsalarme für «urinet» melden
    Dann ist der Auftragsalarm für «urinet» genau einmal versandt und markiert

  @req-16.4 @req-16.7
  Szenario: Ein grosses Bündel wird in begrenzten Mails gemeldet
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten sind 201 neue Fehleraufträge
    Wenn der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant 1 Auftragsalarm mit 200 eigenen Aufträgen erhalten
    Und jede Auftragsalarm-Mail nennt insgesamt 201 offene Ereignisse
    Wenn eine Stunde seit dem Auftragsalarm vergangen ist
    Und der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant 2 Auftragsalarme mit insgesamt 201 eigenen Aufträgen erhalten

  @req-16.4 @req-16.7
  Szenario: Ein erneut gestarteter Auftrag bleibt bis zur Meldung vorgemerkt
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten sind 1 neue Fehleraufträge
    Und die Fehleraufträge werden erneut gestartet
    Wenn der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant 1 Auftragsalarm mit 1 eigenen Aufträgen erhalten

  @req-16.4 @req-16.7
  Szenario: Ein gescheiterter Jahresexport löst einen Auftragsalarm aus
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten ist ein neuer Fehlerauftrag vom Typ «EXPORT_JAHR»
    Wenn der Auftragsalarm in Stufe «A» läuft
    Dann hat jeder Mandant einen Auftragsalarm für «EXPORT_JAHR» erhalten

  @req-16.4 @req-16.7
  Szenario: Aufräumen entfernt nur gemeldete Ereignisse nach 90 Tagen
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten gibt es gemeldete und offene Ereignisse von vor 90 Tagen
    Wenn der Auftragsalarm-Speicher nur für «urinet» läuft
    Dann nur gemeldete Ereignisse von «urinet» sind bereinigt und offene bleiben bestehen
    Wenn der Auftragsalarm-Speicher nur für «vhf-gsk» läuft
    Dann gemeldete Ereignisse nach 90 Tagen sind bereinigt, offene bleiben bestehen

  @req-16.4 @req-16.7
  Szenario: Bereinigte Ereignisse werden auch bei späteren Läufen nicht erneut gemeldet
    Angenommen die Auftragsalarme sind für beide Mandanten vorbereitet
    Und in jedem Mandanten gibt es gemeldete und offene Ereignisse von vor 90 Tagen
    Wenn der Auftragsalarm in Stufe «A» läuft
    Und eine Stunde seit dem Auftragsalarm vergangen ist
    Und der Auftragsalarm in Stufe «A» läuft
    Dann gemeldete Ereignisse nach 90 Tagen sind bereinigt, offene bleiben bestehen
    Und die bereinigten Ereignisse werden nicht erneut gemeldet

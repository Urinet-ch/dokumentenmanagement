# language: de
@spec-09
Funktionalität: Kennzahlen der lokalen Klassifizierung
  Die Kennzahlen enthalten nur aggregierte Werte je Mandant.
  Alle Testdaten sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-18.15
  Szenario: Lokale und Online-Vorschläge sowie Wartezeit werden gezählt
    Angenommen synthetische Klassifizierungsdaten für «urinet» sind vorbereitet
    Wenn die Kennzahlen erhoben werden
    Dann zeigen die Kennzahlen für «urinet» die lokalen Klassifizierungswerte
    Und bleiben die Klassifizierungskennzahlen für «vhf-gsk» unverändert

  @req-18.15
  Szenario: Der Ausfallalarm zählt nur noch lokal klassifizierbare Dokumente
    Angenommen synthetische lokale Alarmkandidaten sind vorbereitet
    Wenn der Datenbank-Ausfallalarm der lokalen Klassifizierung geprüft wird
    Dann löst nur ein noch lokal klassifizierbares Dokument den Ausfallalarm aus

  @req-18.15
  Szenario: Negativfälle lösen im eigenen Mandanten keinen Ausfallbefund aus
    Angenommen synthetische lokale Alarm-Negativfälle sind vorbereitet
    Wenn der Datenbank-Ausfallalarm der lokalen Klassifizierung geprüft wird
    Dann ist der lokale Klassifizierungs-Ausfallbefund für «urinet» leer
    Und ist der lokale Klassifizierungs-Ausfallbefund für «vhf-gsk» vorhanden

  @req-18.15
  Szenario: Ein Abfragefehler lässt den offenen Ausfallalarm offen
    Angenommen synthetische lokale Alarmdaten für den Wiederholungsfall sind vorbereitet
    Wenn die lokale Ausfallüberwachung mit einem Abfragefehler geprüft wird
    Dann bleibt der Alarm bei Abfragefehler offen und ein neuer Ausfall meldet genau einmal erneut

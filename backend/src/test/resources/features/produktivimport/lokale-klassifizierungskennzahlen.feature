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

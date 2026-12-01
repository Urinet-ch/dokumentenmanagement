# language: de
@spec-09
Funktionalität: Dokumente aus einem analysierten Stapel erzeugen

  @req-2.5 @req-3.2 @req-3.3 @req-3.4 @req-3.5 @req-3.6 @req-3.7 @req-4.3 @req-4.4 @req-6.4
  Szenario: Generator-Trennblätter und Seiteninhalte laufen durch die Trennung
    Angenommen ein synthetischer Stapel ist analysiert
    Wenn der Auftrag STAPEL_TRENNEN ausgeführt wird
    Dann werden Dokumente quellengetreu ohne Dateinamen erfasst und der Stapel samt Seitenprotokoll getrennt

  @req-3.7
  Szenario: Ein Erfassungsfehler bricht die Trennung ab
    Angenommen ein synthetischer Stapel ist analysiert
    Und die zweite Dokumenterfassung schlägt fehl
    Wenn der Auftrag STAPEL_TRENNEN ausgeführt wird
    Dann bleibt der Stapel ungetrennt und der Auftrag schlägt fehl

  @req-3.8
  Szenario: Ein abgelehnter Auszug hält den Stapel ohne Auftragsfehler an
    Angenommen ein synthetischer Stapel ist analysiert
    Und der zweite Auszug wird bei der Erfassung abgelehnt
    Wenn der Auftrag STAPEL_TRENNEN ausgeführt wird
    Dann wird der Stapel mit der Seite des abgelehnten Auszugs angehalten und der Auftrag endet ohne Fehler

  @req-3.8
  Szenario: Eine Analyse kürzer als das Original hält den Stapel an, ohne Dokumente zu erfassen
    Angenommen ein synthetischer Stapel ist analysiert
    Und die Seitenanalyse lässt eine Originalseite aus
    Wenn der Auftrag STAPEL_TRENNEN ausgeführt wird
    Dann wird die Trennung wegen der fehlenden Analyse-Seite angehalten

  @req-3.8
  Szenario: Die Auszugsgrenze von 50 MiB ist einschliesslich
    Angenommen ein PDF-Auszug ist genau 50 MiB gross
    Wenn die Auszugsgrenze geprüft wird
    Dann wird erst ein Auszug über 50 MiB angehalten

  @req-4.5
  Szenario: Ein Dokument mit ausschliesslich leeren Seiten wird nicht erzeugt
    Angenommen ein Stapel enthält nur eine knapp leere Seite
    Wenn der Trenner das Einzelblatt auswertet
    Dann entsteht kein Dokument und die leere Seite wird protokolliert

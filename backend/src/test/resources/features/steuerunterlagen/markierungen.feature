# language: de
@spec-11
Funktionalität: Manuelle Steuermarkierungen

  @req-3.1 @req-3.3 @req-3.4 @req-3.10 @req-3.11
  Szenario: Mehrere manuelle Werte ohne Dokumentfinanzbetrag bleiben Vorschläge
    Angenommen ein archiviertes Privatdokument mit Belegjahr 2026
    Wenn ich zwei begründete manuelle Markierungen mit den Beträgen "12.34" und "45.67" im Jahr 2026 anlege
    Dann sind beide Werte getrennte Vorschläge für dasselbe Dokument
    Und eine manuelle Markierung ohne Begründung wird abgelehnt
    Und eine Markierung für ein anderes Privatjahr ist möglich

  @req-3.2 @req-3.5 @req-3.6 @req-3.8 @req-3.9 @req-10.1
  Szenario: Bestätigen und Ändern eines archivierten Dokuments wird historisiert
    Angenommen ein archiviertes Privatdokument mit Belegjahr 2026
    Wenn ich eine Markierung ausdrücklich bestätige und danach ändere
    Dann steht die Änderung als neuer Vorschlag mit beiden Statusständen in der Historie
    Und ein veralteter Stand wird mit VERSION_KONFLIKT abgewiesen

  @req-3.7
  Szenario: Mehrfachänderung ist bei einem veralteten Stand atomar
    Angenommen ein archiviertes Privatdokument mit zwei Markierungen
    Wenn ich beide gemeinsam ändere und die zweite Version veraltet ist
    Dann bleiben beide Markierungshistorien unverändert

  @steuer-uebersicht @req-4.1 @req-4.2 @req-4.3 @req-4.4 @req-8.1 @req-8.4 @req-8.5
  @req-1.4 @req-9.1 @req-9.2 @req-5.1 @req-5.5
  Szenario: Bestätigte Einzelwerte zählen im Geschäftsjahr mit aktuellen Belegangaben
    Angenommen ein archivierter Firmenbeleg liegt vor der Kalenderjahresgrenze seines Geschäftsjahres
    Und zwei bestätigte Teilbeträge sowie unbestätigte und abgelehnte Werte sind markiert
    Wenn ich die Steuerübersicht für das Geschäftsjahr lese
    Dann enthält sie nur die beiden bestätigten Werte und ihre SQL-Summen
    Und CSV und XLSX enthalten dieselben bestätigten Zeilen samt Dokumentreferenz
    Und geänderte Belegangaben erscheinen in der Übersicht
    Und ohne vollständiges Steuerrecht werden keine Summen geliefert
    Und eine aktive Jahresfreigabe erlaubt dem Treuhänder die Übersicht und Exporte
    Und ein anderer Mandant sieht und ändert weder die Übersicht noch die Markierungen
    Und eine Mehrfachänderung protokolliert jede Markierung einzeln

  @steuer-uebersicht @req-8.5
  Szenario: Inhaber darf die verfügbaren Steueraktionen ausführen
    Angenommen ein archivierter Firmenbeleg liegt vor der Kalenderjahresgrenze seines Geschäftsjahres
    Und zwei bestätigte Teilbeträge sowie unbestätigte und abgelehnte Werte sind markiert
    Wenn ich die Steuerübersicht für das Geschäftsjahr lese
    Dann darf der Inhaber Markierungen anlegen, lesen, bestätigen, ändern und ablehnen
    Und ohne vollständiges Steuerrecht werden keine Summen geliefert

  @steuer-uebersicht @steuer-unbestaetigt @req-8.2 @req-8.4 @req-8.6 @req-5.1
  Szenario: Ein unbestätigtes Dokument bleibt PERSONAL und zählt nicht im Export
    Angenommen ein unbestätigtes Dokument mit einem Steuervorschlag liegt vor
    Wenn der Inhaber und ein Mitarbeiter das Dokument lesen und den Tabellenexport abrufen
    Dann bleibt das Dokument für den Mitarbeiter unsichtbar und für den Inhaber PERSONAL
    Und der Export enthält keine unbestätigte Markierung

  @req-3.4 @req-3.11
  Szenario: Ein Dokumentbetrag darf nur aus vorhandenen passenden Finanzdaten übernommen werden
    Angenommen ein archiviertes Dokument mit Finanzbetrag "12.34" in "CHF"
    Dann ist die Übernahme von "12.34" in "CHF" erlaubt
    Und eine Übernahme von "12.35" in "CHF" oder "12.34" in "EUR" wird abgelehnt
    Und ohne Finanzdaten wird eine Übernahme abgelehnt, aber eine begründete manuelle Erfassung erlaubt

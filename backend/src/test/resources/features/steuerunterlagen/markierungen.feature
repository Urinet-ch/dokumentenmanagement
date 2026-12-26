# language: de
@spec-11 @infra-steuermappe-testsetup
Funktionalität: Manuelle Steuermarkierungen
  Der durchgängige Nachweis zu 2.6 steht in ki-erfassung.feature.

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

  @teilnachweis-3.2
  Szenario: Ein KI-Vorschlag im Eingangskorb wird ausdrücklich abgelehnt
    Angenommen ein unbestätigtes Privatdokument mit einem KI-Steuervorschlag
    Wenn ich den Steuervorschlag ausdrücklich ablehne
    Dann ist die Ablehnung historisiert und das Dokument bleibt unbestätigt

  @req-2.4
  Szenario: Ein KI-Steuervorschlag bleibt bis zur ausdrücklichen Prüfung unbestätigt
    Angenommen ein unbestätigtes Privatdokument mit einem KI-Steuervorschlag
    Dann bleibt der KI-Steuervorschlag unbestätigt

  @req-3.2
  Szenario: Einen unvollständigen KI-Vorschlag im Eingangskorb manuell korrigieren
    Angenommen ein unbestätigtes Privatdokument mit einem KI-Steuervorschlag
    Wenn ich eine begründete manuelle Korrektur für diesen Vorschlag anlege
    Dann bleibt die Korrektur ein unbestätigter Vorschlag und der Beleg unbestätigt

  @teilnachweis-3.9
  Szenario: Ein bestätigter Vorschlag zählt erst nach abgeschlossener Archivierung
    Angenommen ein unbestätigtes Privatdokument mit einem KI-Steuervorschlag
    Wenn das Dokument bestätigt ist und ich den Steuervorschlag bestätige
    Dann zählt die Markierung erst nach erfolgreicher Archivierung

  @teilnachweis-2.6 @steuer-nachlauf-isolation @infra-steuer-nachlauf-isolation-testaufraeumen
  Szenario: Ein Nachlauf darf kein Dokument eines anderen Mandanten auswählen
    Angenommen beide Mandanten besitzen je ein archiviertes Testdokument
    Wenn beide Inhaber das fremde Dokument für einen Steuer-Nachlauf auswählen
    Dann wird jede fremde Auswahl als nicht gefunden abgewiesen

  @teilnachweis-2.6 @steuer-nachlauf-isolation @infra-steuer-nachlauf-isolation-testaufraeumen
  Szenario: Der Nachlaufstatus bleibt auf den eigenen Mandanten beschränkt
    Angenommen beide Mandanten besitzen je ein archiviertes Testdokument
    Wenn beide Inhaber je einen eigenen Steuer-Nachlauf haben
    Dann sehen beide Inhaber nur ihren eigenen Nachlaufstatus

  @steuer-uebersicht @req-4.1 @req-4.2 @req-4.3 @req-4.4 @req-8.1 @req-8.4 @req-8.5 @jahresfreigabe-testidentitaeten @infra-mandant-bericht-planung-testaufraeumen @infra-steuer-uebersicht-testsetup @infra-steuer-uebersicht-testaufraeumen @infra-jahresfreigabe-testidentitaeten
  @req-1.4 @req-2.4 @req-9.1 @req-9.2 @req-9.3 @req-5.1 @req-5.5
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

  @steuer-uebersicht @req-8.3 @req-8.5 @infra-steuer-uebersicht-testsetup @infra-steuer-uebersicht-testaufraeumen
  Szenario: Der Treuhänder sieht nur mit eigener Jahresfreigabe und bis zum Widerruf
    Angenommen ein archivierter Firmenbeleg liegt vor der Kalenderjahresgrenze seines Geschäftsjahres
    Und zwei bestätigte Teilbeträge sowie unbestätigte und abgelehnte Werte sind markiert
    Wenn ich die Steuerübersicht für das Geschäftsjahr lese
    Und geänderte Belegangaben erscheinen in der Übersicht
    Und eine aktive Jahresfreigabe erlaubt dem Treuhänder die Übersicht und Exporte
    Wenn der Treuhänder die Steuerübersicht und den Export dieses Jahres abruft
    Dann darf der Treuhänder lesen, aber keine Steuermarkierung ändern oder bestätigen
    Wenn der Inhaber diese Jahresfreigabe widerruft
    Dann erhält der Treuhänder ohne gültige Jahresfreigabe weder Übersicht noch Export

  @steuer-uebersicht @req-4.1 @req-4.2 @req-5.1 @req-8.4 @req-9.3 @infra-steuer-uebersicht-testsetup @infra-steuer-uebersicht-testaufraeumen
  Szenario: Mehrere Markierungen derselben Datei bleiben nach Kategorie und Steuerjahr getrennt
    Angenommen ein archivierter Firmenbeleg liegt vor der Kalenderjahresgrenze seines Geschäftsjahres
    Und zwei bestätigte Teilbeträge sowie unbestätigte und abgelehnte Werte sind markiert
    Und dieselbe Datei hat im Folgejahr eine bestätigte Markierung einer anderen Kategorie und einen unbestätigten Betrag
    Wenn ich die Steuerübersicht für das Geschäftsjahr lese
    Dann enthält sie nur die beiden bestätigten Werte und ihre SQL-Summen
    Und CSV und XLSX enthalten dieselben bestätigten Zeilen samt Dokumentreferenz
    Und das Folgejahr enthält nur die bestätigte andere Kategorie, auch im Export

  @steuer-uebersicht @req-8.5 @infra-steuer-uebersicht-testsetup @infra-steuer-uebersicht-testaufraeumen @kbinventar-steuer
  Szenario: Inhaber darf die verfügbaren Steueraktionen ausführen
    Angenommen ein archivierter Firmenbeleg liegt vor der Kalenderjahresgrenze seines Geschäftsjahres
    Und zwei bestätigte Teilbeträge sowie unbestätigte und abgelehnte Werte sind markiert
    Wenn ich die Steuerübersicht für das Geschäftsjahr lese
    Dann darf der Inhaber Markierungen anlegen, lesen, bestätigen, ändern und ablehnen
    Und nur der Inhaber kann die Verfügbarkeit der Steuerfunktion abfragen
    Und ohne vollständiges Steuerrecht werden keine Summen geliefert

  @steuer-uebersicht @steuer-unbestaetigt @req-8.2 @req-8.4 @req-8.6 @req-5.1 @infra-steuer-uebersicht-testsetup @infra-steuer-uebersicht-testaufraeumen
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

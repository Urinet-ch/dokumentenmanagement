# language: de
@spec-11
Funktionalität: Steuerzugriff des Treuhänders mit Jahresfreigabe
  Die Rollenprüfung hängt von der Jahresfreigabe aus Aufgabe 33.3 ab. Diese Szenarien bleiben bis
  zu deren Umsetzung sichtbar, werden bis dahin aber nicht ausgeführt.

  @steuer-uebersicht @offen-33.3 @req-8.3
  Szenario: Treuhänder ohne gültige Jahresfreigabe erhält keinen Steuerexport
    Angenommen ein archivierter Firmenbeleg liegt vor der Kalenderjahresgrenze seines Geschäftsjahres
    Und zwei bestätigte Teilbeträge sowie unbestätigte und abgelehnte Werte sind markiert
    Wenn ich die Steuerübersicht für das Geschäftsjahr lese
    Dann erhält der Treuhänder ohne gültige Jahresfreigabe weder Übersicht noch Export

  @steuer-uebersicht @offen-33.3 @req-8.3
  Szenario: Treuhänder mit Jahresfreigabe erhält nur lesenden Zugriff für das freigegebene Jahr
    Angenommen ein Inhaber hat das Steuerjahr freigegeben
    Wenn der Treuhänder die Steuerübersicht und den Export dieses Jahres abruft
    Dann darf der Treuhänder lesen, aber keine Steuermarkierung ändern oder bestätigen

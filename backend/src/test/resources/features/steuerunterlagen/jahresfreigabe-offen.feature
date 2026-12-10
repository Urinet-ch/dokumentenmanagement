# language: de
@spec-11 @infra-steuermappe-testsetup
Funktionalität: Steuerzugriff des Treuhänders mit Jahresfreigabe
  Die Rollenprüfung berücksichtigt die Jahresfreigabe aus Aufgabe 33.3.

  @steuer-uebersicht @req-8.3 @infra-steuer-uebersicht-testsetup @infra-steuer-uebersicht-testaufraeumen
  Szenario: Treuhänder ohne gültige Jahresfreigabe erhält keinen Steuerexport
    Angenommen ein archivierter Firmenbeleg liegt vor der Kalenderjahresgrenze seines Geschäftsjahres
    Und zwei bestätigte Teilbeträge sowie unbestätigte und abgelehnte Werte sind markiert
    Wenn ich die Steuerübersicht für das Geschäftsjahr lese
    Dann erhält der Treuhänder ohne gültige Jahresfreigabe weder Übersicht noch Export

  @steuer-uebersicht @req-8.3 @teilnachweis-10.7 @infra-steuer-uebersicht-testsetup @infra-steuer-uebersicht-testaufraeumen
  Szenario: Verweigerte Steuerzugriffe werden dauerhaft protokolliert
    Wenn Mitarbeiter und Treuhänder ohne Jahresfreigabe Steuerzugriffe versuchen
    Dann werden die Verweigerungen mit der jeweiligen Aktion protokolliert

  @steuer-uebersicht @req-8.3 @jahresfreigabe-testidentitaeten @infra-steuer-uebersicht-testsetup @infra-steuer-uebersicht-testaufraeumen @infra-jahresfreigabe-testidentitaeten
  Szenario: Treuhänder mit Jahresfreigabe erhält nur lesenden Zugriff für das freigegebene Jahr
    Angenommen ein Inhaber hat das Steuerjahr freigegeben
    Wenn der Treuhänder die Steuerübersicht und den Export dieses Jahres abruft
    Dann darf der Treuhänder lesen, aber keine Steuermarkierung ändern oder bestätigen

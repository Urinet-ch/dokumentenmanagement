# Verfahrensbeschreibung «Erfassen und Archivieren»

> **Stand 10.12.2026; diese aktualisierte Fassung ist durch Fabian zu prüfen und freizugeben.**
> Die Fassung vom 03.12.2026 war freigegeben. Gegenlesen durch den Treuhänder und Ablage der
> freigegebenen Fassung als PDF/A stehen aus.

## Vor der Freigabe durch Fabian zu entscheiden oder zu ergänzen

- Treuhänder-Gegenlesen und Freigabe dieser aktualisierten Fassung; danach mit «gültig ab» als PDF/A ablegen.
- Kontaktweg und zuständige Rolle für Notfälle sowie der ausserhalb des Systems liegende Ort der versiegelten
  Notfallunterlagen festlegen. Die Angaben gehören in den geschützten Notfallprozess, nicht in dieses Dokument.
- Scannerprofile und produktiven Übertragungsweg einrichten sowie den Betrieb von Scan-Eingang, Sicherung und
  Wiederherstellung mit datierten Nachweisen belegen. Implementierte Funktionen belegen weder Einrichtung noch
  Aktivierung im Betrieb.

## Eingang und Prüfung

Berechtigte Personen erfassen digitale Dateien, Handyaufnahmen oder Papierbelege. Der Scan zeigt die ganze
Seite, ist lesbar und hat mindestens 300 dpi. Bei aktiver Scanqualitätsprüfung werden Inhaltsseiten unter
290 dpi und nicht leere Seiten mit weniger als 20 erkannten Zeichen im Eingangskorb mit Vorschau und Grund
markiert; die Bestätigung bleibt möglich. Die prüfende Person beurteilt die markierten Seiten und scannt
bei Bedarf erneut. Papieroriginale werden aufbewahrt und nicht vernichtet; das Archiv enthält eine Kopie.

Nach Einrichtung nimmt der SFTP-Eingang abgeschlossene Übertragungen an. Die Anwendung unterstützt drei
Scanprofile: «Stapel» für die Trennung anhand von QR-Trennblättern sowie
«Einzeln» und «Glas» für je ein Dokument. Deckblätter geben Ordnerhinweise, Art-Codes schlagen Arten vor.
Trenn-, Deck- und Leerseiten bleiben im unveränderten Stapel-Original; knapp als leer eingestufte Seiten
werden gemeldet. Das Stapelprotokoll weist die Seiten und ihre Zuordnung aus; bei ungültiger Seitenbilanz
oder einem Dokument ohne Inhaltsseite wird der Stapel angehalten. Die Stapelansicht zeigt Status, Protokoll,
Seitenzuordnung und -vorschau. Die Scanner-Einrichtung und der produktive Übertragungsweg sind separat
nachzuweisen; ihre Aktivierung wird hier nicht behauptet. Einzelheiten:
[Scan-Eingang](verfahren/scan-eingang.md).

Beim Empfang werden SHA-256 und Zeitpunkt festgehalten. Der Worker erzeugt Volltext und PDF/A; Vorschläge
für Metadaten und fachliche Dubletten sind keine Entscheide. Eine berechtigte Person prüft im Eingangskorb
Dokument, Qualität, Vorschläge, Art, Vertraulichkeit und Pflichtfelder und entscheidet über Dubletten.
Ohne Pflichtfelder keine Bestätigung. Solange die Art unbestätigt ist, gilt `PERSONAL`; sichtbar ist das
Dokument nur für Rollen mit Bestätigungsrecht und den Erfasser.

## Archivierung und Aufbewahrung

Nach Bestätigung legt der Archivauftrag Original, Arbeitsfassung und PDF/A ab. `ARCHIVIERT` gilt erst nach
erfolgreicher Ablage und erforderlicher Sperre. Für gesetzlich aufbewahrungspflichtige Arten gilt die aus
Art und massgeblichen Daten berechnete Frist; andere Arten werden ohne Pflichtsperre abgelegt. Sperren
werden nie verkürzt. Eine archivierte Datei wird nicht überschrieben; Metadatenänderungen brauchen einen
Grund und erzeugen eine nachvollziehbare Version. Nach Fristablauf löscht dieses Verfahren nicht automatisch.
Wissensquellen und Wissensseiten sind keine Buchungsbelege oder Geschäftsbücher nach GeBüV und nicht
aufbewahrungspflichtig.

Das Stapel-Original bleibt bis zum Entscheid über alle Dokumente ungesperrt im Eingang. Ist mindestens ein
Dokument archiviert, wird das Original unverändert archiviert und bei Pflicht bis zur spätesten Frist
gesperrt; erforderliche Verlängerungen werden nachgeführt. Sind alle Dokumente verworfen, wird das
Stapel-Original nach Protokollierung gelöscht. Seiten verworfener Dokumente bleiben im gesperrten
Stapel-Original erhalten. Eine Dublette wird nie selbständig verworfen.

## Zugriffe und Kontrollen

Die Rechtematrix regelt Zugriffe nach Mandant, Rolle und Vertraulichkeit. Der Treuhänder liest nur; er
bestätigt und ändert nicht (Rechtematrix A6/A7). Anzeigen, Herunterladen, Ändern, Bestätigen, Verwerfen, Export und verweigerte
Zugriffe werden protokolliert; ohne Eintrag wird die Aktion nicht ausgeführt. Nur der Inhaber sieht das
Zugriffsprotokoll. Es dient dem GeBüV-Nachweis und der Datensicherheit, nicht der Verhaltensauswertung.
Einträge bleiben mindestens bis zum Ende des Geschäftsjahres des Eintrags plus zehn Jahre und, bei
bestätigten pflichtigen oder gesperrten Dokumenten, gegebenenfalls bis zum späteren `aufbewahren_bis`;
bei unbefristeter Aufbewahrung solange das Dokument besteht. Dokumentversionen bleiben solange wie das
Dokument. Einträge werden in dieser Spec weder gelöscht noch pseudonymisiert (Spec 01, Req 10.9).

Das Archiv erstellt Manifeste mit Prüfsummen, Verkettung, Signatur und Zeitstempel. Der Prüflauf vergleicht
Dateien, Datenbank und Manifest und meldet Abweichungen. Die GOVERNANCE-Sperre der Dokumente schützt vor
Versehen, nicht vor Eingriffen mit entsprechend berechtigtem Schlüssel; Manifeste sind produktiv im Modus
COMPLIANCE gesperrt. Die Einrichtung und der erfolgreiche Betrieb dieser Kontrollen sind mit datierten
Nachweisen zu belegen. Prüfsummen und Prüflauf können Abweichungen sichtbar machen.

Beim Mandantenabbau wird zuerst ein Manifest erstellt, danach der Vollexport und erst anschliessend die
Deaktivierung ausgelöst. Sind bis zum Exportzeitpunkt Protokollzeilen noch keinem Manifest zugeordnet, wird
die Deaktivierung abgelehnt; nach dem nächsten Manifest ist ein neuer Vollexport erforderlich.

## Ausnahmen und Notfall

Nach drei fehlgeschlagenen Verarbeitungsversuchen bleibt das Original erhalten und der Fehler wird im
Eingangskorb angezeigt. Ist PDF/A nicht möglich, entscheidet der Inhaber über Archivierung des Originals
oder Verwerfen. Bei Archivierungsfehler bleiben bestätigte Metadaten erhalten; die Archivierung kann
wiederholt werden.

Bei Ausfall oder Abweichung meldet der Treuhänder den Vorfall über den noch festzulegenden Kontaktweg an
die zuständige Rolle. Diese prüft die Sicherung und stellt sie zunächst in einer getrennten Umgebung
wieder her. Es dürfen nur durch ein gültiges Manifest belegte Sicherungen verwendet werden; Objektbestand
und Sperren sind anhand des Inventars zu prüfen und nach erfolgreichem Prüflauf zur Freigabe vorzulegen.
Die versiegelten Notfallunterlagen liegen ausserhalb des Systems und enthalten die Zugänge, nicht diese
Beschreibung. Der Sicherungs- und Wiederherstellungsablauf ist in der
[Wiederherstellungsanleitung](wiederherstellung.md) beschrieben. Die produktive Sicherung und die
wiederkehrende Restore-Probe sind durch Betriebsnachweise zu belegen; diese liegen für diese Fassung noch
nicht vor ([Notfallunterlagen](notfall/notfallunterlagen.md)).

Jede freigegebene Fassung wird mit «gültig ab» als PDF/A im Archiv abgelegt
([Spec 01, Req 16.6](../.kiro/specs/01-archiv-kern/requirements.md)).

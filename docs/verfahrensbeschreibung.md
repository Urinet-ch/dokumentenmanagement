# Verfahrensbeschreibung «Erfassen und Archivieren»

> **Freigegeben durch Fabian am 03.12.2026** (Fassung vom 02.12.2026). Gegenlesen durch den Treuhänder und
> Ablage als PDF/A stehen aus. Gültig ab: 03.12.2026.
> Die beschriebenen Betriebsabläufe sind teilweise noch nicht eingerichtet oder nachgewiesen.

## Eingang und Prüfung

Berechtigte Personen erfassen digitale Dateien, Handyaufnahmen oder Papierbelege. Der Scan zeigt die ganze
Seite, ist lesbar und hat mindestens 300 dpi. Bei aktiver Scanqualitätsprüfung werden Inhaltsseiten unter
290 dpi und nicht leere Seiten mit weniger als 20 erkannten Zeichen im Eingangskorb mit Vorschau und Grund
markiert; die Bestätigung bleibt möglich. Die prüfende Person beurteilt die markierten Seiten und scannt
bei Bedarf erneut. Papieroriginale werden aufbewahrt und nicht vernichtet; das Archiv enthält eine Kopie.

Der vorgesehene Scan-Eingang übernimmt abgeschlossene Übertragungen per SFTP. Das Profil «Stapel» trennt
an QR-Trennblättern; «Einzeln» und «Glas» ergeben je ein Dokument. Deckblätter geben Ordnerhinweise,
Art-Codes schlagen Arten vor. Trenn-, Deck- und Leerseiten bleiben im unveränderten Stapel-Original;
knapp als leer eingestufte Seiten werden gemeldet. Das Stapelprotokoll weist die Seiten und ihre Zuordnung
aus; bei ungültiger Seitenbilanz oder einem Dokument ohne Inhaltsseite wird der Stapel angehalten.
Einzelheiten und Umsetzungsstand: [Scan-Eingang](verfahren/scan-eingang.md).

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

Das tägliche Manifest enthält Prüfsummen, ist verkettet, signiert, zeitgestempelt und gesperrt. Der
monatliche Prüflauf vergleicht Dateien, Datenbank und Manifest und meldet Abweichungen. Die GOVERNANCE-Sperre
der Dokumente schützt vor Versehen, nicht vor Eingriffen mit entsprechend berechtigtem Schlüssel; Manifeste
sind produktiv im Modus COMPLIANCE gesperrt. Prüfsummen und Prüflauf können Abweichungen sichtbar machen.

Beim Mandantenabbau wird zuerst ein Manifest erstellt, danach der Vollexport und erst anschliessend die
Deaktivierung ausgelöst. Sind bis zum Exportzeitpunkt Protokollzeilen noch keinem Manifest zugeordnet, wird
die Deaktivierung abgelehnt; nach dem nächsten Manifest ist ein neuer Vollexport erforderlich.

## Ausnahmen und Notfall

Nach drei fehlgeschlagenen Verarbeitungsversuchen bleibt das Original erhalten und der Fehler wird im
Eingangskorb angezeigt. Ist PDF/A nicht möglich, entscheidet der Inhaber über Archivierung des Originals
oder Verwerfen. Bei Archivierungsfehler bleiben bestätigte Metadaten erhalten; die Archivierung kann
wiederholt werden.

Bei Ausfall oder Abweichung meldet der Treuhänder den Vorfall an `<Kontakt/Kontaktweg; Fabian festlegen>`;
`<beauftragte Rolle; Fabian festlegen>` prüft die Sicherung und stellt sie zunächst in einer getrennten
Umgebung wieder her. Nur durch ein gültiges Manifest belegte Sicherungen verwenden, Objektbestand und
Sperren anhand des Inventars prüfen und nach erfolgreichem Prüflauf zur Freigabe vorlegen. Die versiegelten
Notfallunterlagen liegen ausserhalb des Systems unter `<Ablageort; Fabian festlegen>`; sie enthalten die
Zugänge, nicht diese Beschreibung. Die tägliche verschlüsselte Zweitkopie und die monatliche Restore-Probe
sind vorgesehen; Betriebs- und Wiederherstellungsnachweise stehen noch aus
([Wiederherstellung](wiederherstellung.md), [Notfallunterlagen](notfall/notfallunterlagen.md)).

Jede freigegebene Fassung wird mit «gültig ab» als PDF/A im Archiv abgelegt
([Spec 01, Req 16.6](../.kiro/specs/01-archiv-kern/requirements.md)).

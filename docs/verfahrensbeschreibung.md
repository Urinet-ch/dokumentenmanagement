# Verfahrensbeschreibung «Erfassen und Archivieren»

| Version | Entwurf vom 11.12.2026 | Stand | 11.12.2026 |
| --- | --- | --- | --- |
| Gültig ab | nach Freigabe durch Fabian | Status | Prüfung durch Fabian und Treuhänder; kein Betriebsnachweis |

## Inhaltsverzeichnis

1. [Zweck und Geltungsbereich](#1-zweck-und-geltungsbereich)
2. [Erfassen und Prüfen](#2-erfassen-und-prüfen)
3. [Bestätigen und Archivieren](#3-bestätigen-und-archivieren)
4. [Zugriffe und Kontrollen](#4-zugriffe-und-kontrollen)
5. [Ausnahmen und Notfall](#5-ausnahmen-und-notfall)
6. [Offen für Fabian](#offen-für-fabian)

## 1. Zweck und Geltungsbereich

Das Archiv erfasst Belege und Geschäftsdokumente einmalig und bewahrt empfangene Dateien unverändert, eine
durchsuchbare PDF/A-Fassung und bestätigte Metadaten auf. Es ist eine Kopie: Papieroriginale werden nicht wegen
der Digitalisierung vernichtet. Unterschriebene Verträge, Policen und die Jahresrechnung bleiben im Original.
Wissensquellen und Wissensseiten sind keine Buchungsbelege oder Geschäftsbücher nach GeBüV und nicht
aufbewahrungspflichtig.

Stufe B bezeichnet den Produktivbetrieb auf derselben VPS wie Stufe A; eine zweite VPS ist nicht vorgesehen.
Der Auftrag vom 11.12.2026 sieht den Wechsel am 17.12. und Go sowie Stichtag am 18.12.2026 vor. Das sind
Zieltermine, kein Nachweis eines erfolgten Wechsels oder Go. Vor dokumentiertem Go werden keine echten Belege
produktiv erfasst.

## 2. Erfassen und Prüfen

Berechtigte Personen laden Dateien hoch, fotografieren Belege oder erfassen Papier über den Scan-Eingang. Scans
zeigen die ganze Seite, sind lesbar und haben mindestens 300 dpi. Profile, Trennblätter, Seitenbilanz und
Stapelprotokoll beschreibt der [Anhang zum Scan-Eingang](verfahren/scan-eingang.md); Scanner und Übertragungsweg
sind vor dem produktiven Einsatz einzurichten und nachzuweisen.

Aufnahmen ohne Anmeldung bleiben lokal, bis eine angemeldete Person sie ausdrücklich übernimmt oder ablehnt.
Ohne Entscheid gibt es weder Zuordnung noch Upload. Das Archiv prüft empfangene Dateien, erzeugt OCR-Volltext und
PDF/A; Metadatenvorschläge ersetzen keine Prüfung.

Im Eingangskorb prüft eine berechtigte Person Datei, Lesbarkeit, Vorschläge, Art, Vertraulichkeit, Pflichtfelder
und Hinweise. Das Geschäftsjahr leitet sich aus dem Belegdatum und dem mandantenspezifischen Geschäftsjahresende
ab. Mit Recht A12 kann bei fehlendem Partner ein Kontakt angelegt oder ein ähnlicher aktiver Kontakt ausgewählt
werden. Erst bei Bestätigung wird er dem Dokument zugeordnet; der Kontakt bleibt auch bei verworfenem Entwurf.

Eine Datei mit bekannter Prüfsumme wird nicht nochmals aufgenommen. Fachliche Dubletten erscheinen mit Warnung
und, soweit sichtbar, Verweis auf den Beleg. Automatisches Verwerfen gibt es nicht: Recht A7 erlaubt die
Entscheidung über Verknüpfen oder «kein Duplikat», Recht A9 zusätzlich das Verwerfen. Eine offene sichere
Dublette muss vor der Bestätigung entschieden werden.

## 3. Bestätigen und Archivieren

Eine berechtigte Person bestätigt das vollständig geprüfte Dokument; ohne Pflichtfelder keine Bestätigung. Bis
zur Bestätigung der Dokumentart gilt `PERSONAL`. Das Archiv speichert Datei, Arbeitsfassung und PDF/A. «Archiviert»
gilt erst nach erfolgreicher Ablage und gegebenenfalls erforderlicher Sperre.

Die Aufbewahrungsfrist richtet sich nach Art und massgeblichem Datum; Sperren werden nie verkürzt. Änderungen
an Metadaten brauchen einen Grund und werden versioniert. Nach Fristablauf löscht das System nicht automatisch.

## 4. Zugriffe und Kontrollen

Zugriffe richten sich nach Mandant, Rolle und Vertraulichkeit. Der Treuhänder liest, bestätigt und ändert nicht;
nur der Inhaber sieht das Zugriffsprotokoll. Anzeigen, Herunterladen, Änderungen, Bestätigungen, Verwerfen,
Exporte und verweigerte Zugriffe werden protokolliert; ohne erforderlichen Eintrag wird die Aktion nicht
ausgeführt. Das Protokoll dient dem GeBüV-Nachweis und der Datensicherheit, nicht der Verhaltensauswertung.
Einträge bleiben mindestens bis zum Ende des Geschäftsjahres ihres Eintrags plus zehn Jahre erhalten und bei
pflichtigen oder gesperrten Dokumenten gegebenenfalls länger.

Tägliche Manifeste enthalten Prüfsummen, Verkettung, Signatur und Zeitstempel; monatliche Prüfläufe gleichen
Dateien, Datenbank und Manifest ab. Die vorgesehene tägliche Sicherung schreibt eine verschlüsselte Zweitkopie;
eine monatliche Restore-Probe prüft die Wiederherstellbarkeit. Einrichtung und Betrieb sind separat nachzuweisen.
Die produktive API hängt vom Werkzeug-Dienst ab, den die Probe nicht enthält; während der Probe wird die API im
Wartungsfenster unterbrochen. Gesundheit und Wiederanlauf der Dienste sind zu prüfen.

## 5. Ausnahmen und Notfall

Nach gescheiterter Verarbeitung bleibt die Datei erhalten; der Fehler erscheint im Eingangskorb. Ist PDF/A nicht
möglich, entscheidet der Inhaber über Archivierung des Originals oder Verwerfen. Bei Archivierungsfehler bleiben
bestätigte Metadaten erhalten und ein erneuter Versuch ist möglich.

Bei Ausfall wird der Notfallkontakt informiert. Die Wiederherstellung beginnt mit der Prüfung von Sicherung und
Manifest in einer getrennten Umgebung. Dateien, Anmeldung, Objektbestand und Sperren werden kontrolliert; erst
nach erfolgreichem Prüflauf wird freigegeben. Versiegelte Notfallunterlagen liegen ausserhalb des Systems.
Geheimnisse gehören nicht in diese Beschreibung, Meldungen oder Protokolle. Details: [Wiederherstellung](wiederherstellung.md)
und [Notfallunterlagen](notfall/notfallunterlagen.md).

## Offen für Fabian

- Wechsel, Go/No-go und tatsächlichen Stichtag mit Betriebsnachweisen dokumentieren; die abweichenden Termine in
  Spec 01 und Spec 09 separat nachführen.
- Notfallkontakt, zuständige Rollen und Verwahrungsort festlegen; Notfallunterlagen ausfüllen, versiegeln und
  ihre Erreichbarkeit prüfen.
- Scannerprofile und produktiven Übertragungsweg einrichten und nachweisen.
- Zweitkopie, vollständige Restore-Probe, Überwachung und Wiederanlauf einschliesslich Werkzeug-Dienst belegen.
- Diese Fassung prüfen und freigeben, mit dem Treuhänder gegenlesen und danach mit «gültig ab» als PDF/A ablegen.

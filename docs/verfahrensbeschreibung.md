# Verfahrensbeschreibung «Erfassen und Archivieren»

| Version | 1.0 | Stand | 19.12.2026 |
| --- | --- | --- | --- |
| Gültig ab | 21.12.2026 | Freigabe durch / am | Fabian, 20.12.2026 |
| Gegenlesen Treuhänder / am |  | Status | freigegeben; kein Betriebsnachweis |

Fabian hat die aktuelle Fassung am 20.12.2026 freigegeben. Offen ist nur das Gegenlesen durch den Treuhänder
nach dem Go bis spätestens 31.01.2027.

## Inhaltsverzeichnis

1. [Zweck und Geltungsbereich](#1-zweck-und-geltungsbereich)
2. [Erfassen und Prüfen](#2-erfassen-und-prüfen)
3. [Bestätigen und Archivieren](#3-bestätigen-und-archivieren)
4. [Zugriffe und Kontrollen](#4-zugriffe-und-kontrollen)
5. [Ausnahmen und Notfall](#5-ausnahmen-und-notfall)
6. [Noch auszuführen](#noch-auszuführen)

## 1. Zweck und Geltungsbereich

Das Archiv erfasst Belege und Geschäftsdokumente einmalig und bewahrt empfangene Dateien unverändert, eine
durchsuchbare PDF/A-Fassung und bestätigte Metadaten auf. Es ist eine Kopie: Papieroriginale werden nicht wegen
der Digitalisierung vernichtet. Unterschriebene Verträge, Policen und die Jahresrechnung bleiben im Original.
Wissensquellen und Wissensseiten sind keine Buchungsbelege oder Geschäftsbücher nach GeBüV und nicht
aufbewahrungspflichtig.

Der vorgesehene Produktivbetrieb und frühere Zieltermine sind kein Nachweis eines erfolgten Go. Vor
dokumentiertem Go werden keine echten Belege produktiv erfasst.

## 2. Erfassen und Prüfen

Berechtigte Personen laden Dateien hoch, fotografieren Belege oder erfassen Papier über den SFTP-Scan-Eingang.
Scans zeigen die ganze Seite, sind lesbar und haben mindestens 300 dpi. Trennblätter, Seitenbilanz und
Stapelprotokoll beschreibt der [Anhang zum Scan-Eingang](verfahren/scan-eingang.md); die produktive Einrichtung
ist separat nachzuweisen.

E-Mails können über ein Mandantenpostfach oder ein optionales Sammelpostfach eingehen. Im Sammelpostfach bestimmt
die vom Empfangsserver bestätigte und genau einem aktiven Mandanten zugeordnete Absenderadresse den Mandanten;
der Betreff ist nur eine Gegenprobe. Unbestätigte oder nicht zugeordnete Absender und widersprüchliche
Mandantenangaben im Betreff kommen in Quarantäne. Die Inhaberin oder der Inhaber pflegt die zugelassenen
Absenderadressen; die Liste gilt auch für das separate Mandantenpostfach. Einrichtung und Betrieb des
Mail-Eingangs sind separat nachzuweisen.

Aufnahmen ohne Anmeldung bleiben lokal, bis eine angemeldete Person sie ausdrücklich übernimmt oder ablehnt.
Ohne Entscheid gibt es weder Zuordnung noch Upload. Das Archiv prüft empfangene Dateien, erzeugt bei Bedarf
Texterkennung und eine durchsuchbare PDF/A-Fassung. KI-Vorschläge für Angaben wie Art, Datum und Partner
ersetzen keine Prüfung; auch lokal vorbereitete Vorschläge müssen geprüft und bestätigt werden.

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

Tägliche Manifeste enthalten Prüfsummen, Verkettung und Signatur. Ein unabhängiger Zeitstempel ist Pflicht; ein
zweiter Dienst stempelt denselben Prüfwert. Fehlt nach den Wiederholungen nur einer der Zeitstempel, bleibt das
Manifest mit dem anderen gültigen Zeitstempel erhalten; der fehlende Stempel wird im Prüfbericht ausgewiesen. Ohne
gültigen Zeitstempel gilt das Manifest als fehlend und löst einen Alarm aus.
Monatliche Prüfläufe gleichen Dateien, Datenbank und Manifeste ab. Die vorgesehene tägliche Sicherung umfasst
Datenbanken, Anmeldung, Dateien und Manifest-Schlüssel und schreibt eine verschlüsselte Zweitkopie. Eine monatliche
Restore-Probe prüft die Wiederherstellbarkeit. Einrichtung, regelmässiger Betrieb und vollständige
Wiederherstellung aus der Zweitkopie sind separat nachzuweisen.

## 5. Ausnahmen und Notfall

Nach gescheiterter Verarbeitung bleibt die Datei erhalten; der Fehler erscheint im Eingangskorb. Ist PDF/A nicht
möglich, entscheidet der Inhaber über Archivierung des Originals oder Verwerfen. Bei Archivierungsfehler bleiben
bestätigte Metadaten erhalten und ein erneuter Versuch ist möglich.

Bei Ausfall informiert der Treuhänder den Notfallkontakt aus dem privaten Notfallformular. Dieser übernimmt
den Ablauf, auch wenn der Inhaber nicht erreichbar ist. Kontaktweg und Aufbewahrungsort stehen ausschliesslich im
Formular. Der Notfallkontakt prüft Sicherung und Manifest und lässt zunächst in einer getrennten Umgebung
wiederherstellen. Dateien, Anmeldung, Bestand und Sperren werden kontrolliert; erst nach erfolgreichem
Prüflauf und vollständigen Betriebsnachweisen gibt er den Betrieb frei. Die derzeit offenen Grenzen des
Wiederaufbauverfahrens sind in der [Wiederherstellungsanleitung](wiederherstellung.md) ausdrücklich benannt.
Geheimnisse gehören nicht in diese Beschreibung, Meldungen oder Protokolle. Details:
[Notfallunterlagen](notfall/notfallunterlagen.md).

## Noch auszuführen

- Die freigegebene Fassung nach dem Go bis spätestens 31.01.2027 durch den Treuhänder gegenlesen lassen.

Nach Freigabe wird jede Fassung mit «gültig ab» als PDF/A im Archiv abgelegt. Betriebsnachweise und die
Befüllung, Versiegelung und Übung der Notfallunterlagen sind auszuführende Aufgaben, keine offenen
Entscheide über dieses Verfahren.

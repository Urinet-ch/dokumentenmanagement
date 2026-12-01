# Verfahrensbeschreibung «Erfassen und Archivieren»

**Ergänzungsvorschlag, noch nicht inhaltlich freigegeben.** Die bisherige Freigabe vom 26.11.2026 gilt für die
vorherige Fassung; diese Ergänzung wird erst nach inhaltlicher Prüfung und Freigabe verbindlich. Das Gegenlesen
durch den Treuhänder folgt. Dieses Dokument ist keine rechtliche Zusicherung. Die freigegebene Hauptbeschreibung soll
höchstens zwei Seiten umfassen und als PDF/A im Archiv liegen
([Spec 01, Req 16.6](../.kiro/specs/01-archiv-kern/requirements.md#requirement-16-betrieb-sicherung-und-dokumentation-ohne-konzept-id-nicht-funktional),
[Aufgabe 5.7](../.kiro/specs/01-archiv-kern/tasks.md)).

## Eingänge und Erfassen

Berechtigte Personen laden digitale Dateien hoch oder erfassen Papier mit dem Handy. Ein Scan soll die ganze Seite
lesbar und mit mindestens 300 dpi zeigen. Für jede empfangene Datei werden SHA-256 und Empfangszeit festgehalten;
Dubletten werden je Mandant geprüft ([Spec 01, Req 3.1–3.4, 4.2–4.7, 6.1](../.kiro/specs/01-archiv-kern/requirements.md)).

## Scan-Stapel, Dubletten und Papier

Die Profile «Stapel», «Einzeln» und «Glas» bestimmen den Verarbeitungsweg. «Stapel» trennt mit QR-Trennblättern,
«Einzeln» und «Glas» erzeugen je ein Dokument. Trennblätter gehören nicht zum Dokument; Deckblätter geben einen
Ordnerhinweis, ein Art-Code schlägt die Art vor. Der Generator erstellt Blätter für beidseitigen Druck auf
farbiges Papier mit gleichem QR-Code auf Vorder- und Rückseite.

Das Stapelprotokoll enthält Empfang, Profil, Prüfsumme, Seitenzahlen (Inhalt, Trennblatt, Deckblatt, leer),
Dokumente mit Seitenbereichen und Meldungen, aber keine Inhalte oder Dateinamen. Die Seitenbilanz muss der
Gesamtseitenzahl des Originals entsprechen; jedes Dokument braucht eine Inhaltsseite, sonst wird der Stapel
angehalten. Leerseiten werden aus Dokumenten entfernt, bleiben im Original; als leer eingestufte Seiten mit
messbarem Tintenanteil über null und unter der Leerschwelle werden als «knapp leer» gemeldet.

Fachliche Dubletten werden nur vorgeschlagen; eine berechtigte Person entscheidet über Verknüpfung oder Verwerfen.
Papieroriginale werden nicht vernichtet; unterschriebene Verträge, Policen und die Jahresrechnung bleiben im
Original. Das Stapel-Original wird nicht verändert; Seiten verworfener Dokumente bleiben darin, solange es
gesperrt aufbewahrt wird. Werden alle Stapeldokumente verworfen, wird das Original nach Protokollierung gelöscht.

Einzelheiten zum Scan-Eingang stehen im [Anhang «Scan-Eingang»](verfahren/scan-eingang.md). Die SFTP-Übernahme
und die Anzeige der Stapel in der Web-App sind gemäss Design, Umsetzung in Arbeit.

## Verarbeitung und Prüfung

Der Worker erzeugt PDF/A und Volltext. Ist keine PDF/A-Fassung möglich, entscheidet der Inhaber über Archivierung
des Originals oder Verwerfen. Nach drei Fehlversuchen bleibt der Vorgang mit Fehlertext im Eingangskorb; das
Original bleibt erhalten ([Spec 01, Req 5.1–5.4, 5.9](../.kiro/specs/01-archiv-kern/requirements.md)).

Eine berechtigte Person prüft im Eingangskorb Vorschläge, Art und Pflichtfelder; ohne Pflichtfelder keine
Bestätigung. Dabei wird die Aufbewahrungsfrist berechnet und die Archivierung eingereiht. Bis zur Bestätigung der
Art gilt das Dokument als `PERSONAL` und unterliegt der entsprechenden Sichtbarkeitsregel
([Spec 01, Req 2.21, 8.1–8.3, 9.3](../.kiro/specs/01-archiv-kern/requirements.md)).

## Archivieren und Aufbewahren

Der Archivierungsauftrag legt Original, Arbeitsfassung und PDF/A ab; `ARCHIVIERT` gilt erst nach erfolgreicher
Ablage und erforderlicher Sperre. Gesetzlich aufbewahrungspflichtige Arten werden bis `aufbewahren_bis` gesperrt,
andere ohne Pflichtsperre abgelegt. Bestehende Sperren werden nie verkürzt. Die Frist wird bei Bestätigung aus Art
und massgeblichen Daten berechnet; nach Fristablauf löscht dieses Verfahren nicht automatisch. Wissensquellen und
Wissensseiten sind keine Buchungsbelege oder Geschäftsbücher nach GeBüV und nicht aufbewahrungspflichtig
([Spec 01, Req 9.3 und 9.9](../.kiro/specs/01-archiv-kern/requirements.md),
[Spec 04, Req 1.6](../.kiro/specs/04-wissensbasis/requirements.md)).

## Rollen und Protokollierung

Die verbindliche Rechtematrix regelt Aktionen nach Rolle, Mandant und Vertraulichkeit; Treuhänder lesen, bestätigen
oder ändern nicht. Anzeigen, Downloads, Änderungen, Bestätigungen, Verwerfen, Export und verweigerte Zugriffe
werden protokolliert; ohne Eintrag wird die Aktion nicht ausgeführt. Nur der Inhaber sieht das append-only
Zugriffsprotokoll. Es dient dem Nachweis und der Datensicherheit, nicht der Verhaltensauswertung. Einträge bleiben
mindestens bis zum Ende des Geschäftsjahres plus zehn Jahre erhalten, bei pflichtigen oder gesperrten Dokumenten
gegebenenfalls länger; Versionen bleiben so lange wie das Dokument
([Spec 01, Req 2.3, 2.6, 10.1–10.3, 10.7–10.9](../.kiro/specs/01-archiv-kern/requirements.md)).

## Manifest, Sicherung und Wiederherstellung

Das tägliche Manifest enthält Prüfsummen, ist verkettet, signiert, zeitgestempelt und gesperrt. Der monatliche
Prüflauf vergleicht Dateien, Datenbank und Manifest und meldet Abweichungen
([Spec 01, Req 15.1–15.5](../.kiro/specs/01-archiv-kern/requirements.md)).

Die Spec sieht tägliche verschlüsselte Sicherungen und wiederkehrende Restore-Proben vor; der Betriebsnachweis
steht noch aus. Wiederherstellungen werden zuerst in einer getrennten Testumgebung geprüft, einschliesslich
Objektbestand und Manifest. Schlüssel und Zugänge gehören nicht in dieses Dokument
([Spec 01, Req 16.2–16.3, 16.8](../.kiro/specs/01-archiv-kern/requirements.md),
[Wiederherstellung](wiederherstellung.md)).

## Notfall und Verwahrung (Entscheide 26.11.2026)

Notfallkontakt, Ablauf und Verwahrungsort stehen ausschliesslich in den versiegelten Notfallunterlagen, nicht im
Repository. Schlüssel und Zugänge werden hier nicht festgehalten. Der Inhaber gibt die Beschreibung frei; sie gilt
ab dem Merge. Das Gegenlesen durch den Treuhänder und die Ablage der freigegebenen Fassung als PDF/A im Archiv sind
Folgeschritte (Req 16.6).

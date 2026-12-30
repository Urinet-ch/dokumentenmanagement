# Personendaten im Zugriffsprotokoll

## Auskunftsexport

Der Inhaber kann die Einträge einer bekannten Benutzerkennung im eigenen Mandanten als JSON-Datei exportieren. Dazu
zählen Einträge, bei denen die Kennung entweder in `benutzer` oder als Webseiten-Bearbeiter in `bearbeiter`
(`<webseite>/<bearbeiter>`) steht. Die Kennung wird im Body und nicht in der URL übermittelt:

```text
POST /api/v1/protokoll/auskunft
```

Der JSON-Body enthält die Kennung:

```json
{"benutzer":"<kennung>"}
```

Der Endpunkt verlangt Rolle `inhaber` und Aktion A13. Er liefert chronologisch geordnet nur Zeilen, deren `benutzer`
oder `bearbeiter` exakt der Kennung im Anfragekörper entspricht. Jede Zeile enthält `benutzer` und `bearbeiter`
(`bearbeiter` ist bei normalen Benutzeraktionen leer), soweit vorhanden den zugehörigen Namen und die Rolle,
Aktion, Zeitpunkt, Dokument-ID, IP-Adresse und
Protokolldetails. Der Export selbst wird als `PROTOKOLL_EINSICHT` mit
`protokollEinsicht.export=true` protokolliert; der Filterwert wird nicht gespeichert. Eine im eigenen Mandanten
unbekannte Kennung – auch eine Kennung aus einem anderen Mandanten – ergibt 404. Andere Rollen erhalten 403.
Name und Rolle stammen aus dem Verzeichnisstand zum Eintrag; fehlt ein früherer Verzeichnisstand, wird die erste
vorhandene Verzeichniszeile verwendet. Bei Treffern über `bearbeiter` gilt dessen Verzeichniszeile; sonst hat eine
im Protokolleintrag gespeicherte Rolle Vorrang.

Der Export ist ein technischer Auszug aus dem Zugriffsprotokoll, keine vollständige DSG-Auskunft über alle Datenorte.
Er enthält nicht Einträge, in denen eine Person nur in den Protokolldetails erwähnt wird, automatisch zugeordnete
Zugriffe über Lese-Tokens (`token:<id>`) oder Zeilen ihres Benutzerverzeichnisses. Eine bekannte Tokenkennung kann
separat abgefragt werden, wenn sie im Benutzerverzeichnis des Mandanten steht. Die Protokolldetails können weitere Personen
betreffen, etwa die Kennung und Rolle eines Verwaltungsziels (`ziel`, `rolleAlt`, `rolleNeu`), den Halter eines
API-Tokens (`halter`) oder ein Tailnet-Login (`tailnetLogin`). Auch Dokument- und IP-Angaben können Rückschlüsse auf
weitere Personen erlauben. Kontakt-IDs in `kontakte` können auf Personen verweisen; Änderungen an der
Fachkonfiguration können in `konfiguration.aenderungen` alte und neue Werte enthalten. Der Inhaber prüft die Details
vor der Weitergabe.

## Austritt und Aufbewahrung

Der Inhaber erfasst den Austritt über `POST /api/v1/protokoll/benutzer/{benutzer}/austritt`. Das Benutzerverzeichnis
erhält dafür eine neue Zeile mit Anlass `AUSTRITT`; frühere Zeilen werden nicht geändert. Damit endet die aktuelle
Zuordnung, die historischen Namen und Rollen bleiben für die Einsicht während der Aufbewahrungsfrist verfügbar.

Die Mindestfrist eines Protokolleintrags ist das spätere Datum aus:

- dem Ende des Geschäftsjahres des Eintrags plus zehn Jahre; und
- dem aktuellen `aufbewahren_bis` eines bestätigten, pflichtigen oder gesperrten Dokuments, sofern die Zeile auf ein
  solches Dokument verweist. Bei unbefristeter Aufbewahrung gilt die Bindung, solange das Dokument besteht.

Für andere Protokolleinträge gilt nur die erste Frist. Die Tabelle `zugriff_protokoll` ist append-only und ihre
Zeilenhashes werden in den Manifesten festgehalten. Das Benutzerverzeichnis ist ebenfalls append-only. Es gibt keinen
Lösch- oder Pseudonymisierungsweg für Protokolleinträge oder Verzeichniszeilen.

## Pseudonymisierung nach Frist

Nach Ablauf dieser Fristen gibt es derzeit keinen freigegebenen automatischen oder manuellen Pseudonymisierungslauf.
Die bestehende Regel in Spec 01, Requirement 10.9, untersagt Pseudonymisierung; Spec 08 lässt die spätere Behandlung
der Protokolleinträge und Benutzerverzeichnisdaten ausdrücklich offen. Ein direktes Ändern oder Löschen von
`zugriff_protokoll` würde die Manifestnachweise ungültig machen. Ein Austritt ist daher keine Pseudonymisierung und
verkürzt keine Aufbewahrungsfrist.

Bis zu einem dokumentierten Entscheid mit angepassten Anforderungen und einem geprüften Verfahren dürfen weder
Protokollzeilen noch Benutzerverzeichnisdaten manuell geändert oder gelöscht werden. Insbesondere darf ein
abgelaufener Eintrag nicht durch SQL oder einen Datenbankzugang pseudonymisiert werden. Der weitere Lösch- oder
Pseudonymisierungsweg muss vor Umsetzung die Fristberechnung, die betroffenen Felder, den Erhalt der Manifest- und
Hashnachweise sowie das erneute Prüfen nach einer Wiederherstellung festlegen.

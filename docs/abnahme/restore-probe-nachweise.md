# Entwurf: Nachweise zur Restore-Probe

Stand: 10.12.2026. Dieser Entwurf sammelt den derzeit sichtbaren Workflow-Stand
für die Aufgaben 31.4, 31.11, 31.14 und 31.15. Er ist kein Betriebsnachweis,
setzt keine Haken in `tasks.md` und ersetzt keine Prüfung durch Fabian auf dem
System. Die Workflow-Abfragen erfolgten lesend im Repository
`Urinet-ch/maintenance`; dokumentiert werden nur Lauf-IDs, Status, Zähler und
Datum.

## Vorhandene Workflow-Läufe

| Lauf-ID | Datum | Status | Artefakte | Lauf-ID der Probe | Sammlung verworfen |
|---:|---|---|---:|---|---|
| `47686031265` | 06.12.2026 | grün | 10 | `lauf-20261206T003000Z-1940030` | nein |
| `47718663850` | 06.12.2026 | grün | 10 | `lauf-20261206T003000Z-1940030` | nein |

Beide Statusartefakte nennen dieselbe Probe-Lauf-ID und dieselben Zähler. Die
Läufe belegen, dass der Workflow für diese Probe ein grünes Statusartefakt mit
zehn registrierten Artefakten ausgegeben hat. Sie belegen für sich allein
weder alle manuellen Abnahmekriterien noch die negativen Fehlerfälle.

## Nachweisstand und offene Systemprüfungen

### 31.4 – Sicherung mit Zweitkopie und Restore-Probe

**Vorhanden:** Die beiden grünen Workflow-Läufe oben weisen eine erfolgreiche
Restore-Probe mit zehn Artefakten aus.

**Noch durch Fabian zu prüfen:** Mit synthetischen Testdaten feststellen und im
Wechselprotokoll festhalten, dass `backup`, `check` und `restore` erfolgreich
sind und dass `forget` mit dem täglichen, nur anfügenden Schlüssel scheitert.
Die beiden grünen Probe-Läufe belegen diese `forget`-Sperre nicht. Laufzeit,
Speicherverbrauch und Länge des Wartungsfensters für den ersten Lauf messen
und nach Aufgabe 31.4 protokollieren. Keine echten Belege oder Zugangsdaten in
den Nachweis übernehmen.

### 31.11 – Gate für mehrere Artefakte und `probe starten`

**Vorhanden:** Die Statusartefakte nennen je zehn Artefakte und denselben
Probe-Lauf. Daraus geht nicht hervor, ob die Fehlerfälle des Gates geprüft
wurden.

**Noch durch Fabian zu prüfen:** Den freigegebenen Systemtest für fehlende und
überzählige Artefakte durchführen. Bei unvollständiger Sammlung muss das Gate
rot enden, bevor `probe starten` läuft; dabei darf `api` nicht angehalten
werden. Auch doppelten Hash und Ablauf der Sammelfrist prüfen. Nach jedem
Abbruch muss `api` wieder laufen und es darf kein Klartext der Sammlung
zurückbleiben. Nur Lauf-IDs, Ergebnis und Zähler festhalten.

### 31.14 – maintenance-Workflow der Restore-Probe

**Vorhanden:** Die zwei dokumentierten Läufe waren manuell ausgelöst und
endeten grün. Sie belegen keine geplante Ausführung und keinen Fehlerfall mit
fehlendem Artefakt.

**Noch durch Fabian zu prüfen:** Im freigegebenen Testlauf ein erwartetes
Artefakt auslassen. Der Workflow muss rot enden, ohne `probe starten`
aufzurufen und ohne `api` anzuhalten. Zusätzlich den geplanten Rhythmus und
`workflow_dispatch`, die Abbruchbehandlung sowie den Alarm für einen roten
Lauf, eine verworfene Sammlung und einen letzten grünen Lauf älter als 35
Tage prüfen. Die gemessene Übertragungs- und Probezeit bestimmt die
Zeitgrenze; Ergebnis und Zähler, keine Inhalte, protokollieren.

### 31.15 – Probe-Schlüssel und Hash-Spiegel

**Vorhanden:** Ein grünes Probe-Statusartefakt bestätigt nicht die Ablage-,
Rechte- oder Trennungsvorgaben für Schlüssel und Spiegel.

**Noch durch Fabian zu prüfen:** Auf der VPS feststellen, dass der private
Probe-Schlüssel nur für `root` lesbar und in keinen Container eingebunden
ist; der öffentliche Schlüssel ist als Empfänger eingerichtet. Den
Hash-Schreibweg und den Spiegel so prüfen, dass nur der vorgesehene
Schreibdienst den Spiegel ändern kann und weder das Gate noch der
Probe-Schlüssel Hashes oder Lauf-Manifeste verändern kann. Den
Format-/Quellfehlerpfad und den Erhalt der Hashes prüfen, solange ein
Lauf-Manifest sie referenziert. Im Wechselprotokoll nur Namen und Prüfergebnis
festhalten, niemals Schlüssel, Hashwerte, Adressen oder Pfade.

## Abschluss

Keine Aufgabe ist durch diesen Entwurf abgenommen. Fabian trägt die
Systemprüfungen und ihre Nachweise im Wechselprotokoll ein; die Checkboxen der
Aufgaben bleiben bis dahin offen.

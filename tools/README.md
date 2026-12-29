# Werkzeuge

| Pfad | Zweck |
| --- | --- |
| `mandant-lokal.py` | Hilfsskript zum Anlegen eines synthetischen Mandanten und Einspielen eines Konfigurationsexports im Profil `lokal` |
| `test_mandant_lokal.py` | Tests zum Hilfsskript: `python3 -m unittest tools/test_mandant_lokal.py` |
| `archiv_client.py` | Client für Generator-Uploads und Quellimporte (Spec 01, Req 11.4, 11.5, 11.9, 11.13; Spec 09, Req 10.7) |
| `test_archiv_client.py` | Tests zum Client: `python3 -m unittest tools/test_archiv_client.py` |
| `archiv_lesen.py` | Abfrage-Skript für den Lesezugriff per Lese-Token vom Mac: suchen, zeigen, holen (Spec 15, Req 9); Anleitung unten, «Lesezugriff vom Mac» |
| `tests/test_archiv_lesen.py` | Tests zum Abfrage-Skript mit lokalem Testserver und Schlüsselbund-Attrappe: `python3 -m unittest tools/tests/test_archiv_lesen.py` |
| `lese_token_probe.py` | Vorbereitete Lese-Token-Probe für Spec 15, Aufgabe 51.3; Anleitung unten |
| `tests/test_lese_token_probe.py` | Tests der Probe mit lokalen HTTP-Attrappen: `python3 -m unittest tools/tests/test_lese_token_probe.py` |
| `test_pruefe_speicherbudget.py` | Tests für das Deploy-Speicherbudget: `python3 -m unittest tools/test_pruefe_speicherbudget.py` |
| `tests/` | Dockerfreie Werkzeugtests mit Standardbibliothek; der bestehende CI-Schritt führt `python3 -m unittest tools/tests/test_*.py` aus. |
| `migration_probe.py` | Manuelle Migrationsprobe mit synthetischem Bestand in einer lokalen Wegwerf-Datenbank; Details: [`docs/betrieb/migration-probe.md`](../docs/betrieb/migration-probe.md), Tests: `python3 -m unittest tools/tests/test_migration_probe.py` |
| `wechsel/vorflug.sh` | Vorflug-Prüfung vor dem Deploy: Secrets/Variablen des Deploy-Workflows vorhanden und gültig, lesend, ohne Werte ([Anleitung](../docs/betrieb/vorflug.md)); Tests: `tools/tests/vorflug-test.sh` |
| `restore-alarm-test/` | Isolierter Test der Monitoring-Regel für den 35-Tage-Alarm mit synthetischen Zeitreihen |
| `wechsel/` | Trockenlauf-Werkzeuge für Eingänge, frische Compose-Volumes und sichere S3-Bereinigung/-Prüfung; Details unter [`docs/betrieb/wechsel-stufe-b.md`](../docs/betrieb/wechsel-stufe-b.md) |
| `pruefe_compose_konsistenz.py` | Statische Prüfung von Compose und Keycloak-Vorlagen; startet keine Dienste |
| `traefik_rauchtest.py` | Lokaler Laufzeittest aller Traefik-Router mit synthetischen Diensten; Details unter `docs/betrieb/traefik-rauchtest.md` |
| `test_traefik_rauchtest.py` | Dockerfreie Tests zur Ableitung der lokalen Traefik-Konfiguration |
| `erzeuge_app_icon.py` | Erzeugt das App-Icon (SVG-Vorlagen unter `docs/oberflaeche/app-icon/`, PNG und ICO unter `frontend/public/`); Beschreibung in `docs/oberflaeche/README.md`, Abschnitt «App-Icon» |
| `pruefe_dokumentverweise.py` | Prüft lokale Markdown-Links und Dateiverweise unter `docs/` und `deploy/` |
| `pruefe_betriebsdoku.py` | Prüft Betriebsdokumente auf Verweise, Admin-Kommandos und Variablennamen |
| `golden_synth/` | Generator für synthetische Golden-Belege (Req 0.10) |
| `crm/` | synthetischer Beispiel-Export 21.CRM |
| `last/` | Lastskripte (Stufe B, Aufgabe 5.11): Upload, Suche, Handy-Foto (JPEG oder HEIC); `--begleit-pdf` reiht für die HEIC-Messung einen synthetischen 20-seitigen Scan ein; `--aufwaermen` für Anfragen, die nicht zählen; Tests in `test_last.py` |
| `last/testdaten_erzeugen.py` | Erzeugt lokal und ohne Netzwerk in einem neuen geschützten Ordner einen 20-seitigen Bildscan und ein synthetisches 12-MP-JPEG |
| `last/test_testdaten_erzeugen.py` | Prüft Scan-Grösse, Seitenzahl, fehlende Textebene, Fotoauflösung und Dateirechte: `python3 -m unittest tools/last/test_testdaten_erzeugen.py` |

## Wechsel Stufe A/B

```sh
python3 -m unittest tools/wechsel/test_wechsel.py
```

Die Tests verwenden S3- und Docker-Attrappen und greifen weder auf MinIO noch auf ein Docker- oder S3-System zu.
Der bestehende CI-Compose-Testlauf nimmt diese Suite über `load_tests` auf; Änderungen an Workflow-Dateien sind
nicht erforderlich. Die Betriebswerkzeuge starten standardmässig als Trockenlauf; die Ausführung und Löschung
benötigen getrennte, ausdrückliche Optionen. Details und Grenzen stehen im
[Wechseldrehbuch](../docs/betrieb/wechsel-stufe-b.md).

## Compose-Konsistenzprüfung

```sh
python3 tools/pruefe_compose_konsistenz.py
python3 tools/pruefe_compose_konsistenz.py --json
python3 -m unittest tools/test_pruefe_compose_konsistenz.py
```

Die Prüfung verwendet Python und Docker Compose zur lokalen Konfigurationsauswertung ohne Interpolation; sie
startet und verändert keine Container. Sie meldet fehlende Healthchecks, Ressourcen- und Netzvorgaben,
Public-Router/Drosselung, Image-Digests und mögliche Klartextwerte in Umgebungsvariablen und Keycloak-Skripten.
Exit `0` bedeutet keine Befunde, `1` Befunde und `2` einen Ausführungsfehler. JSON enthält `befunde` mit
`code`, `ort` und `meldung`; Werte möglicher Geheimnisse werden nicht ausgegeben.

Die Klartextprüfung ist eine namensbasierte Heuristik, kein vollständiger Secret-Scan. Sie prüft weder Laufzeitwerte
noch die Wirksamkeit von Healthchecks, Routerregeln und Limits. Dienstimages ohne Digest werden auch gemeldet, wenn sie
lokal gebaut wurden; ein gepinntes Basisimage macht den veränderlichen Dienst-Tag nicht unveränderlich.
Die Tests und die Prüfung der Deploy-Vorlage laufen in der CI.

## Lokaler Traefik-Rauchtest

```sh
python3 -m unittest tools/test_traefik_rauchtest.py
python3 tools/traefik_rauchtest.py
```

Die Ableitungstests brauchen Docker nicht. Der Laufzeittest verwendet Docker Desktop,
Traefik `v3.5`, ein internes Testnetz, synthetische HTTP-Attrappen und `docker cp`;
er prüft für jeden Router die Antwort der richtigen Attrappe und HSTS auf 200 und
429. Details und Grenzen: [`docs/betrieb/traefik-rauchtest.md`](../docs/betrieb/traefik-rauchtest.md).

## Dokumentverweise

Für die Betriebsdokumente prüft `python3 tools/pruefe_betriebsdoku.py` zusätzlich die
Admin-Kommandos gegen `ArchivMain` und die dort registrierten Kommando-Klassen. Nicht im
Deploy-Workflow oder in Compose gefundene Variablen- und Secret-Namen sind Hinweise,
keine Fehler; sie können für andere Werkzeuge oder Betriebsabläufe bestimmt sein. Die
Prüfung läuft auch über den bestehenden CI-Test für Betriebsverweise.

```sh
python3 tools/pruefe_dokumentverweise.py
python3 tools/pruefe_dokumentverweise.py --json
python3 -m unittest tools/tests/test_pruefe_dokumentverweise.py
```

Die Prüfung läuft lokal ohne Netzwerkzugriff. Sie kontrolliert relative Markdown-Links, Referenzlinks und
repo-relative Dateiverweise in Markdown-Dateien unter `docs/` und `deploy/`; externe URLs und reine Anker bleiben
unberührt. Zeilenangaben in Quellverweisen werden entfernt; Vorlagen, Platzhalter und generierte Build-Pfade
werden nicht als fehlende Dateien gemeldet. Es gibt keinen bestehenden Linkcheck, in den sie eingehängt werden könnte.

## Generator-Client und Quellenimport `archiv_client.py`

Der Generator-Aufruf legt ein fertig erzeugtes PDF mit exakten Metadaten über `POST /api/v1/dokumente/generator` im
Archiv ab. Das Archiv verarbeitet und archiviert es ohne KI-Vorschlag. Der getrennte Quellen-Aufruf ordnet einen
Import einem Quelllauf zu. Nur Python-Standardbibliothek (ab 3.10).

### Einrichten

1. Für Generator-Uploads stellt der Inhaber ein API-Token vom Scope `generator` aus (Verwaltung, Seite «API-Tokens»,
   nach Bestätigung des Umfangs); für den Quellen-Aufruf braucht es ein eigenes Token vom Scope `import`
   (`POST /api/v1/api-tokens`). Für die Ausstellung über Verwaltung oder API ist eine frische Passkey-Anmeldung
   erforderlich; das Betreiber-Kommando benötigt sie nicht. Ein Token wird nur einmal angezeigt.
2. Das gerade verwendete Token in eine Datei mit Rechten 600 legen, Standard `~/.config/urinet-archiv/token`, ein
   anderer Pfad über `ARCHIV_TOKEN_DATEI`. Das Token selbst nie in den Code oder in eine Umgebungsvariable
   (tech.md Regel 7):
   ```sh
   mkdir -p ~/.config/urinet-archiv
   install -m 600 /dev/null ~/.config/urinet-archiv/token
   # Token mit einem Editor in die Datei schreiben
   ```
3. `tools/archiv_client.py` neben das Generator-Skript kopieren oder den Ordner `tools/` in `sys.path` aufnehmen.
   Die Adresse des Archivs ist `https://archiv.apps.urinet.ch`; zum Testen über `ARCHIV_URL` oder den Parameter `url`
   ändern. Erlaubt ist nur `https://`, `http://` nur für `localhost`, `127.0.0.1` und `::1`. Weiterleitungen (3xx)
   folgt der Client nicht, damit das Token an keine andere Adresse geht.

### Einbau in `rechnung_gen.py`

```python
from archiv_client import archivieren

archivieren(pdf_pfad, {
    "art": "AUSGANGSRECHNUNG",
    "titel": f"Rechnung {nummer} {kunde.name}",
    "datum": datum.isoformat(),                      # 2026-03-10
    "partner": {"crmId": kunde.crm_id, "name": kunde.name},
    "finanz": {"belegnummer": nummer,                # 2026-003
               "richtung": "EINNAHME",
               "betrag": str(total),                 # Decimal als Text, nie float
               "waehrung": "CHF",
               "faelligkeit": faellig.isoformat(),
               "qrReferenz": qr_referenz},
    "tags": ["Rechnung"],
})
```

Wenn keine CRM-ID verfügbar ist, kann der Generator beispielsweise diese Partnerangaben übergeben:

```python
"partner": {
    "name": kunde.name,
    "uid": kunde.uid,
    "iban": kunde.iban,
    "strasse": kunde.strasse,
    "plz": kunde.plz,
    "ort": kunde.ort,
    "email": kunde.email,
}
```

Das Archiv sucht in dieser Reihenfolge nach CRM-ID, Schweizer UID, IBAN und exakt normalisiertem Namen. Wird kein
Kontakt gefunden, legt es bei vorhandenem Namen einen Kontakt an; mehrere Treffer auf einer Stufe werden abgelehnt.
Die Angaben werden vom Client unverändert im Metadaten-JSON übertragen. Eine unbekannte, mitgesendete CRM-ID bleibt
ein Fehler und legt keinen Kontakt an.

### Einbau in `urinet_pdf.py`

```python
from archiv_client import archivieren

archivieren(pdf_pfad, {"art": "OFFERTE", "titel": titel, "datum": datum.isoformat(),
                       "partner": {"crmId": kunde.crm_id},
                       "finanz": {"belegnummer": nummer, "betrag": str(total), "waehrung": "CHF"},
                       "zusatz": {"angebot_gueltig_bis": gueltig_bis.isoformat()}})
```

Pflicht sind die Pflichtfelder der Art (Konfiguration des Mandanten, Seed `seed/<code>/konfiguration.json`, Feldnamen
in camelCase). Ist der Standard der
Art `PERSONAL` (z. B. `LOHNABRECHNUNG`), sind zusätzlich `vertraulichkeit` und `personBenutzer` (Keycloak-ID `sub`
des betroffenen Mitarbeiters) Pflicht. Zusatzfelder der Art stehen unter `zusatz`.

### Verhalten

| Antwort | Client | Rückgabe `zustand` |
| --- | --- | --- |
| 202 | angenommen, das Archiv verarbeitet und archiviert | `ANGENOMMEN` |
| 200 | dieselbe Datei liegt schon im Archiv | `VORHANDEN` |
| nicht erreichbar, Zeitüberschreitung, 5xx | Kopie von PDF und Metadaten nach `archiv-ausstehend/`; der nächste Aufruf sendet sie zuerst | `AUSSTEHEND` |
| 409 (Belegnummer vergeben, Frist abgelaufen) | PDF und Metadaten nach `archiv-konflikt/`, kein erneuter Versuch; von Hand klären | `KONFLIKT` |
| andere 4xx (z. B. 422 Pflichtfeld fehlt), 3xx | Ausnahme `ArchivFehler` mit `status`, `code` (Feld `fehlercode` der Problem Details, z. B. `PFLICHTFELD_FEHLT`), `felder`; das PDF bleibt liegen | – |

Grenzen: PDF bis 50 MB, Metadaten (JSON-Text) bis 4 KB; darüber antwortet das Archiv mit 413 `DATEI_ZU_GROSS`.

`archiv-ausstehend/` und `archiv-konflikt/` liegen im Ordner des PDFs (oder im Parameter `ordner`). Ausstehende
PDFs lassen sich auch ohne neues PDF senden: `python3 tools/archiv_client.py --nachsenden <ordner>`.

Von der Kommandozeile: `python3 tools/archiv_client.py <pdf> <metadaten.json>`; Exit-Code 0 bei 200/202, 1 bei
Ablehnung, 3 ausstehend, 4 Konflikt.

### Quelle importieren

```sh
python3 tools/archiv_client.py --import-quelle <quellcode> <datei.pdf>
python3 tools/archiv_client.py --import-quelle <quellcode> --trocken <datei.pdf>
```

Der Trockenlauf braucht ebenfalls das Import-Token: Er fragt die SHA-256-Prüfsumme beim Archiv ab, legt keine
Dokumentdatei an und schliesst den Quelllauf mit Zählern ab. Der echte Lauf lädt die PDF-Datei mit der Quelllauf-ID
hoch und meldet danach die vom Archiv bestätigten Zähler. Generator-Aufrufe bleiben davon getrennt und verwenden
weiterhin den Scope `generator`.

### Generator-Nachlauf

```sh
python3 tools/archiv_client.py nachlauf --rechnungen <ausgabeordner> [--quelllauf <id>]
python3 tools/archiv_client.py nachlauf --rechnungen <ausgabeordner> --trocken
```

Der Nachlauf sendet die PDF-Dateien aus den JSON-Einträgen von `rechnung_gen.py`. Bei einem anderen Fehler als
409 `BELEGNUMMER_VERGEBEN` bricht er beim ersten betroffenen Eintrag ab, zählt ihn als Fehler und gibt den
Zwischenstand bis zu diesem Eintrag als JSON auf `stdout` aus; die Fehlermeldung steht auf `stderr` und der
Befehl endet mit einem Fehlercode. Der Zähler `gefunden` umfasst im Zwischenstand nur die bis dahin bearbeiteten
Einträge.

Der lokale Nachlauf zählt 409 `BELEGNUMMER_VERGEBEN` als «schon vorhanden». Das Archiv lehnt diesen Upload jedoch
vor der Zuordnung zum Quelllauf ab und erhöht dessen Zähler nicht. Darum können die lokalen Zähler des Nachlaufs
und die Zähler des serverseitigen Quelllaufs voneinander abweichen; die Nummernkonflikte bleiben im Ausgabeordner.

## Lesezugriff vom Mac `archiv_lesen.py`
Spec 15, Requirement 9: Das Skript fragt das Archiv mit einem Lese-Token ab (nur Python-Standardbibliothek). Es
liest das Token aus dem macOS-Schlüsselbund, schickt es nur im Header `Authorization` und gibt es nie aus, auch
nicht in Fehlermeldungen. Weiterleitungen folgt es nicht; `http://` ist nur für localhost erlaubt, sonst gilt
`https://` mit TLS-Prüfung.

### Token im Schlüsselbund ablegen
Das Token nie in den Chat, ins Repository, in eine Notiz oder in eine Befehlszeile kopieren.
1. Token ausstellen (Kommando oder Verwaltung, Spec 15, Requirement 2); in der Verwaltung ist eine frische
   Passkey-Anmeldung erforderlich. Das Geheimnis erscheint nur einmal.
2. Im Terminal den Eintrag anlegen und den Wert **nicht** auf die Befehlszeile schreiben: `-w` steht am Ende ohne
   Wert, dann fragt `security` verdeckt nach dem Passwort. So landet der Wert weder in der Shell-Historie noch in
   der Prozessliste.
   ```sh
   security add-generic-password -U -s urinet-archiv-lesen -a <mandant> -w
   ```
   `<mandant>` ist der Code des Mandanten, für den das Token gilt. Bei der Abfrage «password data for new item»
   das Geheimnis einfügen und mit der Wiederholung bestätigen.
3. Die Zwischenablage danach leeren, z. B. mit `pbcopy < /dev/null`.
4. Prüfen, ohne den Wert anzuzeigen: `security find-generic-password -s urinet-archiv-lesen -a <mandant>`
   (ohne `-w` zeigt `security` nur die Attribute).

Verlängern oder ersetzen: Schritt 2 wiederholen (`-U` überschreibt den Eintrag). Widerrufen: Token im Archiv
widerrufen, dann `security delete-generic-password -s urinet-archiv-lesen -a <mandant>`.

Rückfall ohne Schlüsselbund (`tech.md`, Regel 7): Datei mit Rechten 600, ebenfalls ohne Wert in der Befehlszeile,
z. B. aus der Zwischenablage: `(umask 077 && mkdir -p ~/.config/urinet-archiv && pbpaste >
~/.config/urinet-archiv/lesen-token)`, danach Zwischenablage leeren. Das Skript bricht ab, wenn die Datei für andere
lesbar ist. Ein Token als Umgebungsvariable oder Argument nimmt das Skript nicht an.

### Konfiguration und Aufruf
Adresse und Konto stehen in `~/.config/urinet-archiv/lesen.json` (nie das Token; das Skript lehnt die Datei sonst
ab). Die Adresse ist der Zugangsweg im Tailnet aus der Betriebsdokumentation; sie gehört nicht ins Repository.
```json
{"url": "https://archiv.example", "konto": "<mandant>"}
```
Weitere Schlüssel: `dienst` (Standard `urinet-archiv-lesen`), `token_datei` (Rückfall-Datei); andere Schlüssel
lehnt das Skript ab. Die Optionen `--url`, `--konto`, `--dienst`, `--token-datei` und `--konfiguration` haben
Vorrang. Das Konto (Mandant) ist Pflicht, weil `security` ohne Konto den ersten Eintrag des Dienstes liefern würde,
womöglich das Token eines anderen Mandanten; das Skript meldet den verwendeten Mandanten auf stderr.
```sh
python3 tools/archiv_lesen.py suchen "Stromrechnung" --seite 1
python3 tools/archiv_lesen.py suchen "Versicherung Auto" --hybrid
python3 tools/archiv_lesen.py suchen --art EINGANGSRECHNUNG --von 2026-01-01 --json
python3 tools/archiv_lesen.py partner "Probe AG"
python3 tools/archiv_lesen.py partner "Probe AG" --json
python3 tools/archiv_lesen.py zeigen <id>
python3 tools/archiv_lesen.py holen <id> --variante original --ziel ~/Downloads/
```
`suchen --seite` zählt ab 1 (Standard 1; die API zählt intern ab 0, `--json` gibt deren Antwort unverändert mit
`seite` ab 0 aus). Ist eine Seite leer, obwohl es Treffer gibt, meldet `suchen` «keine Treffer auf dieser Seite».
`suchen` kennzeichnet Dokumente im Eingangskorb mit `[ungeprüft]` (KI-Vorschläge noch nicht bestätigt). `holen`
schreibt die Datei als Stream in eine Datei oder einen Ordner ausserhalb des Repositorys und überschreibt nur mit
`--ueberschreiben`. Bei HTTP 429 meldet das Skript die Wartezeit aus `Retry-After` und endet mit Code 75.
`partner` verwendet `GET /api/v1/kontakte/treffer?suche=…` und zeigt nur die Felder der feldbeschränkten Antwort: ID, Name,
Vorname, UID, Ort und Kategorie; `--json` gibt diese Antwort maschinenlesbar aus.

## Vorbereitete Lese-Token-Probe

`lese_token_probe.py` verwendet dieselben Konfigurationsschlüssel, URL-Regeln und dieselbe Token-Ablage wie
`archiv_lesen.py`. Die erste Konfigurationsdatei enthält den Tailnet-Weg und das Konto, die zweite den
öffentlichen Weg unter `url`. Beide Dateien liegen ausserhalb des Repositorys; das Token gehört in keine davon.
Die Basisadressen dürfen keinen Pfad enthalten und müssen verschiedene Ursprünge bezeichnen.
Die Dokument-ID bezeichnet ein vorhandenes synthetisches Dokument.

```sh
python3 tools/lese_token_probe.py --konfiguration <tailnet-konfiguration.json> \
  --oeffentlich-konfiguration <oeffentlich-konfiguration.json> --dokument-id <synthetische-uuid>
```

Die Probe meldet je Fall `OK` oder `FEHLER` und endet bei einem Fehler mit Code 1. Sie liest keine
Antwortinhalte aus und folgt keinen Weiterleitungen. Für die öffentlichen Proben mit und ohne Merkmal erzeugt sie
standardmässig ein zufälliges ungültiges Token im Format eines API-Tokens und erwartet jeweils HTTP 401.
Diese Proben allein belegen nicht das Verhalten bei einem gültigen Token. Mit
`--oeffentlich-mit-echtem-token` verwendet die Probe mit Merkmal ausdrücklich das echte Token und gibt vorab eine
Warnung aus; die Probe ohne Merkmal verwendet weiterhin das ungültige Token.
Die Methoden POST, PUT und DELETE werden ohne Inhalt nur
auf dem lesenden Dokumentarten-Endpunkt geprüft. Die optionale Anfragegrenze ist standardmässig ausgeschaltet;
`--spitze <zahl>` aktiviert sie mit der konfigurierten Anfragespitze (Standardwert der Konfiguration 100;
zulässig 1 bis 1000). Sie sendet höchstens das Fünffache der Spitze mit höchstens acht gleichzeitigen Anfragen
und startet nach der ersten HTTP-429-Antwort keine weiteren. Bereits laufende Anfragen werden abgewartet und
auf unerwartete Antworten geprüft. Die Ausgabe nennt die Zahl der vor der ersten 429-Antwort abgeschlossenen
Anfragen mit HTTP 200 und den `Retry-After`-Wert, sofern vorhanden. Als Wert werden Sekunden oder ein HTTP-Datum
angezeigt; andere Werte sind als ungültig gekennzeichnet. Die Probe ist nur erfolgreich, wenn eine Antwort 429
und alle Antworten 200 oder 429 sind. Sie läuft nur, wenn die anderen Proben erfolgreich sind.
Eine 429-Antwort zeigt eine Begrenzung an; die Probe unterscheidet deren Herkunft nicht. Andere laufende Zugriffe
und die Wiederauffüllung können das Ergebnis beeinflussen. Die Probe ersetzt weder die weiteren Nachweise zu 51.3
noch die Abnahme durch Fabian.
Ablauf der Live-Probe mit dem echten Lese-Token und Erwartungen: [docs/betrieb/lese-token-probe.md](../docs/betrieb/lese-token-probe.md).

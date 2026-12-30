# Messvorbereitung Stufe A: Speicher

Dieses Werkzeug ist keine Messung und kein Abnahmenachweis. Ausführung,
Beurteilung und Nachweis nach den Aufgaben 1.10 und 31.3 bleiben bei Fabian.
Nur synthetische Belege im isolierten Messumfeld verwenden; keine produktiven
Daten, Zugangsdaten, Adressen oder Berichte in das Repository schreiben.
Die Werkzeuge starten, stoppen oder verändern keine Archiv-Dienste.

## Budget und Abbruch

Für die Messung nach Aufgabe 31.3 gilt das Budget aus Req 16.30: gleichzeitige Summe der
`mem_limit` höchstens 3040 MiB und der `cpus` höchstens 1.7, einschliesslich
`sftp` und Werkzeug-Dienst (Entscheid Fabian 12.12.2026; zuvor 2400 MiB / 1.7 CPU). Der API-Dienst erhält 1024 MiB. Die ältere
Messung aus Aufgabe 1.10 und die unten genannten Skripte behandeln nur `api`,
`kc` und `db`; sie prüfen weder `sftp`, `werkzeuge` noch das neue Gesamtbudget. Insbesondere
ist ihr ausgegebenes «Abbruchkriterium» kein Abnahmenachweis für Aufgabe 31.3.
Für diese Aufgabe müssen Limits und Spitzenverbrauch aller Archiv-Dienste
betrachtet und die gleichzeitigen Phasen gegen 3040 MiB / 1.7 CPU geprüft werden.
Der Entscheid Fabian vom 12.12.2026 hebt das Werkzeuglimit auf 1024 MiB; damit
liegt die aktuelle Compose-Spitze bei 3040 MiB und entspricht dem Budget
(Entscheid Fabian 12.12.2026). Die Budgetprüfung ist bereits in den
Deploy-Workflow übernommen (`.github/scripts/pruefe-speicherbudget.py`; siehe
[Workflow-Patches](./workflow-patches.md)).
Der kurzlebige Migrationsdienst und sein geordneter Start sind einzubeziehen;
fehlt ein Dienst oder gibt es für einen Dienst nicht genau einen Container, ist die Prüfung unvollständig und kein Nachweis.

Bei Überschreitung oder einem speicherbedingten Abbruch auf dem Host die Last
nicht fortsetzen. Health und Speicherabbrüche anderer Apps während und nach
jeder Phase unabhängig prüfen. Bei einem Abbruch die Archiv-Dienste auf Stufe A
stoppen und Fabian informieren; die Entscheidung über Budget oder Plattform
liegt bei Fabian. Ein durch manuellen Eingriff verursachter Speicherabbruch
zählt nicht als Abbruchkriterium, wird aber mit Datum im Messbericht
festgehalten. Das Werkzeug erkennt OOM und Health-Ausfälle nicht selbst und
führt diese Schritte nicht aus.

## Vorbereitung

- Messfreigabe, Ausgangswert des verfügbaren Hostspeichers und Health der
  anderen Apps vorab prüfen. Deren Health während und nach jeder Phase
  unabhängig beobachten; im Bericht nur Zahlen, keine Namen anderer Apps.
- Keine Admin-Kommandos gleichzeitig ausführen: Ein Wegwerfcontainer dafür
  belegt ein zweites `mem_limit`; `docker exec` einer zweiten JVM im laufenden
  Container ist nicht zulässig. Keine andere Last oder Messung parallel starten.
- Stichprobe in einem vertrauenswürdigen Wegwerfcontainer mit Python 3 und
  Docker-CLI ausführen; der Docker-Socket muss auf den Ziel-Daemon zeigen.
  Socket-Zugriff erlaubt volle Kontrolle über den Host: keinen fremden oder
  unkontrollierten Container dafür verwenden. Nur die drei Archiv-Container
  anhand ihrer IDs auswählen, Reihenfolge API, Keycloak, Datenbank. Die IDs
  erscheinen nicht in der CSV. `docker inspect` prüft die Compose-Labels
  für Projekt und Dienst und liest Speicher- und CPU-Limits;
  `docker stats --no-stream` liest den aktuellen Speicherverbrauch.
- Die IDs einzeln und in dieser Reihenfolge abfragen; jeder Befehl muss genau
  einen Container liefern:

  ```sh
  docker ps --filter label=com.docker.compose.project=archiv \
    --filter label=com.docker.compose.service=api --format '{{.ID}}'
  docker ps --filter label=com.docker.compose.project=archiv \
    --filter label=com.docker.compose.service=kc --format '{{.ID}}'
  docker ps --filter label=com.docker.compose.project=archiv \
    --filter label=com.docker.compose.service=db --format '{{.ID}}'
  ```

  Bei null oder mehreren Treffern nicht messen. Keine IDs aus einem anderen
  Docker-Kontext verwenden.
- Für Aufgabe 31.3 zusätzlich `sftp` und `werkzeuge` einzeln finden und prüfen;
  die folgenden Befehle zeigen dies für `sftp`:

  ```sh
  docker ps --filter label=com.docker.compose.project=archiv \
    --filter label=com.docker.compose.service=sftp --format '{{.ID}}'
  docker inspect --format '{{.HostConfig.Memory}} {{.HostConfig.NanoCpus}} {{.HostConfig.CpuPeriod}} {{.HostConfig.CpuQuota}}' <sftp-id>
  docker stats --no-stream --format '{{.MemUsage}}' <sftp-id>
  ```

  Für `werkzeuge` dieselben Befehle mit dem Dienstnamen `werkzeuge` und dessen
  ID ausführen. Der erste Befehl muss je Dienst genau eine ID liefern. Speicherlimit und CPU-Limit
  gehören in die manuelle Gesamtsumme. `docker stats` liefert hier nur eine
  Stichprobe, keine Spitze; während jeder Messphase wiederholt abfragen und
  den höchsten Wert wie bei den drei anderen Diensten festhalten. IDs und
  Rohwerte nicht ins Repository übernehmen.
- Ein neues geschütztes Ausgabeverzeichnis ausserhalb des Repositorys nutzen
  (Rechte 700); jede CSV wird neu mit Rechten 600 angelegt und nie
  überschrieben. Bei Fehler oder unvollständiger Messung nicht als Nachweis
  verwenden. Die Skripte und der Ausgabepfad müssen im Wegwerfcontainer
  verfügbar sein. Fehlermeldungen nennen Aufruf und Fehlerart beziehungsweise
  `errno`, geben aber keine Docker-Fehlertexte, IDs, Pfade oder CSV-Werte aus.

### Synthetische Testbelege lokal erzeugen

Für eine spätere, separat freigegebene Messung lassen sich Scan und Handy-Foto
mit einem Aufruf erzeugen. Pillow und reportlab müssen wie für den Scan-
Generator in `tools/golden_synth/requirements.txt` installiert sein. Im
Wegwerfcontainer aus der Repository-Wurzel installieren:

```sh
python3 -m pip install -r tools/golden_synth/requirements.txt
```

Der Zielordner muss neu sein und ausserhalb des Repositorys liegen:

```sh
python3 tools/last/testdaten_erzeugen.py /ausserhalb/messbelege-neu
```

Der Ordner wird mit Rechten 700 angelegt; PDF und JPEG erhalten Rechte 600.
Der Scan ist ein 20-seitiges Bild-PDF ohne Textinhalt, rund 15 MB gross; das
JPEG ist ein synthetisches 12-MP-Handy-Foto. Der Generator arbeitet lokal und
ohne Netzwerkzugriff: Er lädt nichts hoch und kontaktiert keine VPS. Die
Erzeugung allein gibt keine Messung frei. Die Testdaten nicht ins Repository
legen.

## Ablauf

In jedem Aufruf die drei **Container-IDs** und einen neuen Ausgabepfad
einsetzen. Intervall und Anzahl sind Beispiele; sie müssen ausreichend viele
Stichproben während der jeweiligen Last ergeben. Die Ausgabe enthält nur
Zeitstempel, Phasen, Dienstnummern und Zahlen, keine IDs oder Inhalte.

```sh
python3 tools/last/speichermessung_stufe_a.py leerlauf /ausserhalb/leerlauf.csv \
  --anzahl 10 --intervall 2 --container <api-id> <kc-id> <db-id>
# Vor weiterer Last Limits und beobachtete Abbruchgründe prüfen. Diese
# Skriptauswertung umfasst nur api, kc und db, nicht das Budget aus Aufgabe 31.3.
python3 tools/last/speicherauswertung_stufe_a.py /ausserhalb/leerlauf.csv \
  --vorpruefung --oom unbekannt --health unbekannt
# Während des synthetischen Uploads:
python3 tools/last/speichermessung_stufe_a.py upload /ausserhalb/upload.csv \
  --anzahl 10 --intervall 2 --container <api-id> <kc-id> <db-id>
# Während der OCR eines mehrseitigen synthetischen Belegs:
python3 tools/last/speichermessung_stufe_a.py ocr /ausserhalb/ocr.csv \
  --anzahl 10 --intervall 2 --container <api-id> <kc-id> <db-id>
```

Die Phasenangabe im Aufruf benennt nur die CSV; das Skript startet oder prüft
keinen Upload und keine OCR. Leerlauf, Upload und OCR jeweils tatsächlich
während der Stichproben beobachten. Ein lokaler Werkzeug-Trockenlauf mit
Platzhalter-Containern prüft nur Docker-Zugriff, Labels, Limits, CSV und
Auswertung; er ist weder eine Lastmessung noch ein Betriebsnachweis.
`docker stats` ist gerundet und zeitlich diskret: kurze Spitzen können fehlen.
Die Summe der je Dienst beobachteten Spitzen ist eine
konservative Summe, keine gleichzeitig gemessene Hostlast. Zusätzlich den
verfügbaren Hostspeicher und den Vergleich zum Ausgangswert unabhängig messen.
Vor Upload und OCR jeweils Limits, OOM und Health prüfen; bei Abbruch oder
ungeklärter Prüfung keine weitere Last auslösen. Die Vorprüfung kann dazu mit
der neuesten einzelnen CSV wiederholt werden. Die Platzhalter `unbekannt` sind
nach tatsächlicher Prüfung durch die zutreffenden Angaben zu ersetzen.

Nach Prüfung auf OOM und Health die passenden Werte ausdrücklich einsetzen.
Die folgende Skriptauswertung zeigt die drei erfassten Dienste; das Ergebnis
ist wegen der alten Grenzwerte und der fehlenden `sftp`- und
`werkzeuge`-Messung kein Abnahmenachweis
für Aufgabe 31.3. Deren Gesamtbudget separat wie oben prüfen:

```sh
python3 tools/last/speicherauswertung_stufe_a.py \
  /ausserhalb/leerlauf.csv /ausserhalb/upload.csv /ausserhalb/ocr.csv \
  --oom unbekannt --health unbekannt
```

`--oom`: `nein`, `ja`, `manuell` oder `unbekannt`; `--health`: `ok`,
`fehler` oder `unbekannt`. `manuell` nur wählen, wenn alle beobachteten
OOM-Ausfälle nachweislich manuell verursacht wurden; sonst bei einem
nicht manuell verursachten OOM `ja` wählen. Unbekannte Angaben ergeben keinen
Entwarnungsnachweis; ein bereits erkanntes Abbruchkriterium hat Vorrang. Exit `0` bedeutet, dass die drei erfassten Dienste nach
den im Skript hinterlegten Grenzwerten kein Abbruchkriterium auslösen; `1`
bedeutet, dass eines erfüllt ist; `2` bedeutet ungeklärt oder fehlerhafte/
unvollständige Eingabe. Das Programm erkennt OOM und Health-Ausfälle **nicht
selbst**. Fehlende Limits, geänderte Limits oder unvollständige Stichproben
werden abgelehnt.

Tabelle und Zahlen nach Prüfung in `docs/spikes/stufe-a-speicher.md` übertragen:
Dienstnummern 1, 2 und 3 entsprechen API, Keycloak und Datenbank. Der Bericht
enthält keine Namen anderer Apps. Fabian bestätigt dort die verwendeten
Testdaten; Rohdaten geschützt ausserhalb des Repositorys aufbewahren.

Synthetische Tests:
```sh
python3 -m unittest tools/tests/test_speichermessung_stufe_a.py
python3 tools/last/test_testdaten_erzeugen.py
```

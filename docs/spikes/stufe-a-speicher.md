# Stufe A: Speichermessung und Abbruch (Aufgabe 1.10)

> **Überholt als aktuelle Budgetgrundlage:** Dieser Messstand liegt vor der VPS-Erweiterung. Entscheid Fabian vom 27.11.2026: Budget Stufe A höchstens 2048 MiB und 1.5 CPU; erneute Messung freigegeben. Die historischen Messwerte und der Vorfall vom 22.11.2026 bleiben unverändert.

Stand 22.11.2026. Nur Zahlen, keine Namen anderer Apps. Alle Werte stammen von der VPS der Stufe A (Host mit 1973 MiB Speicher, kein Swap) und wurden von Fabian erhoben.

## Ergebnis
**Das Abbruchkriterium aus 1.10 ist erfüllt (Req 16.18).** Am 22.11.2026 um 08:12:57 UTC beendete der Kernel die JVM von `archiv-api` wegen Speichermangels (Memory-Cgroup-Limit des Containers). Auslöser war ein normaler Upload eines Dokuments mit 15.6 MB, kein manueller Eingriff. Folge laut Aufgabe: Archiv-Dienste auf Stufe A stoppen, Fabian informieren, K5 (4.9) und Wechsel auf Stufe B (5.11) vorziehen.

## Messwerte im Leerlauf (22.11.2026)
| Container | Verbrauch | Limit | Anteil |
|---|---|---|---|
| `archiv-api` | 413.3 MiB | 500 MiB | 82.7 % |
| `archiv-kc` (Keycloak) | 338.3 MiB | 550 MiB | 61.5 % |
| `archiv-db` | 49.3 MiB | 100 MiB | 49.3 % |
| Archiv zusammen | 801 MiB | 1150 MiB | 69.7 % |

Host (`free -m`): total 1973, belegt 1523, frei 67, Cache 567, **verfügbar 450 MiB**, Swap 0. Alle Container zusammen belegen rund 1075 MiB; rund 450 MiB gehen auf Betriebssystem, Docker und weitere Prozesse. Fabian meldete am 20.11.2026 beim Host 542 MiB verfügbar.

## Vorfall
- 08:12:57 UTC: `oom-kill` mit Einschränkung der Memory-Cgroup des `archiv-api`-Containers, Prozess `java`, `anon-rss` 409'076 kB, `total-vm` 774'600 kB.
- 08:13:04 UTC: Docker startet `archiv-api` neu (`RestartCount=1`); das Feld `OOMKilled` steht danach wieder auf `false` und belegt den Vorfall nicht, `dmesg` schon.
- `archiv-kc` und `archiv-db` laufen seit dem Deploy vom 21.11.2026 um 18:00 UTC ohne Neustart. Die Neustartzähler aller anderen Container der VPS stehen auf 0 mit unveränderten Startzeiten: Die Health anderer Apps war nicht betroffen.
- Auslöser: Upload einer Datei mit 15.6 MB (Limit der API 50 MB). API und Worker laufen auf Stufe A in einem Container (`archiv.rolle=api,worker`), die OCR-Werkzeuge zählen zum Speicher dieses Containers.

## Bewertung
- Die Reserve von `archiv-api` ist im Leerlauf mit 87 MiB zu klein für die Verarbeitung eines normalen mehrseitigen Dokuments.
- Das Anheben des Limits ist nur mit Abstrichen bei Keycloak oder der Datenbank oder einem höheren Budget möglich; auf dem Host bleiben nur 450 MiB verfügbar, ohne Swap.
- Stufe B trennt Worker und API und hat 4 GB Speicher; der Wechsel ist der vorgesehene Weg (5.11).

## Nicht gemessen
Spitzenverbrauch beim Upload und bei OCR mehrseitiger Belege je Dienst; die Messung auf Stufe A entfällt wegen des Abbruchs. Der Spitzenverbrauch wird auf Stufe B in 5.11 gemessen (Messbedingungen Req 3.2, 5.5, 14.3, 16.26).

## Bestätigung Testdaten [Fabian]
Welche Testdaten auf Stufe A geladen wurden (Req 16.15): _wird von Fabian ergänzt_.

## Erneute Messung vom 10.12.2026 (Aufgabe 31.3)

Fabian führte die Messung auf der VPS der Stufe A mit Stand `71a1065bd` aus.
Abweichend von der Messanleitung liefen die Skripte direkt mit `sudo` statt in
einem Wegwerfcontainer. Die Werte darunter sind ein historischer Messstand und
nicht mit den aktuellen Limits in `deploy/infomaniak/compose.yml` gleichzusetzen.

| Phase | API (1) | Keycloak (2) | Datenbank (3) | Summe |
|---|---:|---:|---:|---:|
| Leerlauf | 345.8 MiB | 318.6 MiB | 131.3 MiB | 795.7 MiB |
| Upload | 461.3 MiB | 320.2 MiB | 133.4 MiB | 914.9 MiB |
| OCR | 536.7 MiB | 320.4 MiB | 135.3 MiB | 992.4 MiB |
| Limit | 1024 MiB | 768 MiB | 256 MiB | 2048 MiB |

Die drei Dienste haben zusammen ein Limit von 2048 MiB und 1.5 CPU. Eine
Einzelstichprobe von `sftp` im Leerlauf nach der Messung ergab 63.19 von
96 MiB und 0.03 % CPU. Zusammen ergeben die Spitzen der drei Dienste und
diese Einzelstichprobe höchstens rund 1056 MiB von 2144 MiB. Sie wurden nicht
gleichzeitig gemessen; `sftp` wurde nicht unter Last gemessen.

Der verfügbare Hostspeicher betrug vor der Messung 1670 MiB und danach
1629 MiB, bei insgesamt 3921 MiB und ohne Swap. Das Kernel-Log zeigte sowohl
vorher als auch nachher für die jeweils letzte Stunde keine Speicherabbrüche.
Alle anderen Apps mit Health-Check blieben gesund. Ergebnis der Auswertung:
**kein-abbruch**. Die Netzprüfung aus 31.3 stand zu diesem Zeitpunkt noch aus.

Testdaten: ein synthetischer 20-seitiger Bild-PDF-Scan und ein synthetisches
12-MP-Foto aus `tools/last/testdaten_erzeugen.py`.

**Bestätigung Testdaten [Fabian]:** Am 10.12.2026 bestätigt – hochgeladen wurden der 20-seitige Scan und das Foto.

## Messungen mit Werkzeug-Dienst vom 11.12.2026 (Aufgabe 31.3)

Fabian führte zwei Läufe auf der VPS aus. Alle Speicherwerte sind MiB; die
Lastwerte der einzelnen Dienste sind nicht als gleichzeitige Summe zu verstehen.

| Dienst | Lauf 1: Leerlauf | Lauf 1: Last | Lauf 2: Last |
|---|---:|---:|---:|
| `api` | 573 | 640 | 585 |
| `kc` | 347 | 347 | 345 |
| `db` | 128 | 129 | 72 |
| `sftp` | 58 | 60 | 60 |
| `werkzeuge` | 59 | 196 | 196 |
| Host minimal verfügbar | 1310 | 1195 | 1334 |

- **Lauf 1:** Stand `76e8219ab`, API-Limit 640 MiB. Unter Last startete die
  API einmal wegen Speichermangels neu. Ergebnis: **nicht bestanden**.
- **Lauf 2:** Stand `8dd460af6`, API-Limit 1024 MiB, Keycloak-Limit 640 MiB,
  Budget 2400 MiB. Gemessen wurde nur die Lastphase mit einem 20-seitigen Scan
  und einem 12-MP-Foto. Es gab 0 Neustarts und 0 Speicherabbruch-Meldungen;
  alle Archiv-Dienste waren gesund. Ergebnis: **bestanden**.

Die Health anderer Anwendungen mit Healthcheck betrug vor Lauf 1 und nach
Lauf 2 unverändert: 9 gesund, 0 ungesund, 0 startend. Die Netzprüfung 31.3
vom 11.12.2026 ist bestanden: 3 Netze, 5 Archiv-Container ohne veröffentlichte
Ports und 0 fremde Container mit Archiv-Dateien. Die Prüfung der Stufe-B-Netze
beim Wechsel bleibt davon getrennt.

## Messanleitung mit Werkzeug-Dienst (31.3)

Diese Anleitung wiederholt die Messung mit den aktuellen Archiv-Diensten. Fabian
führt sie selbst in einem VPS-Terminal aus. Die Beobachtungsbefehle lesen nur
Containerstatus, Speicherwerte und Kernelmeldungen; sie ändern keine Container.
Den Testbeleg ausschliesslich über die normale Erfassungsoberfläche in den
dafür vorgesehenen Testmandanten laden. Nur synthetische Daten verwenden, nie
echte Steuer-, Personal- oder Belegdaten. Kein Deploy, Neustart oder Eingriff in
andere Anwendungen. Namen anderer Anwendungen weder ausgeben noch in den
Bericht übernehmen.

### Aktuelle Limits und Messgrenzen

Die Limits entsprechen `deploy/infomaniak/compose.yml`. `api` enthält API und
Worker; der OCR-Werkzeugprozess läuft separat in `werkzeuge`.

| Dienst | Speicherlimit | CPU-Limit |
|---|---:|---:|
| `api` (API und Worker) | 1024 MiB | 0.2 |
| `werkzeuge` | 1024 MiB | 0.5 |
| `db` | 256 MiB | 0.3 |
| `kc` | 640 MiB | 0.6 |
| `sftp` | 96 MiB | 0.1 |
| **Gleichzeitig laufende Dienste gesamt** | **3040 MiB** | **1.7** |

`migration` hat separat 1024 MiB / 0.2 CPU und läuft nicht gleichzeitig mit
`api`; sie gehört nicht in die laufende Messung. Vor dem Start müssen alle fünf
Dienste laufen und gesund sein, `migration` darf nicht laufen. Wenn ein Dienst
fehlt, ungesund ist oder ein Speicherlimit von der Tabelle abweicht, nicht
starten. Den Zustand ausschliesslich für das Archiv so prüfen:

**Budgetstatus:** Fabian hat das Budget am 12.12.2026 auf 3040 MiB / 1.7 CPU
angehoben; die aktuelle Compose-Spitze entspricht dem Budget. Die Messwerte oben
enthalten keinen 35-MP-Lauf. Nach dem Deploy sind RSS des Werkzeugdienstes und
verfügbarer Hostspeicher während einer 35-MP-Seite zu messen. Der Deploy-Workflow
prüft bis zur Übernahme des Patches in
`docs/betrieb/speicherbudget-deploy-workflow.diff` noch 2400 MiB.

```sh
sudo docker ps -a --filter label=com.docker.compose.project=archiv --format '{{.Label "com.docker.compose.service"}} {{.Status}}'
```

Die Messung vom 10.12.2026 bleibt als historischer Beleg erhalten; ihre alten
Limits gelten nicht als Erwartungswerte dieser Wiederholung.

### Vorbereitung und drei Messphasen

Den folgenden Generator lokal im Repository ausführen, nicht auf der VPS. Er
legt einen neuen, geschützten Ordner ausserhalb des Repositories mit einem
synthetischen 20-seitigen Bild-PDF ohne Textebene und einem synthetischen
12-MP-Foto an:

```sh
python3 tools/last/testdaten_erzeugen.py "$HOME/kbmess-messdaten-$(date +%Y%m%d-%H%M%S)"
```

In einem VPS-Terminal Messbeginn und Hostreserve festhalten. Die Zählung der
Speicherabbrüche unten zeigt nur die Anzahl passender Kernelmeldungen, nie deren
Inhalt:

```sh
MESSSTART=$(date --iso-8601=seconds)
printf 'Messbeginn: %s\n' "$MESSSTART"
awk '/MemAvailable:/ {printf "Host verfügbar: %.0f MiB\n", $2 / 1024}' /proc/meminfo
```

Vor der ersten Phase, zwischen den Phasen und nach der letzten Phase die
Health-Zustände der anderen Anwendungen mit Healthcheck als reine Summen
erfassen. Anwendungen ohne Healthcheck sind damit nicht bewertet. Es werden
keine Namen oder IDs ausgegeben:

```sh
sudo docker ps -q | xargs -r sudo docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}ohne-healthcheck{{end}} {{index .Config.Labels "com.docker.compose.project"}}' | awk '$2 != "archiv" && $1 != "ohne-healthcheck" {n[$1]++} END {printf "andere Anwendungen: gesund=%d ungesund=%d startend=%d\n", n["healthy"]+0, n["unhealthy"]+0, n["starting"]+0}'
```

Vorher und nachher zusätzlich die Archiv-Restarts und -Health notieren:

```sh
sudo docker ps -aq --filter label=com.docker.compose.project=archiv | xargs -r sudo docker inspect --format '{{index .Config.Labels "com.docker.compose.service"}} running={{.State.Running}} restarts={{.RestartCount}} health={{if .State.Health}}{{.State.Health.Status}}{{else}}ohne-healthcheck{{end}}'
```

Den folgenden Befehl einmal starten und bis zum Ende der OCR laufen lassen. Er
zeigt ausschliesslich Container des Compose-Projekts `archiv` und aktualisiert
laufend (standardmässig etwa jede Sekunde). Je Dienst den höchsten angezeigten
Verbrauch samt Limit für jedes Phasenfenster notieren; kurze Spitzen zwischen
Stichproben können fehlen. Während die Anzeige läuft, nichts anderes im Archiv
ausführen.

```sh
sudo docker stats --format 'table {{.Name}}\t{{.MemUsage}}\t{{.MemPerc}}' $(sudo docker ps -q --filter label=com.docker.compose.project=archiv)
```

1. **Leerlauf:** Keine Uploads oder Verarbeitung starten. Fünf Minuten messen;
   alle fünf Dienste, insbesondere `werkzeuge`, müssen in der Anzeige sein.
2. **Upload:** Während dieselbe Anzeige weiterläuft, den synthetischen
   20-Seiten-Scan einmal über die Erfassungsoberfläche hochladen. Das
   Upload-Fenster beginnt mit dem Absenden und endet mit der Annahme durch die
   Oberfläche; die Werte davor als Upload-Spitze markieren.
3. **OCR:** Die Anzeige weiterlaufen lassen und das OCR-Fenster markieren,
   sobald die Oberfläche die Verarbeitung des Scans zeigt. Werte bis zum
   abgeschlossenen OCR-Lauf als OCR-Spitze markieren. Danach mit Ctrl-C
   beenden. Keine künstliche Verzögerung als OCR-Nachweis verwenden.

Je Phase `sudo docker stats`-Höchstwerte manuell protokollieren; die Spitzen einzelner
Dienste nicht addieren und als gleichzeitigen Gesamtverbrauch ausgeben. Die
Oberfläche muss den Upload und die abgeschlossene Verarbeitung bestätigen.

### Speicherabbrüche, Reserve und Abbruchbedingungen

Kernelmeldungen seit Messbeginn ausschliesslich zählen; Rohmeldungen nicht
anzeigen oder in den Bericht kopieren:

```sh
sudo journalctl -k --since "$MESSSTART" --no-pager -o cat | tr '[:upper:]' '[:lower:]' | awk '/oom-kill|out of memory/ {n++} END {printf "Speicherabbruch-Meldungszeilen seit Messbeginn: %d\n", n+0}'
```

Hostreserve erneut messen:

```sh
awk '/MemAvailable:/ {printf "Host verfügbar: %.0f MiB\n", $2 / 1024}' /proc/meminfo
```

**Messung sofort mit Ctrl-C abbrechen und Fabian informieren**, wenn ein Dienst
80 % seines Limits erreicht, `MemAvailable` unter 1024 MiB fällt, ein
Archiv-Restart oder ein neuer Speicherabbruch auftritt, ein Archiv-Dienst
ungesund wird oder sich die zusammengefasste Health anderer Anwendungen
verschlechtert. Keine Container stoppen oder neu starten und keinen Grenzwert
für die Messung erhöhen. Erst nach Freigabe über den vorgesehenen Betriebsweg
weiterfahren. Für die Auswertung müssen vor und nachher keine neuen
Speicherabbruch-Meldungen vorliegen und die Health-Summen sowie Archiv-
Restartzähler unverändert sein.

Während der Messung kann ein zweites VPS-Terminal Kernelereignisse überwachen.
Es gibt ausschliesslich einen Hinweis aus, nie den Inhalt der Meldung:

```sh
sudo journalctl -k -f --since now --no-pager -o cat | awk 'tolower($0) ~ /oom-kill|out of memory/ {print "Neuer Speicherabbruch erkannt"; fflush()}'
```

Bei diesem Hinweis die Messanzeige sofort mit Ctrl-C beenden. Im selben
Terminal, in dem `MESSSTART` gesetzt wurde, nach der Messung die Zählung seit
Messbeginn ausführen.

### Ergebnistabelle für die Wiederholung

Alle Speicherwerte in MiB; leere Felder erst nach der Messung ergänzen.

| Dienst (Limit) | Leerlauf-Spitze | Upload-Spitze | OCR-Spitze |
|---|---:|---:|---:|
| `api` (1024) |  |  |  |
| `werkzeuge` (384) |  |  |  |
| `db` (256) |  |  |  |
| `kc` (640) |  |  |  |
| `sftp` (96) |  |  |  |

| Nachweis | Vorher | Nachher |
|---|---|---|
| Host verfügbar (MiB) |  |  |
| Speicherabbruch-Meldungszeilen seit Messbeginn | – |  |
| Archiv-Restarts und Health je Dienst |  |  |
| Health anderer Anwendungen (nur Summen) |  |  |
| Upload angenommen und OCR abgeschlossen |  |  |

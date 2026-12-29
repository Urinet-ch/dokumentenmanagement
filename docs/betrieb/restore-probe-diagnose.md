# Restore-Probe: Diagnose

Dieses Runbook ergänzt die [Wiederherstellungsanleitung](../wiederherstellung.md). Es behandelt Fehlerbilder aus den
ersten echten Läufen; für den vollständigen Restore-Ablauf gilt weiterhin die Wiederherstellungsanleitung.

## Ablauf der Probe

Der maintenance-Workflow übernimmt Auswahl, Abholung und Registrierung. Die folgende Reihenfolge beschreibt seine
Phasen, keine Aufforderung, Gate-Befehle oder Restore-Container von Hand aufzurufen. Der bestehende Dispatch kann
weder ein eigenes Test-Tag noch eine Lauf-ID wählen und kann die API anhalten und den Probe-Bucket bereinigen.
Für die geforderte isolierte Systemprobe fehlt der freigegebene Testweg: **nicht als Ersatz auslösen**. Vollständige
Voraussetzungen, Negativtests und Abbruch stehen in den [Restore-Nachweisen](../abnahme/restore-probe-nachweise.md).

1. Workflow wählt das Lauf-Manifest des jüngsten vollständigen Sicherungslaufs und gleicht die Prüfsummen ab.
2. Workflow holt alle benötigten Chiffrate aus der Zweitkopie und registriert sie einzeln beim Probe-Gate.
3. Das Gate startet die Probe erst, wenn es alle erwarteten Artefakte angenommen hat.
4. Die Probe stellt Datenbanken und Realm wieder her und testet die Anmeldung; anschliessend bereinigt `restore` vor der
   Prüfung des Probe-Buckets abgelaufene und ungesperrte Versionen ohne Legal Hold sowie Löschmarken, stellt die
   Bucket-Kette wieder her und prüft die Sperren.
5. Die Probe führt den Prüflauf aus; Ergebnis und Alarm enthalten nur IDs und Zähler. Wurde versucht, die API
   anzuhalten, versucht das Gate beim Abschluss, sie wieder zu starten. Schlägt das fehl, ist der Lauf
   fehlerhaft und der Dienstzustand zu klären. Nach einem Schreibstopp gilt der zusätzliche Schutz aus dem
   [Wechseldrehbuch](./wechsel-stufe-b.md#reihenfolge-nach-tagen).
6. Nach Abschluss oder Abbruch werden die Dienste beendet und die projektspezifischen Datenvolumes entfernt:
   `docker compose --project-name archiv-probe --file deploy/probe/compose.yml down --remove-orphans --volumes`.
   Danach prüfen, ob das fest benannte Sammelvolume noch vorhanden ist:

   ```sh
   sudo docker volume inspect --format '{{.Name}} {{index .Labels "com.docker.compose.project"}} {{index .Labels "com.docker.compose.volume"}}' archiv_probe_restore_sammlung
   ```

   Falls es noch existiert, nur dann gezielt entfernen, wenn die Ausgabe exakt
   `archiv_probe_restore_sammlung archiv-probe restore_sammlung` lautet:

   ```sh
   sudo docker volume rm archiv_probe_restore_sammlung
   sudo docker volume ls --format '{{.Name}}' --filter name=archiv_probe_restore_sammlung
   ```

   Die zweite Ausgabe muss leer sein. Bei einem noch verwendeten Volume den Compose-Abbau für genau das Projekt
   wiederholen und danach erneut prüfen. Bei abweichendem Namen oder Labels nichts entfernen und den Lauf als nicht
   bereinigt melden. Ein fehlgeschlagenes Aufräumen verhindert den nächsten Probelauf. Die Dienste starten nach einem
   Neustart nicht automatisch; es werden keine globalen Bereinigungsbefehle verwendet.

## Lokal vor dem VPS-Lauf

`bash tools/probe-lokal.sh` erzeugt synthetische Dumps, einen Probe-Realm, Inventare und Bucket-Teile über den
lokalen Sicherungslauf und startet danach die unveränderte `deploy/probe/compose.yml` mit
`tools/probe-lokal.override.yml`. Docker, Java 25, Maven, `age`, `age-keygen`, OpenSSL, Python 3, `curl` und `tar`
und `jq` müssen lokal verfügbar sein. Der Lauf baut die Images aus dem aktuellen Worktree und benötigt abhängig von Cache
und Docker-Leistung mehrere Minuten. Die synthetische Sammlung richtet sich nach der Quellstufe der Probe-Compose:
für B verwendet sie die regulären Aufbewahrungsfristen.

Die separate synthetische Sicherungs-Generalprobe läuft über
`deploy/backup/restore-uebung-lokal.sh`; dafür muss Python 3 verfügbar sein, um
einen freien Testport zu ermitteln. Ergebnis, Testumfang und Messstatus für
Aufgabe 31.4 stehen in den [Restore-Nachweisen](../abnahme/restore-probe-nachweise.md).
Ein fehlendes lokales Image ist eine Vorbedingungslücke: nicht automatisch
herunterladen und nicht durch einen Betriebs- oder Serverlauf ersetzen.

**Ort:** eigener lokaler App-Checkout. **Erfolg:** Exit `0` und die Schlusszeile
`Restore-Probe des aktuellen Worktrees abgeschlossen.`
**Fehler:** Exit `2` bei fehlender Voraussetzung, sonst bei fehlgeschlagenem Lauf insbesondere `3`; Diagnose lesen,
Ursache beheben und erst dann erneut starten. Der Lauf zeigt Exit-Codes, OOM-Status, Startdauer und die höchste
`docker stats`-Stichprobe pro Dienst. Die
Produktionslimits, CPU- und JVM-Optionen sowie `depends_on` bleiben für den aktuellen Stand unverändert. Gemessen wird insbesondere, ob die aktuelle API
unter dem Restore-Anmelde- und Prüflauf mit `MaxDirectMemorySize=16m` durchläuft. Der lokale Lauf belegt
weder die Leistung noch das Egress-Verhalten der VPS, ersetzt keine Prüfung mit echten Sicherungsartefakten und
misst Spitzen nur im Takt der `docker stats`-Abfrage. Wegwerf-Secrets werden zur Laufzeit erzeugt und nach dem Lauf
entfernt. Er ist ein Vorabtest mit vollständig synthetischen Daten.

Der öffentliche Manifest-Schlüssel für `restore` wird aus dem Wegwerf-Schlüssel der synthetischen Sammlung
abgeleitet; die gebauten Images enthalten daneben den regulären öffentlichen Schlüssel aus `docs/`. MinIO bildet
Object Lock im Modus COMPLIANCE nicht nach; der lokale Lauf belegt diesen Schutz nicht.
Der Export-Modus von `deploy/backup/restore-uebung-lokal.sh` benötigt die eigenen Image-Tags
`ARCHIV_RESTORE_PROBE_API_IMAGE` und `ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE`. `tools/probe-lokal.sh` erzeugt diese
eindeutig pro Lauf; bestehende Image-Tags und Compose-Projekte bleiben unverändert.

## Fehlerbilder

Die Zeile `Restore-Probe S3` zeigt den HTTP-Status und den geprüften S3-Fehlercode; fehlt der Code, steht «ohne», bei ungültigem Code «unbekannt».

In der Phase «Probe-Bucket bereinigen» meldet `Restore-Probe Bereinigung: <n> Versionen gesperrt bis <ISO-Datum>`
noch laufende Sperren. Die Probe bricht ab; nach Ablauf der spätesten Sperre erneut starten. Ein aktiver Legal Hold
hat kein Ablaufdatum und führt ebenfalls zum Abbruch; seine Ursache muss getrennt geklärt werden. Die App umgeht
keine Sperren. Unvollständige Versionslisten und fehlende Berechtigungen brechen die Bereinigung ebenfalls ab.
Die Bereinigung in der App beruht auf dem Entscheid von Fabian vom 04.12.2026.
Die maintenance-Allowlist für Phase und Diagnosezeile ist in maintenance#31 nachgeführt.

| Fehlerbild | Ort | Befehl oder Filter | Bekannte Ursache und Verweis |
| --- | --- | --- | --- |
| «SHA-256 steht nicht im Sicherungsregister» | Workflow-Log mit `Probe-Gate:`; Journal des Hash-Schreibers und Sicherungsregister | `sudo journalctl -u archiv-probe-hash-schreiber.service` und `sudo wc -l /srv/etc/archiv-probe-spiegel/hashes` | Der Hash-Schreiber las den Inhalt von `FERTIG` als ASCII und brach am UTF-8-Marker ab. Seit Urinet-ch/infomaniak-vps#25 gilt `FERTIG` nur als Marker: Schutz und Grösse werden geprüft, der Inhalt nicht gelesen; der Marker ist jetzt ASCII. Die Zeilenzahl des Registers muss mindestens der Anzahl Artefakte entsprechen; das Sicherungsverzeichnis steht in `probe-hash-schreiber.conf`. |
| `realm-import` endet mit Exit 137 | Workflow-Log mit `Probe-Restore: Dienst «…» …`; Kernel- und Docker-Journal | `sudo journalctl -k --since "<Zeit> UTC" \| grep oom-kill` und `sudo journalctl -u docker --since "<Zeit> UTC"` | Der Container-cgroup beendete den Import wegen Speichermangels: `kc.sh`-Vorgaben ohne passende `JAVA_OPTS` sowie zu knappes Metaspace-Limit. Anpassung: #884. |
| Probe-`api` startet nicht; S3-Zugang ist anonym | Workflow-Log mit `Probe-Restore: Dienst «…» …`; Container-Log im Journal | `sudo journalctl -t archiv-probe-logs --since "<Zeit> UTC"` | `credentials.type=static` war gesetzt, aber S3-Zugangsdaten fehlten; auf `anonymous` umgestellt (#885). |
| Probe-`api` wird erst spät gesund | Workflow-Log mit `Probe-Restore: Dienst «…» …`; Container-Log im Journal | `sudo journalctl -t archiv-probe-logs --since "<Zeit> UTC"` | Mit `cpus: 0.1` dauerte der Start lokal rund 208 s und auf der VPS mehr als 180 s; der Healthcheck gab nach 120 s + 4 × 15 s auf. #887 verlängert die Healthcheck-Schonfrist (`start_period`) auf 600 s, ohne die CPU anzuheben; das Budget nach Aufgabe 31.13 und Req 16.30 bleibt bestehen. |
| `Restore-Anmeldung fehlgeschlagen: Phase «Geschützter Aufruf», HTTP-Status 200` | Workflow-Log mit `Probe-Restore: Dienst «…» …`; Detailausgabe im Probe-Log | Prüfen, ob die Anmeldung für jeden Mandanten erfolgreich war und die Trefferlisten zum gesicherten Dokumentzähler passen. Bei Zählerformat V2 zählen auch verworfene Dokumente; die Prüfung berücksichtigt deshalb zusätzlich die Liste mit Status `VERWORFEN`. | Anmeldung und API-Aufruf waren erfolgreich, aber die Antwort entsprach nicht dem gesicherten Bestand: Bei Zähler 0 muss die Trefferliste leer sein; bei einem positiven Zähler muss mindestens ein Treffer mit gültiger ID vorliegen. Beim älteren Format V1 bleibt mindestens ein Treffer erforderlich. |
| S3/Egress: «S3-Konfiguration oder Wegwerf-Secrets sind ungültig» oder «Egress-Filter …» | Workflow-Log mit `Probe-Gate:`; Secret-Prüfung und Egress-Konfiguration | `sudo /usr/local/sbin/probe-secrets check` und `/srv/etc/probe-egress-targets` prüfen | S3-Konfiguration und Wegwerf-Secrets sowie die Ziele des Egress-Filters prüfen. |

Die Workflow-Logs nach den genannten Markern filtern. Das Journal mit dem Laufzeitpunkt in UTC eingrenzen; bei Exit 137
zusätzlich das Kernel-Journal prüfen. `sudo journalctl -u docker` zeigt nur Container-Zeitpunkte wie Start, Neustart und
ExitCode. Auf der VPS Docker-Befehle ausschliesslich mit `sudo` ausführen. Die Ausgabe von `docker compose run` enthält
keine Ausgabe der `depends_on`-Dienste; im Workflow-Log steht nur die Compose-Zeile «Probe-Restore: Dienst «…» endete
mit Exit-Code …» beziehungsweise «Probe-Restore: Dienst «…» ist nicht gesund». Die Ausgabe der Dienste selbst steht seit
Urinet-ch/infomaniak-vps#27 im Journal `archiv-probe-logs`.

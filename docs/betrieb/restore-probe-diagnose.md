# Restore-Probe: Diagnose

Dieses Runbook ergänzt die [Wiederherstellungsanleitung](../wiederherstellung.md). Es behandelt Fehlerbilder aus den
ersten echten Läufen; für den vollständigen Restore-Ablauf gilt weiterhin die Wiederherstellungsanleitung.

## Ablauf der Probe

1. Das Lauf-Manifest des jüngsten vollständigen Sicherungslaufs auswählen und seine Prüfsummen im Register abgleichen.
2. Alle benötigten Chiffrate aus der Zweitkopie holen und einzeln beim Probe-Gate mit ihrer SHA-256 registrieren.
3. Die Probe erst starten, wenn das Gate alle erwarteten Artefakte angenommen hat.
4. Datenbanken, Realm und Bucket wiederherstellen, Sperren prüfen und die Anmeldung testen.
5. Den Prüflauf ausführen; Ergebnis und Alarm enthalten nur IDs und Zähler.

## Fehlerbilder

| Fehlerbild | Ort | Befehl oder Filter | Bekannte Ursache und Verweis |
| --- | --- | --- | --- |
| «SHA-256 steht nicht im Sicherungsregister» | Workflow-Log mit `Probe-Gate:`; VPS-Journal | `sudo journalctl -t archiv-probe-logs --since "<Zeit> UTC"` | Hash-Schreiber zeigte auf einen alten Pfad. Die Datei `FERTIG` braucht danach einen UTF-8-Marker (`Urinet-ch/infomaniak-vps#25`). |
| `realm-import` endet mit Exit 137 | Workflow-Log mit `Probe-Restore: Dienst «…» …`; Kernel- und Docker-Journal | `sudo journalctl -k --since "<Zeit> UTC" | grep oom-kill` und `sudo journalctl -u docker --since "<Zeit> UTC"` | Der Container-cgroup beendete den Import wegen Speichermangels: `kc.sh`-Vorgaben ohne passende `JAVA_OPTS` sowie zu knappes Metaspace-Limit. Anpassung: #884. |
| Probe-`api` startet nicht; S3-Zugang ist anonym | Workflow-Log mit `Probe-Restore: Dienst «…» …`; Docker-Journal | `sudo journalctl -u docker --since "<Zeit> UTC"` | `credentials.type=static` war gesetzt, aber S3-Zugangsdaten fehlten; auf `anonymous` umgestellt (#885). |
| Probe-`api` wird erst spät gesund | Workflow-Log mit `Probe-Restore: Dienst «…» …`; Docker-Journal | `sudo journalctl -u docker --since "<Zeit> UTC"` | Zu geringe CPU-Zuteilung verzögerte den Start; Korrektur ist im offenen PR P44 «Probe: Java-Dienste mit ausreichend CPU starten» vorgesehen. |

Die Workflow-Logs nach den genannten Markern filtern. Das Journal mit dem Laufzeitpunkt in UTC eingrenzen; bei Exit 137
zusätzlich das Kernel-Journal prüfen. Auf der VPS Docker-Befehle ausschliesslich mit `sudo` ausführen. Die Ausgabe von
`docker compose run` enthält keine Ausgabe der `depends_on`-Dienste; dafür das Workflow-Log verwenden.

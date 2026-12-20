# SR-B5-01: Übergabe

Die Workflow-Ergänzung ist mit #1181 übernommen. Der Infra-Abgleich bleibt separat.

1. Im Infra-Repo auf einem eigenen Branch die Policy ergänzen und testen:

   ```sh
   cd ~/git/infomaniak-vps
   git switch -c werkzeug-policy
   git apply --check ~/git/dokumentenmanagement-copilot-kb111w/docs/betrieb/werkzeug-dienst-infra-policy.diff
   git apply ~/git/dokumentenmanagement-copilot-kb111w/docs/betrieb/werkzeug-dienst-infra-policy.diff
   bash tests/compose-policy-test.sh
   git add bin/compose-policy.py tests/compose-policy-test.sh
   git commit -m "Allow bounded pids_limit"
   git push -u origin werkzeug-policy
   ```

   Infra-PR erstellen und mergen. Danach die gemergte Policy auf der VPS einrichten; ein Infra-Merge allein genügt
   nicht. Platzhalter durch die bestehenden Werte ersetzen:

   ```sh
   git switch main
   git pull --ff-only
   SFTP_PORT='<bisheriger-port>' ./einrichten.sh 'debian@<host>'
   ```

2. Den aktuellen Stand der Infra-Policy und der Restore-Probe separat prüfen.

Das 1.7-CPU-Budget und das Werkzeug-Image werden durch den Workflow-Commit gemeinsam mit Compose wirksam. Die
Pflichtwerte für die Compose-Interpolation werden im Bundle bereitgestellt.

Für bis zu 500 MB Eingabe ist die Werkzeug-Dateigrenze 1 GiB; für Eingaben, Zwischen- und Ergebnisdateien zusammen
gilt 4 GiB pro Auftrag. Diese Grenzen betreffen Plattenplatz, nicht das unveränderte Speicherbudget des Dienstes.

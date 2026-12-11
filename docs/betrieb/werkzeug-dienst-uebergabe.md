# SR-B5-01: Übergabe

Reihenfolge: **Infra mergen und einrichten → Workflow-Commit auf den PR-Branch → denselben PR mergen → Deploy**.
Den Workflow-Diff nie separat vor dem PR auf `main` anwenden; den PR nie ohne den Workflow-Commit mergen.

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

2. Ausschliesslich auf dem **Branch dieses PRs** den Workflow-Diff committen und pushen:

   ```sh
   cd ~/git/dokumentenmanagement-copilot-kb111w
   git status --short --branch
   git apply --check docs/betrieb/werkzeug-dienst-budget-workflow.diff
   git apply docs/betrieb/werkzeug-dienst-budget-workflow.diff
   python3 -m unittest tools.test_pruefe_compose_konsistenz -q
   git add .github/workflows/infomaniak-deploy.yml
   git commit -m "Bundle Werkzeug service for deploy"
   git push origin HEAD:fix/l4620-werkzeug-abschottung
   ```

3. CI für den neuen Head abwarten, PR prüfen und den PR **mit diesem Workflow-Commit** mergen. Ohne den Commit fehlen
   Image und Variablen; mit separat vorgezogenem Commit kennt das alte Compose das zusätzliche Image noch nicht.
4. Deploy auslösen und den Werkzeug-Dienst auf `healthy` prüfen. Die Restore-Probe im Infra-Repo nachführen.

Das 1.7-CPU-Budget und das Werkzeug-Image werden durch den Workflow-Commit gemeinsam mit Compose wirksam. Die
Pflichtwerte für die Compose-Interpolation werden im Bundle bereitgestellt.

Für bis zu 500 MB Eingabe ist die Werkzeug-Dateigrenze 1 GiB; für Eingaben, Zwischen- und Ergebnisdateien zusammen
gilt 4 GiB pro Auftrag. Diese Grenzen betreffen Plattenplatz, nicht das unveränderte Speicherbudget des Dienstes.

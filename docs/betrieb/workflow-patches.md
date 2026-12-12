# Inventar der Workflow-Patches

Stand: 12.12.2026, Workflow-Basis `bd6600f20`. Die Ausgabe von
`python3 tools/pruefe_workflow_patches.py` prüft die Dateien in alphabetischer
Reihenfolge kumulativ in einem temporären Verzeichnis. Bereits angewendete
Patches werden nicht erneut angewendet. «Zieldatei fehlt» bedeutet, dass die
Anwendbarkeit in diesem Repository nicht geprüft werden kann.

**Die Serie ist noch nicht konfliktfrei.** Die nachstehende Reihenfolge ist
deshalb keine Freigabe zur vollständigen Anwendung.

| Patch | Zweck | Spec / Kennung | Status | Abhängigkeiten |
| --- | --- | --- | --- | --- |
| `ci-beschleunigung-workflow.diff` | CI-Ablauf anpassen | — | Konflikt: Bestandsstand | Aktueller CI-Stand |
| `ci-last-tests.diff` | CI-Tests ergänzen | — | Anwendbar | Aktueller CI-Stand |
| `ci-pr-ready-draft-race.diff` | CI-Ereignisbehandlung anpassen | — | Anwendbar | Keine erkannte |
| `ci-pruefwerkzeuge-workflow.diff` | Prüfwerkzeuge in CI ergänzen | — | Anwendbar | Keine erkannte |
| `compose-konsistenz-ci.diff` | Compose-Prüfung in CI | — | Bereits angewendet | Keine |
| `deploy-environment-workflow.diff` | Deploy-Umgebung ergänzen | — | Anwendbar | Deploy-Patches |
| `deploy-rollback-pruefung.diff` | Deploy-Ablauf prüfen | — | Anwendbar | Deploy-Patches |
| `keycloak-secrets-workflow.diff` | Workflow-Prüfung «Deploy-Secrets» | SR-B12-03 | Konflikt | Deploy-Patches |
| `leistungsmessung-ci.diff` | Leistungsmessung in CI berücksichtigen | Spec 01, Req 3.2, 5.5, 14.3 | Konflikt | CI-Patches |
| `namenssperre-salz-workflow.diff` | Workflow-Prüfung «Deploy-Secrets» | SR-B12-03 | Konflikt | Deploy-Patches |
| `restore-probe-testweg-workflow.diff` | Testweg der Restore-Probe anpassen | Spec 01, Aufgabe 31.4 | Zieldatei fehlt | Zielrepository |
| `restore-zaehlvergleich-workflow.diff` | Zählvergleich im Restore-Test ergänzen | Spec 01, Aufgabe 31.4 | Zieldatei fehlt | Zielrepository |
| `secretformate-workflow.diff` | Workflow-Prüfung «Deploy-Secrets» | SR-B12-03 | Anwendbar | Deploy-Patches |
| `sftp-ci-dependabot.diff` | Update- und CI-Prüfung «SFTP-CI/Dependabot» | SR-B12-04 | Anwendbar | Keine erkannte |
| `sftp-deploy-workflow-cidrs.diff` | SFTP-Deploy-Ablauf anpassen | Spec 09, Aufgaben 28.3–28.4; Req 16.18 | Konflikt | Deploy-Patches |
| `sftp-deploy-workflow.diff` | SFTP-Deploy-Ablauf anpassen | Spec 09, Aufgabe 28.3; Req 16.18 | Konflikt | Deploy-Patches |
| `speicherbudget-deploy-workflow.diff` | Speicherbudget im Deploy-Workflow prüfen | Spec 01, Req 16.18 | Bereits angewendet | Keine |
| `traefik-rauchtest-ci.diff` | Rauchtest in CI ergänzen | — | Anwendbar | Keine erkannte |
| `werkzeug-dienst-budget-workflow.diff` | Budgetprüfung im Deploy-Workflow | Spec 01, Req 16.30 | Bereits angewendet | Keine |
| `werkzeug-dienst-infra-policy.diff` | Compose-Policy-Prüfung anpassen | — | Zieldatei fehlt | Infra-Repository |

## Reihenfolge und offene Abgleiche

Die Prüfung verwendet die alphabetische Reihenfolge der Tabelle. Der Patch
`ci-last-tests.diff` wurde auf die aktuelle CI-Datei angepasst. Er und
`leistungsmessung-ci.diff` betreffen denselben Testschritt; ihre Alternativen
sind noch abzugleichen. Die Deploy-Patches müssen ebenfalls zusammengeführt
werden. Bereits angewendete Patches bleiben unverändert und werden nicht erneut
angewendet.

Die beiden Restore-Patches und der Infra-Policy-Patch benötigen ihre jeweiligen
Zieldateien; sie sind auf der Basis dieses Repositorys nicht neu erzeugbar
oder anwendbar.

# Stand der Workflow-Patches

Abgleich vom 20.12.2026 gegen `origin/main` bei `2337d1ced`. Der
[verbleibende Bestand](workflow-patches.md) ist separat aufgeführt. Die
Einordnung der drei Patches für andere Repositorys ist nicht nachgewiesen.

| Patch | Urteil | Beleg |
| --- | --- | --- |
| `betriebsendpunkte-workflow.diff` | Offen | Deploy-Workflow; Vorwärtsprüfung erfolgreich |
| `ci-aufteilung-backend.diff` | Übernommen, entfernt | CI-Workflow, #1393 |
| `ci-beschleunigung-workflow.diff` | Übernommen, entfernt | CI-Workflow, #873 und #1235 |
| `ci-last-tests.diff` | Offen | CI-Workflow; Vorwärtsprüfung erfolgreich |
| `ci-pr-ready-draft-race.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `ci-pruefwerkzeuge-workflow.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `compose-konsistenz-ci.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `deploy-environment-workflow.diff` | Übernommen, für Rückweg erhalten | Deploy-Workflow, #1322; Rückwärtsprüfung benötigt Aktualisierung |
| `deploy-log-maskierung-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `deploy-netzpruefung-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `deploy-rollback-pruefung.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `docker-hub-ausfall-workflow.diff` | Offen | CI-Workflow; Vorwärtsprüfung erfolgreich |
| `geschaeftsjahr-deploy-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1340 |
| `keycloak-secrets-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `leistungsmessung-ci.diff` | Überholt, entfernt | Gleichwertiger Vorschlag `ci-last-tests.diff` |
| `namenssperre-salz-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `privater-mandant-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1393 |
| `restore-probe-testweg-workflow.diff` | Ungeklärt | Zieldatei im Wartungs-Repository |
| `restore-zaehlvergleich-workflow.diff` | Ungeklärt | Zieldatei im Wartungs-Repository |
| `secretformate-workflow.diff` | Überholt, entfernt | Deploy-Workflow, #1306, #1339 und #1347 |
| `sftp-ci-dependabot.diff` | Übernommen, entfernt | CI-Workflow und Dependabot, #1305 |
| `sftp-deploy-workflow-cidrs.diff` | Überholt, entfernt | Deploy-Workflow, #864 und #1306 |
| `sftp-deploy-workflow.diff` | Überholt, entfernt | Deploy-Workflow, #847 und #1253 |
| `sicherung-shelltests-workflow.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `sicherungsalarm-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `speicherbudget-deploy-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1253 |
| `traefik-rauchtest-ci.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `werkzeug-dienst-budget-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1181 und #1306 |
| `werkzeug-dienst-infra-policy.diff` | Ungeklärt | Zieldateien im Infrastruktur-Repository |

Die drei externen Patches können in diesem Repository nicht gegen den
Zielstand geprüft oder aktualisiert werden. Der erhaltene Environment-Patch
ist kein unmittelbar anwendbarer Rückweg; siehe
[Deploy-Environment](deploy-environment.md). Die Prüfung unterscheidet
textuelle Anwendbarkeit von inhaltlicher Übernahme.

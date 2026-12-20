# Stand der Workflow-Patches

Abgleich vom 20.12.2026 gegen `origin/main` bei `b7778a201`. Der
[verbleibende Bestand](workflow-patches.md) ist separat aufgeführt. Die
beiden Wartungs-Patches wurden von Fabian am 20.12.2026 lesend gegen `main`
geprüft; ihre Vorwärtsprüfung bestand.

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
| `restore-probe-testweg-workflow.diff` | Offen, im Wartungs-Repository geprüft | Fabian bestätigte am 20.12.2026 den Vorwärtscheck gegen `main` |
| `restore-zaehlvergleich-workflow.diff` | Offen, im Wartungs-Repository geprüft | Fabian bestätigte am 20.12.2026 den Vorwärtscheck gegen `main` |
| `secretformate-workflow.diff` | Überholt, entfernt | Deploy-Workflow, #1306, #1339 und #1347 |
| `sftp-ci-dependabot.diff` | Übernommen, entfernt | CI-Workflow und Dependabot, #1305 |
| `sftp-deploy-workflow-cidrs.diff` | Überholt, entfernt | Deploy-Workflow, #864 und #1306 |
| `sftp-deploy-workflow.diff` | Überholt, entfernt | Deploy-Workflow, #847 und #1253 |
| `sicherung-shelltests-workflow.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `sicherungsalarm-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `speicherbudget-deploy-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1253 |
| `traefik-rauchtest-ci.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `werkzeug-dienst-budget-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1181 und #1306 |
| `werkzeug-dienst-infra-policy.diff` | Übernommen, entfernt | Fabian bestätigte am 20.12.2026 die erfolgreiche Rückwärtsprüfung im Infrastruktur-Repository |

Der erhaltene Environment-Patch
ist kein unmittelbar anwendbarer Rückweg; siehe
[Deploy-Environment](deploy-environment.md). Die Prüfung unterscheidet
textuelle Anwendbarkeit von inhaltlicher Übernahme.

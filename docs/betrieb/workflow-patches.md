# Inventar der Workflow-Patches

Stand: 20.12.2026, Basis `5f28b9fa`. Die Übersicht ist keine Freigabe zur
Anwendung. Patches für dieses Repository lassen sich einzeln und kumulativ mit
`python3 tools/pruefe_workflow_patches.py` prüfen.

## Offen

| Patch | Zweck | Stand und Beleg |
| --- | --- | --- |
| `betriebsendpunkte-workflow.diff` | Ergänzt HTTP-Prüfungen im Deploy-Workflow. | Offen, einzeln und in Serie anwendbar. |
| `ci-last-tests.diff` | Führt die Lasttests in einer isolierten Python-Umgebung in der CI aus. | Offen, einzeln und in Serie anwendbar. |
| `docker-hub-ausfall-workflow.diff` | Ermöglicht einen Spiegelweg für Container-Images in CI-Läufen. | Offen, einzeln und in Serie anwendbar. |
| `messprojekt-workflow.diff` | Ergänzt einen gesperrten Messprojekt-Zielpfad im Deploy-Workflow. | Offen; seit #1172 auf `main`, nicht angewendet. |
| `restore-probe-testweg-workflow.diff` | Ergänzt den Workflow für den Restore-Probe-Testweg. | Offen; Ziel im Wartungs-Repository, lesend geprüft am 20.12.2026 (Claude): Vorwärtscheck gegen `main` bestanden. |
| `restore-zaehlvergleich-workflow.diff` | Ergänzt den Zählvergleich nach einer Wiederherstellung. | Offen; Ziel im Wartungs-Repository, lesend geprüft am 20.12.2026 (Claude): Vorwärtscheck gegen `main` bestanden. |
| `deploy-diagnose-workflow.diff` | Ergänzt die Diagnose im Deploy-Gate. | Offen, Patch veraltet und entfernt; bei Bedarf neu erstellen. Siehe [Deploy-Diagnose-Gate](../ci-optimierung/deploy-diagnose-gate.md). |

Die beiden Restore-Patches zielen auf das Wartungs-Repository. Ihre
Workflow-Dateien liegen ausserhalb dieses Repositories.

Die Angaben zur Anwendbarkeit in der Tabelle beziehen sich auf den oben genannten
Stand. Die aktuelle Prüfung meldet für `betriebsendpunkte-workflow.diff` einen
Konflikt mit dem Bestandsstand; vor einer Anwendung den Patch neu prüfen.

## Werkzeugtests in der CI

Der Vorschlag, den Prüflisten-Regressionstest direkt im Job «Betriebsverweise und
Regressionstest-Zuordnung» auszuführen, wurde ohne Workflow-Patch umgesetzt: Seit #1948
liegt `tools/tests/test_pruefliste_betrieb.py` im bestehenden Unittest-Glob. Die
Workflow-Dateien blieben unverändert.

Der folgende Abgleich vom 20.12.2026 hatte die Tests noch nicht direkt in der CI aufgeführt.
Zehn davon liegen inzwischen unter `tools/tests/` und laufen durch den vorhandenen Glob:

- `tools/tests/test_benutzer_migration_entwurf.py`
- `tools/tests/test_benutzer_migrationsplan.py`
- `tools/tests/test_ci_browser_quote.py`
- `tools/tests/test_deploy_compose_probe.py`
- `tools/tests/test_pruefe_dokumentverweise.py`
- `tools/tests/test_rauchtest_go.py`
- `tools/tests/test_restore_uebung.py`
- `tools/tests/test_webseiten_grenzen_auswertung.py`
- `tools/tests/test_wechsel_pruefen.py`
- `tools/tests/test_pruefliste_betrieb.py`

`tools/test_pruefe_betriebsdoku.py` bleibt am bisherigen Ort und wird über
`tools/test_pruefe_betriebsverweise.py` mit `load_tests` in der CI ausgeführt.

## Übernommen, überholt oder entfernt

| Patch | Urteil | Beleg |
| --- | --- | --- |
| `ci-aufteilung-backend.diff` | Übernommen, entfernt | CI-Workflow, #1393 |
| `ci-beschleunigung-workflow.diff` | Übernommen, entfernt | CI-Workflow, #873 und #1235 |
| `ci-pr-ready-draft-race.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `ci-pruefwerkzeuge-workflow.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `compose-konsistenz-ci.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `deploy-environment-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1322 |
| `deploy-log-maskierung-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `deploy-netzpruefung-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `deploy-rollback-pruefung.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `geschaeftsjahr-deploy-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1340 |
| `kennzahlen-doku-ci.patch` | Übernommen, entfernt | `.github/workflows/ci.yml`: statischer Abgleich und Tests |
| `keycloak-secrets-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `leistungsmessung-ci.diff` | Überholt, entfernt | Ersetzt durch `ci-last-tests.diff` |
| `main-concurrency.diff` | Übernommen, entfernt | CI-Workflow, Concurrency für `main` |
| `namenssperre-salz-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `privater-mandant-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1393 |
| `secretformate-workflow.diff` | Überholt, entfernt | Deploy-Workflow, #1306, #1339 und #1347 |
| `sftp-ci-dependabot.diff` | Übernommen, entfernt | CI-Workflow und Dependabot, #1305 |
| `sftp-deploy-workflow-cidrs.diff` | Überholt, entfernt | Deploy-Workflow, #864 und #1306 |
| `sftp-deploy-workflow.diff` | Überholt, entfernt | Deploy-Workflow, #847 und #1253 |
| `sicherung-shelltests-workflow.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `sicherungsalarm-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1306 |
| `speicherbudget-deploy-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1253 |
| `traefik-rauchtest-ci.diff` | Übernommen, entfernt | CI-Workflow, #1305 |
| `ueberwachung-ci.patch` | Übernommen, entfernt | `.github/workflows/ci.yml`: synthetische Tests |
| `werkzeug-dienst-budget-workflow.diff` | Übernommen, entfernt | Deploy-Workflow, #1181 und #1306 |
| `werkzeug-dienst-infra-policy.diff` | Übernommen, entfernt | Lesend geprüft am 20.12.2026 (Claude): Rückwärtsprüfung im Infrastruktur-Repository bestanden |
| `backend-shards.diff` | Übernommen, entfernt | CI-Workflow, Backend-Shards |
| `ci-wordpress.patch` | Übernommen, entfernt | CI-Workflow, WordPress-Plugin-Job |

Die Prüfung unterscheidet textuelle Anwendbarkeit von inhaltlicher Übernahme.

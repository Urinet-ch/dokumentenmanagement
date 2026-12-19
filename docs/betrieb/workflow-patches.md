# Inventar der Workflow-Patches

Stand: 13.12.2026, Workflow-Basis `37f251959`. Der Status stammt aus
`python3 tools/pruefe_workflow_patches.py`: erst Einzelprüfung, danach kumulative
Prüfung in alphabetischer Dateireihenfolge in einem temporären Verzeichnis. Die
Workflow-Dateien im Worktree bleiben unverändert. «Risiko» meint hier nur
Änderungs- und Zusammenführungsaufwand, nicht eine Bewertung von Befunden.
Die Anwendung vom 13.12.2026 ist nachfolgend separat vermerkt; bei reinen
Einfügungen kann die automatische Prüfung die erneute Anwendbarkeit melden.

| Patch | Zweck | Spec / Kennung | Status | Abhängigkeiten | Empfohlene Reihenfolge | Risiko |
| --- | --- | --- | --- | --- | --- | --- |
| `ci-beschleunigung-workflow.diff` | CI-Ablauf anpassen | — (keine direkte Kennung im Patch) | Konflikt: aktueller Stand | Aktueller CI-Stand | Zurückstellen; auf aktuelle CI-Version neu erstellen und erneut prüfen | Mittel |
| `ci-last-tests.diff` | CI-Tests ergänzen | — (keine direkte Kennung im Patch) | Konflikt: aktueller Stand | Aktueller CI-Stand | Zurückstellen; auf aktuelle CI-Version neu erstellen und erneut prüfen | Mittel |
| `ci-pr-ready-draft-race.diff` | CI-Ereignisbehandlung anpassen | — (keine direkte Kennung im Patch) | Angewendet | Keine erkannte | Nicht erneut anwenden | Mittel |
| `ci-pruefwerkzeuge-workflow.diff` | CI-Prüfwerkzeuge ergänzen | — | Angewendet | CI-Patches | Nicht erneut anwenden | Mittel |
| `compose-konsistenz-ci.diff` | Compose-Prüfung in CI | — (keine direkte Kennung im Patch) | Bereits angewendet | Keine | Nicht erneut anwenden | Niedrig |
| `deploy-environment-workflow.diff` | Deploy-Umgebung ergänzen | — | Anwendbar | Deploy-Patches | Mit den übrigen Deploy-Patches abgleichen | Mittel |
| `deploy-log-maskierung-workflow.diff` | Deploy-Log-Maskierung | KBDEPLOYLOG | Anwendbar; textueller Vorschlag | Deploy-Patches | Mit der Deploy-Patch-Gruppe prüfen | Hoch |
| `deploy-netzpruefung-workflow.diff` | Deploy-Netzprüfung | KBDEPLOYLOG | Anwendbar | `tools/pruefe_deploy_netze.py`; Deploy-Patches | Mit der Deploy-Patch-Gruppe prüfen | Hoch |
| `deploy-rollback-pruefung.diff` | Deploy-Ablauf prüfen | — (keine direkte Kennung im Patch) | Anwendbar | Überschneidet sich mit Deploy-Patches | 4; erst nach Abgleich der zusammengehörigen Deploy-Patches | Hoch |
| `keycloak-secrets-workflow.diff` | Workflow-Prüfung «Deploy-Secrets» | SR-B12-03 | Konflikt: Deploy-Patches | Deploy-Patches | Als Patch-Gruppe erneut testen | Hoch |
| `kennzahlen-doku-ci.patch` | Kennzahlen-Dokumentation in CI prüfen | — | Angewendet; Kontext abgeglichen | CI-Patches | Nicht erneut anwenden | Niedrig |
| `leistungsmessung-ci.diff` | Leistungsmessung in CI berücksichtigen | Spec 01, Req 3.2, 5.5, 14.3 | Konflikt: CI-Patches | CI-Patches | Mit den CI-Patches abgleichen; Reihenfolge vor Anwendung neu testen | Mittel |
| `namenssperre-salz-workflow.diff` | Workflow-Prüfung «Deploy-Secrets» | SR-B12-03 | Konflikt: Deploy-Patches | Deploy-Patches | Als Patch-Gruppe erneut testen | Hoch |
| `restore-probe-testweg-workflow.diff` | Testweg der Restore-Probe anpassen | Spec 01, Aufgabe 31.4 | Konflikt: aktueller Stand | Aktueller Restore-Workflow | Zurückstellen; mit dem aktuellen Workflow neu erstellen und testen | Hoch |
| `restore-zaehlvergleich-workflow.diff` | Zählvergleich im Restore-Test ergänzen | Spec 01, Aufgabe 31.4 | Konflikt: aktueller Stand | Aktueller Restore-Workflow | Zurückstellen; mit dem aktuellen Workflow neu erstellen und testen | Mittel |
| `secretformate-workflow.diff` | Workflow-Prüfung «Deploy-Secrets» | SR-B12-03 | Anwendbar | Überschneidet sich mit SFTP-Deploy-Patches | 3; nur nach Abgleich mit den SFTP-Deploy-Patches | Hoch |
| `sicherung-shelltests-workflow.diff` | Sicherungs- und Restore-Shelltests in CI ausführen | SR-B13-09 | Angewendet | Aktueller CI-Stand | Nicht erneut anwenden | Niedrig |
| `sftp-ci-dependabot.diff` | Update- und CI-Prüfung «SFTP-CI/Dependabot» | SR-B12-04 | Angewendet | Keine erkannte | Nicht erneut anwenden | Mittel |
| `sftp-deploy-workflow-cidrs.diff` | SFTP-Deploy-Ablauf anpassen | Spec 09, Aufgaben 28.3–28.4; Req 16.18 | Konflikt: Deploy-Patches | SFTP-Deploy-Patches und Deploy-Prüfung | Gemeinsam mit `sftp-deploy-workflow.diff` vor den übrigen Deploy-Patches abgleichen | Hoch |
| `sftp-deploy-workflow.diff` | SFTP-Deploy-Ablauf anpassen | Spec 09, Aufgabe 28.3; Req 16.18 | Konflikt: Deploy-Patches | SFTP-Deploy-Patches und Deploy-Prüfung | Gemeinsam mit `sftp-deploy-workflow-cidrs.diff` vor den übrigen Deploy-Patches abgleichen | Hoch |
| `sicherungsalarm-workflow.diff` | Sicherungsalarm im Deploy berücksichtigen | — | Anwendbar | Deploy-Patches | Mit der Deploy-Patch-Gruppe prüfen | Mittel |
| `speicherbudget-deploy-workflow.diff` | Speicherbudget im Deploy-Workflow prüfen | Spec 01, Req 16.18 | Bereits angewendet | Keine | Nicht erneut anwenden | Niedrig |
| `traefik-rauchtest-ci.diff` | Rauchtest in CI ergänzen | — (keine direkte Kennung im Patch) | Angewendet | Keine erkannte | Nicht erneut anwenden | Mittel |
| `ueberwachung-ci.patch` | Überwachungsprüfung in CI ausführen | — | Angewendet; Kontext abgeglichen | CI-Patches | Nicht erneut anwenden | Niedrig |
| `werkzeug-dienst-budget-workflow.diff` | Budgetprüfung im Deploy-Workflow | Spec 01, Req 16.30 | Bereits angewendet | Keine | Nicht erneut anwenden | Niedrig |
| `werkzeug-dienst-infra-policy.diff` | Compose-Policy-Prüfung anpassen | — (keine direkte Kennung im Patch) | Konflikt: aktueller Stand | Aktueller Policy- und Teststand | Zurückstellen; gegen beide aktuellen Dateien neu erstellen und testen | Hoch |

## Empfohlene Anwendungsreihenfolge

1. Bereits angewendete Patches nicht erneut anwenden.
2. Die in der Probe anwendbaren Patches in der geprüften Reihenfolge prüfen:
   `deploy-environment-workflow.diff`,
   `deploy-log-maskierung-workflow.diff`, `deploy-netzpruefung-workflow.diff`,
   `deploy-rollback-pruefung.diff`, `secretformate-workflow.diff`,
   `sicherungsalarm-workflow.diff`. Vor dem Anwenden die Überschneidungen der
   Deploy-Patches gemeinsam auflösen.
3. Die Konfliktgruppen zusammen prüfen: CI-Patches samt
   `leistungsmessung-ci.diff`; danach die SFTP-Deploy-Patches samt
   Deploy-Prüfung und Deploy-Secrets. Der angegebene Status ist die
   alphabetische kumulative Reihenfolge und ersetzt keine erneute Prüfung einer
   abweichenden Anwendungsreihenfolge.
4. Patches mit Konflikt zum aktuellen Stand zuerst auf die aktuelle Datei
   aktualisieren; erst danach erneut einzeln und kumulativ prüfen.

## Veraltet: kann gelöscht werden

Diese Patches sind bereits angewendet und können nach separatem Entscheid
entfernt werden. Sie bleiben in diesem PR unverändert:

- `compose-konsistenz-ci.diff`
- `speicherbudget-deploy-workflow.diff`
- `werkzeug-dienst-budget-workflow.diff`

## Deploy-Gruppe: Anwendung vom 13.12.2026

Der Status dieses Abschnitts ersetzt den früheren Tabellenstatus: Die Patches
`deploy-log-maskierung-workflow.diff`, `deploy-netzpruefung-workflow.diff`,
`sicherungsalarm-workflow.diff`, `secretformate-workflow.diff` und
`deploy-rollback-pruefung.diff` sind angewendet und nicht erneut anzuwenden.
`deploy-environment-workflow.diff` ist am 13.12.2026 von Hand angewendet (der Patch passte wegen #1306 nicht mehr), nachdem Fabian die 21 Secrets im Environment `produktion` eingetragen hat.

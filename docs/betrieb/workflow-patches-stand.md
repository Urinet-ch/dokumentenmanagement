# Stand der Workflow-Patches

Patch-Prüfstand: 14.12.2026, `origin/main` bei `ec9c05f387f00b64701abdf630e730212f95b506`.
Die 29 Patch-Dateien auf dem genannten `origin/main`-Stand wurden einzeln mit
`git apply --check` und `git apply --reverse --check` geprüft. «Übernommen»
bedeutet: Rückwärtsprüfung erfolgreich; «offen anwendbar»: nur
Vorwärtsprüfung erfolgreich; «überholt»: beide Prüfungen fehlgeschlagen. Bei
Erfolg beider Prüfungen hat «übernommen» Vorrang. Die Prüfung ist textuell:
Ein fehlgeschlagener Rückwärtscheck schliesst eine inhaltliche Übernahme
nicht aus, und eine erfolgreiche Vorwärtsprüfung garantiert nicht, dass die
Änderung noch fehlt.

Der Betriebsnachweis zur Restore-Probe wurde am 17.12.2026 ergänzt; er ändert
nicht die dokumentierten Patch-Prüfungen auf dem Stand vom 14.12.

| Datei | Zweck | Status | Abhängig von |
| --- | --- | --- | --- |
| `betriebsendpunkte-workflow.diff` | Betriebsendpunkte im Deploy prüfen | offen anwendbar | Deploy-Workflow |
| `ci-beschleunigung-workflow.diff` | CI-Ablauf beschleunigen | überholt: Die spätere Aufteilung der Browser- und Backend-Jobs änderte den Kontext (#873, #1235). | Aktueller CI-Stand |
| `ci-last-tests.diff` | Lasttests in CI erweitern | überholt: Die spätere Aufteilung des Browser-Jobs änderte den anschliessenden Kontext (#873). | CI-Lasttests; Alternative zu `leistungsmessung-ci.diff` |
| `ci-pr-ready-draft-race.diff` | CI-Ereignisbehandlung anpassen | übernommen | Keine erkannte |
| `ci-pruefwerkzeuge-workflow.diff` | CI-Prüfwerkzeuge ergänzen | übernommen; beide Prüfungen erfolgreich, nicht erneut anwenden | CI-Workflow |
| `compose-konsistenz-ci.diff` | Compose-Prüfung in CI | überholt: Die CI-Gruppe ergänzte den Prüfteil und änderte seinen Kontext (#1305). | CI-Workflow |
| `datenschluessel-wechsel-workflow.diff` | Workflow für Datenschlüsselwechsel ergänzen | überholt: Die spätere Umsetzung änderte die Prüfung und übernahm den Zweck (#1365). | Separater Schlüsselwechsel, nicht der Stufenwechsel |
| `deploy-environment-workflow.diff` | Deploy-Umgebung ergänzen | überholt: Die Umgebung wurde nach der Deploy-Gruppe eingefügt (#1322). | Deploy-Workflow |
| `deploy-log-maskierung-workflow.diff` | Deploy-Log-Maskierung | überholt: Die Deploy-Gruppe und nachfolgende Anpassungen änderten den Kontext; die Übernahme ist dokumentiert (#1306). | Deploy-Workflow |
| `deploy-netzpruefung-workflow.diff` | Deploy-Netzprüfung | übernommen | Deploy-Prüfwerkzeug |
| `deploy-rollback-pruefung.diff` | Prüfung nach Deploy-Rollback | übernommen | Deploy-Workflow |
| `geschaeftsjahr-deploy-workflow.diff` | Geschäftsjahr-Regel im Deploy berücksichtigen | übernommen | Konfiguration und Wirksamkeitsprüfung gemäss [Go-Checkliste](privater-mandant-go.md) |
| `keycloak-secrets-workflow.diff` | Deploy-Prüfung für Keycloak ergänzen | überholt: Die spätere Deploy-Gruppe änderte und ergänzte den Prüfkontext (#1306). | Deploy-Prüfung |
| `leistungsmessung-ci.diff` | Leistungsmessung in CI berücksichtigen | überholt: Die spätere Aufteilung des Browser-Jobs änderte den anschliessenden Kontext (#873). | CI-Lasttests; Alternative zu `ci-last-tests.diff` |
| `privater-mandant-workflow.diff` | Scan-Zuordnung und Schlüsselbenutzer im Deploy ergänzen | übernommen (15.12.2026, Auftrag Fabian); Repo-Variablen `ARCHIV_SCAN_MANDANTEN` ist optional (leer = Standard) | Deploy-Workflow |
| `namenssperre-salz-workflow.diff` | Deploy-Prüfung der Namenssperre ergänzen | überholt: Die spätere Deploy-Gruppe änderte und ergänzte den Prüfkontext (#1306). | Deploy-Prüfung |
| `restore-probe-testweg-workflow.diff` | Testweg der Restore-Probe anpassen | konfliktbehaftet: Die Zieldatei fehlt in diesem Repository; eine spätere Änderung im Zielrepo ist hier nicht beurteilbar. | Restore-Workflow im anderen Repository |
| `restore-zaehlvergleich-workflow.diff` | Zählvergleich im Restore-Test ergänzen | konfliktbehaftet: Die Zieldatei fehlt in diesem Repository; eine spätere Änderung im Zielrepo ist hier nicht beurteilbar. | Restore-Test im anderen Repository |
| `secretformate-workflow.diff` | Deploy-Prüfung der Secretformate ergänzen | überholt: Die Deploy-Gruppe und spätere Formatprüfungen änderten den Prüfkontext (#1306, #1339, #1347). | Deploy-Prüfung |
| `sftp-ci-dependabot.diff` | SFTP-CI und Dependabot ergänzen | übernommen | CI und Dependabot |
| `sftp-deploy-workflow-cidrs.diff` | SFTP-Deploy-Konfiguration ergänzen | überholt: Die SFTP-Deploy-Erweiterung änderte den betreffenden Kontext (#864). | SFTP-Deploy |
| `sftp-deploy-workflow.diff` | SFTP-Deploy ergänzen | überholt: SFTP-Deploy und spätere Budgetänderungen ersetzten den früheren Kontext (#847, #1253). | SFTP-Deploy und Budgetprüfung |
| `sicherung-shelltests-workflow.diff` | Sicherungs- und Restore-Shelltests in CI | übernommen | CI-Workflow |
| `sicherungsalarm-workflow.diff` | Sicherungsalarm im Deploy berücksichtigen | offen anwendbar **nur textuell**: Der Eintrag ist bereits an anderer Stelle vorhanden; nicht erneut anwenden. | Sicherungsprüfung; siehe [Überwachung Stufe B](ueberwachung-stufe-b.md) |
| `speicherbudget-deploy-workflow.diff` | Speicherbudget im Deploy prüfen | übernommen | Budgetprüfung |
| `traefik-rauchtest-ci.diff` | Rauchtest in CI ergänzen | überholt: Die CI-Gruppe ergänzte den Prüfteil und änderte seinen Kontext (#1305). | CI-Workflow |
| `werkzeug-dienst-budget-workflow.diff` | Werkzeugdienst und Budget im Deploy berücksichtigen | überholt: Der Werkzeugdienst wurde eingebunden und die Deploy-Gruppe änderte den Kontext (#1181, #1306). | Werkzeugdienst und Deploy-Budget |
| `werkzeug-dienst-infra-policy.diff` | Compose-Policy für Werkzeugdienst anpassen | konfliktbehaftet: Die Zieldateien fehlen in diesem Repository; eine spätere Änderung im Zielrepo ist hier nicht beurteilbar. | Policy im anderen Repository; [Übergabe](werkzeug-dienst-uebergabe.md) |
| `kennzahlen-doku-ci.patch` | Kennzahlen-Dokumentation in CI prüfen | überholt: Die CI-Gruppe ergänzte den Prüfteil und änderte seinen Kontext (#1305). | CI-Workflow |
| `ueberwachung-ci.patch` | Überwachungsprüfung in CI ausführen | überholt: Die CI-Gruppe ergänzte den Prüfteil und änderte seinen Kontext (#1305). | CI-Workflow |

## Einordnung für den 18.12.

Die [Überwachungsanleitung](ueberwachung-stufe-b.md) nennt den Sicherungsalarm für
die Betriebsüberwachung; der zugehörige Patch ist zwar vorwärts anwendbar, seine
Änderung steht aber bereits im Workflow. **Nicht erneut anwenden.** Die
dokumentierte Aktivierung und der Nachweis bleiben davon getrennt.
Für den anderen offenen Patch `betriebsendpunkte-workflow.diff` nennen die
Begleitdokumente keine ausdrückliche Voraussetzung oder Empfehlung für das Go
am 18.12.; daraus wird keine solche abgeleitet.

Der Stufe-A-Restore-Lauf für `urinet` vom 15.12. genügte für den Wechsel (Entscheid Fabian 16.12.).
Die Zweitkopie und Restore-Abdeckung beider Mandanten sind durch die Stufe-B-Probe vom 17.12. belegt;
Umfang und Grenzen stehen im [Laufprotokoll](./restore-probe-lauf-2026-12.md). Weitere 31.4-Prüfungen
bleiben gemäss diesem Protokoll und Spec 01 offen. Die
[Restore-Diagnose](restore-probe-diagnose.md) beschreibt den isolierten Systemweg. Die
beiden Restore-Patches zielen nicht auf Dateien dieses Repositories; ihr Stand
im Zielrepo und ihre Eignung als dieser Systemweg sind hier nicht nachgewiesen.
Die bereits übernommene Geschäftsjahr-Ergänzung ersetzt nicht die in der
[Go-Checkliste](privater-mandant-go.md) verlangte Wirksamkeitsprüfung.

## Reihenfolge

In einem separaten Wegwerf-Worktree auf dem genannten Stand wurden die beiden
vorwärts anwendbaren Deploy-Patches in **beiden** Reihenfolgen nacheinander
geprüft: `betriebsendpunkte-workflow.diff` → `sicherungsalarm-workflow.diff`
und umgekehrt. Beide Reihenfolgen sind rein textuell anwendbar. Das ist keine
Anwendungsempfehlung für den bereits enthaltenen Sicherungsalarm. Für die
verbleibende offene Änderung besteht damit keine nachgewiesene
Patch-Reihenfolge; konfliktbehaftete Patches müssen im jeweiligen Zielrepo
zuerst neu geprüft werden.

Für den privaten Mandanten ist am 15.12.2026 `privater-mandant-workflow.diff` (Scan-Zuordnung) übernommen,
zusammen mit `ci-aufteilung-backend.diff`. Der frühere Patch `sicherung-mandant2-workflow.diff` (eigene Variable
für den privaten Alarm-Empfänger) entfällt: Der private Mandant nutzt denselben Empfänger wie `urinet`
(Entscheid Fabian 15.12.2026).

# Inventar der Workflow-Patches

Stand: 20.12.2026, Basis `517df4b67`. Dieses Inventar ist ein Teilstand;
es ist keine Freigabe zur Anwendung der Serie. Die Einzel- und Serienprüfung
erfolgt mit `python3 tools/pruefe_workflow_patches.py`.

| Patch | Einordnung | Beleg / weiterer Abgleich |
| --- | --- | --- |
| `betriebsendpunkte-workflow.diff` | Offen, einzeln anwendbar | Deploy-Workflow |
| `ci-last-tests.diff` | Offen, einzeln anwendbar | CI-Workflow; `docs/betrieb/leistungsmessung-stufe-b.md` |
| `deploy-environment-workflow.diff` | Übernommen, erhalten | `docs/betrieb/deploy-environment.md`: Rückweg |
| `docker-hub-ausfall-workflow.diff` | Offen, einzeln anwendbar | CI-Workflow; `docs/betrieb/docker-hub-ausfall.md` |
| `restore-probe-testweg-workflow.diff` | Offen; Ziel im Wartungs-Repository | Fabian bestätigte am 20.12.2026 den Vorwärtscheck gegen dessen `main` |
| `restore-zaehlvergleich-workflow.diff` | Offen; Ziel im Wartungs-Repository | Fabian bestätigte am 20.12.2026 den Vorwärtscheck gegen dessen `main` |

Die beiden offenen Patches zielen auf das Wartungs-Repository. Fabian hat sie
dort am 20.12.2026 lesend gegen `main` geprüft; die Vorwärtsprüfung bestand.
Ihre Workflow-Dateien liegen ausserhalb dieses Repositories.

Der frühere Prüfstand und die Nachweise für entfernte Patches stehen in
[Stand der Workflow-Patches](workflow-patches-stand.md).

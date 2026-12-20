# Inventar der Workflow-Patches

Stand: 20.12.2026, Basis `2337d1ced`. Dieses Inventar ist ein Teilstand;
es ist keine Freigabe zur Anwendung der Serie. Die Einzel- und Serienprüfung
erfolgt mit `python3 tools/pruefe_workflow_patches.py`.

| Patch | Einordnung | Beleg / weiterer Abgleich |
| --- | --- | --- |
| `betriebsendpunkte-workflow.diff` | Offen, einzeln anwendbar | Deploy-Workflow |
| `ci-last-tests.diff` | Offen, einzeln anwendbar | CI-Workflow; `docs/betrieb/leistungsmessung-stufe-b.md` |
| `deploy-environment-workflow.diff` | Übernommen, erhalten | `docs/betrieb/deploy-environment.md`: Rückweg |
| `docker-hub-ausfall-workflow.diff` | Offen, einzeln anwendbar | CI-Workflow; `docs/betrieb/docker-hub-ausfall.md` |
| `restore-probe-testweg-workflow.diff` | Zielstand ungeprüft | Workflow im separaten Wartungs-Repository |
| `restore-zaehlvergleich-workflow.diff` | Zielstand ungeprüft | Workflow im separaten Wartungs-Repository |
| `werkzeug-dienst-infra-policy.diff` | Zielstand ungeprüft | Policy im separaten Infrastruktur-Repository; Übergabe |

Die drei Patches für andere Repositorys lassen sich gegen diesen Stand nicht
prüfen: Ihre Quelldateien fehlen hier. Ein erfolgreicher Vorwärtscheck allein
belegt nicht, dass eine Änderung noch fehlt.

Der frühere Prüfstand und die Nachweise für entfernte Patches stehen in
[Stand der Workflow-Patches](workflow-patches-stand.md).

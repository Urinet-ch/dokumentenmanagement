# Release vorbereiten und durchführen

**Offen für Fabian: Freigabe Version 1.0.0.** Bis zu dieser Freigabe den PR als
Entwurf führen und weder Tag noch Release anlegen. Ein Push eines Tags `v*`
startet den Deploy-Workflow automatisch.

1. **Vorprobe:** Zielstand und aktuelle Vorversion festhalten. Migration,
   Bereitschaft und technischen sowie fachlichen Rückweg mit einem getrennten
   Testbestand prüfen; Ergebnisse und nicht geprüfte Punkte dokumentieren.
   Sicherung, Restore-Probe und weitere Betriebsvoraussetzungen separat prüfen.
   Siehe [Vorprobe](./deploy-vorprobe-2026-12-17.md) und
   [Deploy und Rollback](./deploy-rollback.md).
2. **PR und Freigabe:** Versionsänderung und Changelog gegen `main` prüfen.
   Nach Fabians Freigabe den PR regulär prüfen und erst bei grüner CI mergen.
   Den Merge-Commit auf `main` und dessen vollständigen grünen CI-Lauf abwarten;
   ein grüner PR-Lauf allein genügt nicht.
3. **Tag und Deploy:** Nach ausdrücklicher Freigabe `v1.0.0` auf den geprüften
   Commit von `main` setzen und pushen. Den dadurch gestarteten Workflow
   `infomaniak-deploy.yml` und sein Ergebnis beobachten. Der Workflow erlaubt
   auch einen manuellen Start auf `main`. Für beide muss der Ziel-Commit auf
   `main` liegen und der CI-Nachweis vorliegen. Ein Deploy über einen Tag
   startet automatisch; ein Push auf `main` allein startet diesen
   Deploy-Workflow nicht. Für reine Spec-Änderungen kennt der Workflow einen
   geerbten Nachweis; für dieses Release gilt der volle Lauf auf dem Commit.
4. **Prüfen:** Nach erfolgreichem Deploy die [Go-Probe](./go-probe.md) und den
   [Rauchtest](./rauchtest-go.md) mit dem Checkout des deployten Stands
   durchführen. Für jeden betroffenen Mandanten `archiv mandant pruefen
   <mandant-code> --json` über den freigegebenen Bedienweg ausführen und
   [Ergebnis und nicht prüfbare Punkte](./mandant-pruefen.md) beurteilen.
   Die einmaligen Prüfungen des leeren Startbestands gelten nicht als laufendes
   Kriterium. Interne Readiness und übrige Betriebsnachweise separat prüfen;
   Abweichungen klären, bevor der Stand freigegeben wird.
5. **Rückweg:** Bei fehlgeschlagenem Deploy Workflow-Ergebnis und gegebenenfalls
   automatischen Rollback prüfen. Vor einem weiteren Versuch Zustand und
   Rückwärtskompatibilität beurteilen. Ein Image-Rollback setzt weder Compose
   noch Datenbank, Schema oder Volumes zurück; eine Wiederherstellung ist ein
   separates Verfahren. Für den Rückweg auf den letzten erfolgreichen Stand
   die Voraussetzungen und Grenzen in [Deploy und Rollback](./deploy-rollback.md)
   beachten und danach erneut Bereitschaft und Prüfungen nachweisen.

# Release vorbereiten und durchführen

**Offen für Fabian: Freigabe Version 1.0.0.** Bis zu dieser Freigabe den PR als
Entwurf führen und weder Tag noch Release anlegen. Voraussetzung für diesen Ablauf
ist die Übernahme von #1617: Erst danach löst ein Tag `v*` keinen Deploy mehr aus.
Solange der Deploy-Workflow auf `main` noch auf Tags reagiert, keinen Release-Tag pushen.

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
3. **Deploy:** Den Workflow `infomaniak-deploy.yml` von Hand auf `main`
   starten und sein Ergebnis beobachten. Der Ziel-Commit muss auf `main` liegen
   und den vollständigen grünen CI-Nachweis tragen.
4. **Prüfen:** Nach erfolgreichem Deploy die [Go-Probe](./go-probe.md) und den
   [Rauchtest](./rauchtest-go.md) mit dem Checkout des deployten Stands
   durchführen. Für jeden betroffenen Mandanten `archiv mandant pruefen
   <mandant-code> --json` über den freigegebenen Bedienweg ausführen und
   [Ergebnis und nicht prüfbare Punkte](./mandant-pruefen.md) beurteilen.
   Die einmaligen Prüfungen des leeren Startbestands gelten nicht als laufendes
   Kriterium. Interne Readiness und übrige Betriebsnachweise separat prüfen;
   Abweichungen klären, bevor der Stand freigegeben wird.
5. **Tag:** Erst nach erfolgreichem Deploy und abgeschlossener Nachprüfung
   `v1.0.0` als Markierung auf den tatsächlich ausgelieferten Commit setzen
   und pushen. Vorher prüfen, dass #1617 auf `main` übernommen ist und ein Tag
   keinen Deploy mehr auslöst.
6. **Rückweg:** Bei fehlgeschlagenem Deploy Workflow-Ergebnis und gegebenenfalls
   automatischen Rollback prüfen. Vor einem weiteren Versuch Zustand und
   Rückwärtskompatibilität beurteilen. Ein Image-Rollback setzt weder Compose
   noch Datenbank, Schema oder Volumes zurück; eine Wiederherstellung ist ein
   separates Verfahren. Für den Rückweg auf den letzten erfolgreichen Stand
   die Voraussetzungen und Grenzen in [Deploy und Rollback](./deploy-rollback.md)
   beachten und danach erneut Bereitschaft und Prüfungen nachweisen.

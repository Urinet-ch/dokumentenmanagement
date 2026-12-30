# Release vorbereiten und durchführen

Version 1.0.0 hat Fabian am 21.12.2026 freigegeben: Sie wird mit dem nächsten
freigegebenen Deploy ausgeliefert; den Go-Stand markiert bis dahin der Tag
`v1.0.0-go`. Seit #1617 löst ein Tag keinen Deploy mehr aus; der Deploy wird
separat von Hand gestartet, der Tag folgt nach Deploy und Nachprüfung.

1. **Vorprobe:** Zielstand und aktuelle Vorversion festhalten. Migration,
   Bereitschaft und technischen sowie fachlichen Rückweg mit einem getrennten
   Testbestand prüfen; Ergebnisse und nicht geprüfte Punkte dokumentieren.
   Sicherung, Restore-Probe und weitere Betriebsvoraussetzungen separat prüfen.
   Siehe [Vorprobe](./deploy-vorprobe-2026-12-17.md) und
   [Deploy und Rollback](./deploy-rollback.md).
2. **PR und Freigabe:** Versionsänderung und Changelog gegen `main` prüfen.
   Nach Fabians Freigabe den PR regulär prüfen und erst bei grüner CI mergen.
   Den Merge-Commit auf `main` und dessen vollständigen grünen CI-Lauf abwarten;
   ein grüner PR-Lauf allein genügt nicht. Für diese Release-Freigabe bleibt
   der vollständige Lauf erforderlich; der automatische Deploy-Nachweis kann
   bei reinen Spec-Änderungen unter seinen Bedingungen den Nachweis des
   Vorgängers übernehmen.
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
   und pushen. Ein Tag löst keinen Deploy aus.
6. **Rückweg:** Bei fehlgeschlagenem Deploy Workflow-Ergebnis und gegebenenfalls
   automatischen Rollback prüfen. Vor einem weiteren Versuch Zustand und
   Rückwärtskompatibilität beurteilen. Ein Rollback stellt die vorherige
   Compose-Konfiguration nur wieder her, wenn der Zielhost den Infra-Stand aus
   Urinet-ch/infomaniak-vps#55 installiert hat und ein vorheriger Stand
   gespeichert ist; dies vor der Ausführung bestätigen. Datenbank, Schema und
   Volumes werden nicht zurückgesetzt; eine Wiederherstellung ist ein separates
   Verfahren. Für den Rückweg auf den letzten erfolgreichen Stand die
   Voraussetzungen und Grenzen
   in [Deploy und Rollback](./deploy-rollback.md) beachten und danach erneut
   Bereitschaft und Prüfungen nachweisen.

# Nachprüfungen nach Rollout vom 10.12.2026

Bezug ist der ausgerollte Stand `71a1065bd`. Die Übersicht zum Aufgabenstand nennt die Änderungen zu SR-B8-01 und SR-B8-04 als ausgerollt. Diese Checkliste bereitet die Nachprüfung vor; sie bestätigt keine Prüfung und ändert keinen Befundstatus.

## SR-B8-01 – Rollenaufteilung beim Datenbankzugriff

- **Zugehörige gemergte PRs:** #1110, #1141, #1149, #1155.
- **Durch Tests belegt:** `MandantEigentuemerTest` prüft die getrennten Laufzeit- und Eigentümerrechte, einschliesslich der fehlenden Änderungs- und Löschrechte auf geschützten Protokolltabellen. `MigrationKommandoStartTest` prüft, dass Migrationen mit der Eigentümerrolle ausgeführt werden. `DeployHaertungTest` prüft, dass die Migration vor der API abgeschlossen wird und nur der Migrationsdienst Zugriff auf die Eigentümeranmeldung erhält; `tools/test_deploy_compose_probe.py` prüft den Compose-Startpfad. Das sind Nachweise aus Tests und Konfiguration, keine Prüfung der laufenden VPS.
- **Am laufenden System durch Fabian:** Im GitHub-Actions-Lauf «Deploy» den erfolgreichen Rollout dieses Stands bestätigen. Danach über die Betreiberkonsole den Laufzeitstatus der Dienste und die Secret-Zuordnung der aktiven Compose-Konfiguration nur lesend prüfen: Migration erfolgreich abgeschlossen, API bereit, Eigentümeranmeldung ausschliesslich dem Migrationsdienst zugeordnet. Keine Secret-Werte anzeigen oder protokollieren.

## SR-B8-04 – Zugriffsprotokoll vor Mandantenabbau

- **Zugehörige gemergte PRs:** #1130, #1140, #1162.
- **Durch Tests belegt:** `MandantVollexportHandlerTest` prüft, dass der Export auf das Manifest-Nachlauf-Fenster wartet und fehlende oder spät sichtbare Protokollzeilen manifestiert werden, bevor das ZIP geschrieben wird. `MandantAbbauTest` prüft, dass ein fehlender oder veralteter Export sowie nicht manifestierte Protokollzeilen den Abbau blockieren. `ManifestPlanenAbbauTest` prüft das Einreihen eines Schlussmanifests bei Lücken für einen deaktivierten Mandanten. `ManifestZustaendigTest` prüft unter anderem die Vollständigkeit der Manifestfenster und Prüfsummen im Prüflauf. Das belegt Programmverhalten, nicht die tatsächliche Konfiguration oder Daten des laufenden Systems.
- **Am laufenden System durch Fabian:** Nur mit einem eigens dafür vorgesehenen, entbehrlichen Testmandanten und ohne echte Belege eine harmlose protokollierte Aktion ausführen. Danach `archiv mandant export <code>` abwarten, das ZIP mit `archiv mandant export <code> --download <exportId>` herunterladen und die enthaltenen `zugriff_protokoll.jsonl`-Zeilen anhand von `protokoll_blatt.jsonl` nach dem Verfahren in `docs/betrieb/mandantenabbau.md` prüfen. Anschliessend mit `archiv mandant abbauen <code> --nach-export <exportId> --dry-run` den Trockenlauf prüfen. Keinen tatsächlichen Abbau mit `--ausfuehren` an einem produktiven Mandanten auslösen; ein vollständiger Abbau-Test gehört ausschliesslich in eine dafür freigegebene, entbehrliche Umgebung.

# Nachprüfungen nach Rollout vom 10.12.2026

Bezug ist der ausgerollte Stand `71a1065bd`. Die Übersicht zum Aufgabenstand nennt die Änderungen zu SR-B8-01 und SR-B8-04 als ausgerollt. Die nachfolgenden Nachprüfungen halten den Stand vom 10.12.2026 fest.

## SR-B8-01 – Rollenaufteilung beim Datenbankzugriff

- **Zugehörige gemergte PRs:** #1110, #1141, #1149, #1155.
- **Durch Tests belegt:** `MandantEigentuemerTest` prüft die getrennten Laufzeit- und Eigentümerrechte, einschliesslich der fehlenden Änderungs- und Löschrechte auf geschützten Protokolltabellen. `MigrationKommandoStartTest` prüft, dass Migrationen mit der Eigentümerrolle ausgeführt werden. `DeployHaertungTest` prüft, dass die Migration vor der API abgeschlossen wird und nur der Migrationsdienst Zugriff auf die Eigentümeranmeldung erhält; `tools/tests/test_deploy_compose_probe.py` prüft den Compose-Startpfad. Das sind Nachweise aus Tests und Konfiguration, keine Prüfung der laufenden VPS.
- **Nachprüfung erledigt:** Fabian hat die Sichtkontrolle am 10.12.2026 durchgeführt; die geprüfte Zuordnung war korrekt. Die Nachprüfung am Code ist am selben Tag ebenfalls erfolgt.

## SR-B8-04 – Zugriffsprotokoll vor Mandantenabbau

- **Zugehörige gemergte PRs:** #1130, #1140, #1162.
- **Durch Tests belegt:** `MandantVollexportHandlerTest` prüft, dass der Export auf das Manifest-Nachlauf-Fenster wartet und fehlende oder spät sichtbare Protokollzeilen manifestiert werden, bevor das ZIP geschrieben wird. `MandantAbbauTest` prüft, dass ein fehlender oder veralteter Export sowie nicht manifestierte Protokollzeilen den Abbau blockieren. `ManifestPlanenAbbauTest` prüft das Einreihen eines Schlussmanifests bei Lücken für einen deaktivierten Mandanten. `ManifestZustaendigTest` prüft unter anderem die Vollständigkeit der Manifestfenster und Prüfsummen im Prüflauf. Das belegt Programmverhalten, nicht die tatsächliche Konfiguration oder Daten des laufenden Systems.
- **Nachprüfung:** Die Nachprüfung am Code ist am 10.12.2026 erfolgt. Der Live-Weg über Mandantenexport und Abbau ist wegen bekannter Fehler im Ablauf derzeit nicht zuverlässig ausführbar und darf erst nach deren Behebung versucht werden.

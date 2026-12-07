# Sicherheits-Workflow anwenden (Spec 13, Aufgabe 42.5)

`.github/workflows/` ist für Agenten gesperrt. Der neue Workflow `sicherheit.yml` und der Eintrag in `ci-fehler.yml`
liegen darum als [sicherheit-workflow.diff](./sicherheit-workflow.diff) bei; alles Übrige (Auswertung, Regeln,
Ausnahmen, Maven-Profile, Dependabot, `tech.md`) ist im selben PR schon im Repo. Der Patch wurde mit `git apply --check`
gegen den Stand des PR und mit actionlint 1.7.12 geprüft.

## Schritte für Fabian

1. Auf dem Branch des PR: `git apply docs/betrieb/sicherheit-workflow.diff`
2. Die beiden Workflow-Dateien committen und pushen. Der Auslöser `pull_request` für `tools/sicherheit/**` und den
   Workflow startet den ersten Lauf im PR.
3. Ist der Lauf durch (grün oder rot), ist 42.5 fertig; 42.6 übernimmt die Auswertung. Den Haken in `tasks.md` setzt der
   PR danach.

## Erster Lauf

Ein roter erster Lauf ist möglich und kein Fehler des Workflows: Die Images enthalten Pakete des Betriebssystems, für die
es noch keine Korrektur gibt. Über jede Meldung entscheidet 42.6, als Befund oder als datierte Ausnahme in
`tools/sicherheit/osv-scanner.toml`. Die Logs zeigen nur Zählungen je Stufe.

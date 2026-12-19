# Sicherheits-Workflow (Spec 13, Aufgabe 42.5)
`.github/workflows/sicherheit.yml` läuft täglich um 03:41 UTC, von Hand, bei Änderungen an Abhängigkeitsdateien oder
Dockerfiles auf `main` und in PRs, die `tools/sicherheit/` oder den Workflow ändern. Aktiv wird der Zeitplan mit dem Merge.
Die Werkzeuge, die Auswertung und der lokale Lauf mit Einzelheiten stehen in `tools/sicherheit/README.md`.

## Wenn der Lauf rot ist
1. `ci-fehler.yml` legt für ein rotes `main` ein Issue «CI rot auf main: Sicherheit» an oder ergänzt das offene. Log und
   Issue nennen nur Zählungen, weil das Repo öffentlich ist.
2. Einzelheiten lokal erzeugen (`tools/sicherheit/README.md`) und nur im privaten Befundordner festhalten.
3. Gibt es eine Korrektur, Paket oder Basis-Image anheben. Gibt es keine, entscheidet der Eigentümer: beheben, oder
   befristet annehmen mit einem Eintrag je Image, Paket und Kennung in `tools/sicherheit/ausnahmen-images.toml`.

## Befristete Ausnahmen
Die Ausnahmen vom 19.12.2026 gelten bis und mit 31.03.2027. Danach wird der Lauf ohne neuen Entscheid rot. Jeder Lauf
prüft sie neu; gibt es eine Korrektur, gilt die Ausnahme nicht mehr.

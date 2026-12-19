# Sicherheits-Workflow (Spec 13, Aufgabe 42.5)
`.github/workflows/sicherheit.yml` läuft täglich um 03:41 UTC, von Hand, bei Änderungen an Abhängigkeitsdateien oder
Dockerfiles auf `main` und in PRs, die `tools/sicherheit/` oder den Workflow ändern. Aktiv wird der Zeitplan mit dem Merge.
Die Werkzeuge, die Auswertung und der lokale Lauf mit Einzelheiten stehen in `tools/sicherheit/README.md`.

## Wenn der Lauf rot ist
1. `ci-fehler.yml` legt für ein rotes `main` ein Issue «CI rot auf main: Sicherheit» an oder ergänzt das offene. Log und
   Issue nennen nur Zählungen, weil das Repo öffentlich ist.
2. Einzelheiten lokal erzeugen (`tools/sicherheit/README.md`) und nur im privaten Befundordner festhalten.
3. Paket oder Basis-Image anheben. Bei den Images ist der Lauf nur rot, wenn es eine Korrektur gibt; oft genügt der
   nächste Deploy, weil er die Images neu baut.

## Lücken der Images ohne Korrektur
Sie machen den Lauf nicht rot (Req 4.5, geändert 07.12.2026, Entscheid Fabian). Der Lauf nennt ihre Anzahl je Image;
bewertet werden sie im Befundprozess und im privaten Befundordner.

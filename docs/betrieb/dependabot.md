# Abhängigkeitsüberwachung

Dependabot erfasst die Paketdateien aller Maven-Projekte, die npm-Projekte im Frontend und WordPress-Plugin, Composer
und pip sowie die Basis-Images der Dockerfiles einschliesslich des OCR-Spikes. Die GitHub-Actions-Dateien und
`backend/compose-devservices.yml` bleiben ebenfalls erfasst.

Die Ergänzungen folgen den bereits konfigurierten Update-Intervallen, Gruppen und expliziten Major-Ausnahmen in
`.github/dependabot.yml`. Dependabot-Änderungen werden vor der Übernahme wie andere Codeänderungen geprüft.

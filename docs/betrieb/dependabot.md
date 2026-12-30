# Abhängigkeitsüberwachung

Dependabot erfasst die Paketdateien aller Maven-Projekte, die npm-Projekte im Frontend und WordPress-Plugin, Composer
und pip sowie die Basis-Images der Dockerfiles einschliesslich des OCR-Spikes. Die GitHub-Actions-Dateien und
`backend/compose-devservices.yml` bleiben ebenfalls erfasst.

Die Ergänzungen folgen den bereits konfigurierten Update-Intervallen, Gruppen und expliziten Major-Ausnahmen in
`.github/dependabot.yml`: Die Prüfung läuft wöchentlich; neue Versionen werden frühestens sieben Tage nach
Erscheinen vorgeschlagen, ausgenommen Sicherheitsupdates. Dependabot-Änderungen werden vor der Übernahme wie andere
Codeänderungen geprüft. Die Basis-Images von PostgreSQL und Keycloak stehen zusätzlich in den Dev-Services-Einstellungen;
bei einem Update ist dort der Gleichstand nachzuziehen, den `DeployImagesTest` prüft.

# Prüflauf nach einer Wiederherstellung

Nach der Wiederherstellung für jeden betroffenen Mandanten einzeln den freigegebenen
Bedienweg für Betreiberkommandos ohne Eigentümerzugriff verwenden (siehe
[Admin-Kommandos](../../README.md#admin-kommandos-auf-der-vps)). Der kurzlebige Dienst
`api` benötigt ausreichend freie Ressourcen; keine zweite JVM im laufenden Dienst starten.

```sh
docker compose --project-directory <compose-verzeichnis> -f <compose-datei> \
  run --rm --no-deps -T -l traefik.enable=false api \
  sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar sicherung prueflauf --mandant <mandant-code>'
```

Das Kommando läuft unmittelbar und verwendet die vorhandenen App-Zugänge. Es speichert
den Bericht wie der geplante Prüflauf, verlängert gegebenenfalls Sperren und benachrichtigt
bei Abweichungen. Die Ausgabe enthält die Lauf-ID und Zähler. Exit 0 bedeutet keine
Abweichung, Exit 1 mindestens eine Abweichung, Exit 2 einen falschen Aufruf und Exit 3
einen technischen Fehler oder eine belegte Sperre. Bei belegter Sperre warten, bis der
vorgemerkte oder laufende Prüflauf beendet ist, und den Aufruf wiederholen. Bei einem
Fehler oder einer Abweichung den Lauf anhand seiner ID klären; ein abgebrochener Lauf
kann erneut von vorn gestartet werden.

In der Restore-Probe der Stufe P bleibt der bestehende Probeweg unverändert: Er zählt
Sperren nur und speichert keinen produktiven Bericht.

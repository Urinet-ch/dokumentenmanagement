# Prüflauf nach einer Wiederherstellung

Nach der Wiederherstellung für jeden betroffenen Mandanten einzeln den freigegebenen
Bedienweg für Betreiberkommandos ohne Eigentümerzugriff verwenden (siehe
[Admin-Kommandos](../../README.md#admin-kommandos-auf-der-vps)). Der kurzlebige Dienst
`api` benötigt zusätzlich bis zu 1024 MiB Speicher und 0.2 CPU. Zusammen mit den laufenden
Diensten sind das 4064 MiB deklarierte Speicherlimits und damit mehr als das Budget von
3040 MiB für den gleichzeitigen Betrieb. Vor dem Start den verfügbaren Speicher prüfen und
sicherstellen, dass für den zusätzlichen Dienst und die übrigen Dienste genügend Reserve
vorhanden ist; sonst nicht starten. Keine zweite JVM im laufenden Dienst starten.

Der Lauf liest jede Datei; seine Dauer hängt vom Bestand ab und kann deutlich länger als
bei anderen Betreiberkommandos sein. Die Mandanten nacheinander prüfen, nicht während eines
Deploys, hoher OCR-Last oder einer Speichermessung. In einer wiederaufnehmbaren
Terminal-Sitzung, z. B. mit `tmux`, starten; nach einer Unterbrechung die Sitzung wieder
aufnehmen und den Abschluss sowie den Exit-Code kontrollieren. Läuft der manuelle Prüflauf
zum geplanten Startzeitpunkt, versucht der Zeitplan den Start am nächsten Tag erneut;
am letzten Tag des Monats kann der Monatslauf dadurch ausfallen.

```sh
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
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

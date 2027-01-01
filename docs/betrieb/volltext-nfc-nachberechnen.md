# Gespeicherte Volltexte nach NFC normalisieren

Der Befehl `archiv volltext-nfc <mandant>` prüft gespeicherte Volltexte des angegebenen Mandanten. Ohne Option schreibt
er nichts. Die Ausgabe enthält nur Zähler.

Eine zweite Zeile zählt die Dokumente, deren Titel, Partnername oder Tags zerlegte Umlaute enthalten, je Feld eine Zahl.
Diese Felder ändert der Befehl nie, auch nicht mit `--schreiben` (Entscheid Fabian 01.01.2027).

## Ablauf

Den Lauf erst nach dem Deploy und je Mandant ausführen. Zuerst ohne Schreiboption prüfen:

```bash
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false api \
  sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar volltext-nfc <mandant>'
```

Das Ergebnis beider Zeilen Fabian vorlegen. Erst nach seiner Freigabe denselben Aufruf mit `--schreiben` wiederholen:

```bash
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false api \
  sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar volltext-nfc <mandant> --schreiben'
```

Der Schreiblauf bearbeitet höchstens 100 Dokumente je Datenbanktransaktion und kann nach einem Abbruch beliebig oft
wiederholt werden. Er beginnt bei jedem Aufruf neu und ändert nur Volltexte, deren NFC-Form noch abweicht. PostgreSQL
berechnet dabei den Suchvektor neu. Dateien, Prüfsummen, Sperren, Dokumentversionen und Änderungszeitpunkte bleiben
unverändert. Ein erneuter Prüflauf soll danach keine abweichenden Volltexte mehr melden. Die Zähler für Titel, Partnername und
Tags bleiben gleich.

Den Lauf nicht während eines Imports oder einer gleichzeitigen Datenbankwartung starten. Der Lauf wird nicht im PR
ausgeführt.

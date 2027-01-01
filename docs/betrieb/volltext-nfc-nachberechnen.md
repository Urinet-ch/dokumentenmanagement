# Gespeicherte Volltexte nach NFC normalisieren

Der Befehl `archiv volltext-nfc <mandant>` prüft gespeicherte Volltexte des angegebenen Mandanten. Ohne Option schreibt
er nichts. Die Ergebniszeile enthält nur Zähler.

## Ablauf

Den Lauf erst nach dem Deploy und je Mandant ausführen. Zuerst ohne Schreiboption prüfen:

```bash
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false api \
  sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar volltext-nfc <mandant>'
```

Nur wenn das Prüfergebnis plausibel ist, denselben Aufruf mit `--schreiben` wiederholen:

```bash
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false api \
  sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar volltext-nfc <mandant> --schreiben'
```

Der Schreiblauf bearbeitet höchstens 100 Dokumente je Datenbanktransaktion und kann nach einem Abbruch beliebig oft
wiederholt werden. Er beginnt bei jedem Aufruf neu und ändert nur Volltexte, deren NFC-Form noch abweicht. PostgreSQL
berechnet dabei den Suchvektor neu. Dateien, Prüfsummen, Sperren, Dokumentversionen und Änderungszeitpunkte bleiben
unverändert. Ein erneuter Prüflauf soll danach keine abweichenden Volltexte mehr melden.

Den Lauf nicht während eines Imports oder einer gleichzeitigen Datenbankwartung starten. Der Lauf wird nicht im PR
ausgeführt.

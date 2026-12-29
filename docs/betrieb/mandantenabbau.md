# Mandanten-Vollexport und Abbau

Der Vollexport schliesst vor dem Schreiben des ZIP bei Bedarf das Manifestfenster bis zum Exportzeitpunkt. Die exportierten
Zugriffsprotokollzeilen werden auf denselben Zeitpunkt begrenzt; spätere Zeilen gehören nicht zu diesem Export.
Damit hat jede exportierte Zeile ein Blatt in `protokoll_blatt.jsonl`. Ein Export vom Vortag kann veraltet sein,
wenn danach Dokumente geändert wurden. Vor einer Deaktivierung deshalb immer einen aktuellen Export erstellen und
prüfen.

Ist für denselben Tag bereits ein Schlussmanifest erstellt und sind seither neue Protokollzeilen hinzugekommen,
scheitert ein weiterer Vollexport mit «bereits festgehalten». Den Export nach Beginn des Folgetags
(Europe/Zurich) erneut anfordern und vor dem Abbau auf Aktualität prüfen. Diese Einschränkung gilt bis zum
Entscheid zu Req 15.6.

## Ablauf

Auf der VPS laufen `archiv mandant export` und `archiv mandant export --download` im kurzlebigen Dienst `api` ohne
Eigentümerzugriff. `archiv mandant abbauen` läuft im kurzlebigen Dienst `migration`, weil der Abbau die
Eigentümerverbindung braucht. Nie mit `docker exec` eine zweite JVM in der API starten. Betriebsweg und Wartungsfenster
stehen im README unter «Admin-Kommandos auf der VPS». Zwischen dem Einreihen und dem fertigen Export muss der
API-/Worker-Dienst wieder laufen.

Für die Abbau-Aufrufe die Platzhalter ersetzen und diesen einmaligen Aufruf verwenden:

```sh
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false \
  -v "<secret-verzeichnis>/s3_app_zugang_id:/run/secrets/s3_app_zugang_id:ro" \
  -v "<secret-verzeichnis>/s3_app_zugang_geheimnis:/run/secrets/s3_app_zugang_geheimnis:ro" migration \
  sh -c 'exec java $JAVA_OPTS_APPEND -Darchiv.secrets.pflicht=archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis -Darchiv.kommando.api-token-aktiv=false -jar /deployments/quarkus-run.jar <abbau-kommando>'
```

1. Vollexport anfordern: `archiv mandant export <code>`. Warten, bis der Auftrag fertig ist, und die Export-ID
   notieren.
2. Download-Adresse anfordern: `archiv mandant export <code> --download <exportId>`. Die ausgegebene vorsignierte
   Adresse ist einen Tag gültig; das ZIP ist sieben Tage verfügbar. ZIP über die Adresse herunterladen, zusammen mit
   den Prüfsummen prüfen und dem Kunden zustellen, bevor der Abbau beginnt.
3. Abbau zuerst trocken prüfen:
   `archiv mandant abbauen <code> --nach-export <exportId> --dry-run`
4. Nach erfolgreicher Prüfung den Mandanten deaktivieren:
   `archiv mandant abbauen <code> --nach-export <exportId> --ausfuehren --wer <name> --grund <text>`
   Für den Mandanten mit zusätzlicher Bestätigung `--bestaetigt-urinet` bereits beim Trockenlauf und auch bei jedem
   Ausführungsaufruf angeben. Der Mandant ist damit deaktiviert; die 30-tägige Wartefrist beginnt.
5. Nach Ablauf der Frist denselben Abbau-Aufruf mit `--ausfuehren` wiederholen. Bleiben gesperrte Objekte oder
   Ressourcen zurück, zeigt der Bericht den unvollständigen Abbau und das Kommando endet mit Exit 4; den Aufruf später
   wiederholen. Das Schema kann auch bei verbleibenden gesperrten Objekten entfernt sein. Die Ausgabe nennt auch die
   nötigen manuellen Schritte für mandantenspezifische Keycloak-Einträge.

Eine Deaktivierung ist nicht rückgängig zu machen. Darum muss der Kunde den Export vor der Deaktivierung erhalten
haben. Das ZIP wird beim Abbau aus dem Bucket entfernt.

## Protokollzeilen nachrechnen

Für eine Zeile aus `zugriff_protokoll.jsonl`:

1. JSON-Objekt aus der Zeile lesen und das Export-Zusatzfeld `bearbeiter` entfernen. Dieses Feld ist nicht Teil der
   gespeicherten Protokollzeile.
2. Das übrige Objekt als UTF-8 nach RFC 8785 (JCS) kanonisieren.
3. SHA-256 über die kanonisierten Bytes berechnen und den Hexwert kleingeschrieben ausgeben.
4. In `protokoll_blatt.jsonl` das Blatt mit `tabelle` gleich `zugriff_protokoll` und `zeile_id` gleich der `id` der
   Protokollzeile suchen. Dessen `sha256` muss dem berechneten Wert entsprechen.

Das Verfahren oben gilt für Zeilen in `zugriff_protokoll.jsonl`. Die separate `benutzer_verzeichnis.jsonl` ist eine
unveränderbare Benutzerhistorie und wird nicht über `protokoll_blatt` gehasht. `protokoll_blatt.jsonl` kann zusätzlich
Blätter für `dokument_version` enthalten.

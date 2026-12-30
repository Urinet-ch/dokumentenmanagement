# Realm-Abgleich

Der Import übernimmt die Realm-Datei nur bei der ersten Anlage. Dieser rein lesende Abgleich
vergleicht den bestehenden Realm mit `deploy/keycloak/realm-export.json` des zu prüfenden
freigegebenen Stands. Er ändert nichts und ersetzt weder die Betriebsfreigabe noch eine
vollständige Sicherheitsprüfung.

## Ausführung

Die beiden Skripte `realm-abgleich-vorlage.sh` und `vorlage-ausfuehren.sh` sowie die
Realm-Datei desselben freigegebenen Commits im Werkzeugverzeichnis bereitstellen. `jq`,
Dateirechte und Wegwerf-Container entsprechen dem bestehenden Verfahren
[«Passkey-Realm nachrüsten»](../../deploy/infomaniak/keycloak/README.md#passkey-realm-nachrüsten-aufgabe-243).
Die Realm-Datei im Werkzeugverzeichnis `realm-export.json` nennen. Nur der Betreiber führt
den folgenden Befehl im freigegebenen Betriebsverfahren aus; die Platzhalter bezeichnen lokale
Pfade im Betriebsverfahren:

```sh
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false \
  -e KC_OPTS="-Duser.home=/tmp -XX:+UseSerialGC -Xmx96m -XX:TieredStopAtLevel=1 -Xss512k" \
  -v "<jq-datei>:/usr/local/bin/jq:ro" -v "<werkzeugverzeichnis>:/arbeit:ro" \
  --entrypoint /bin/bash kc /arbeit/vorlage-ausfuehren.sh \
  /arbeit/realm-abgleich-vorlage.sh --soll /arbeit/realm-export.json
echo "Exit: $?"
```

`ARCHIV_BASIS_URL` muss wie beim Keycloak-Dienst gesetzt sein: Die Vorlage ersetzt damit den
gleichnamigen Platzhalter in Redirect-URIs und Web-Origins der Soll-Datei. Sie gibt die Adresse
nicht aus. `KC_REALM` ist standardmässig `urinet-archiv` und muss zum Realm in der Datei passen.
Die Anmeldung erfolgt über `vorlage-ausfuehren.sh`; Zugangsdaten nicht als Argument übergeben.

## Ergebnis und weiteres Vorgehen

Je Punkt zeigt das Werkzeug «gleich» oder «abweichend» mit Soll und Ist. Bei Redirect-URIs,
Web-Origins, Ereignistypen, Flow-Aliassen und den Archiv-Rollenzuordnungen werden nur Gleichheit
und Anzahl ausgegeben; bei Richtlinie, Profilvalidierung, Tokenabbildung und Anmeldeverfahren nur,
ob die erwartete Einstellung vorliegt. Der Abgleich prüft auch die TOTP-Parameter, die verpflichtende
TOTP-Einrichtung neuer Benutzer, die Passkey-Richtlinie und die Bindung der aktiven Anmeldeflows.
Für die Benutzerverwaltung muss das Profilattribut `mandant` genau einen Wert erlauben und der PWA-Token
muss diesen Wert als Claim ausgeben. SMTP vergleicht ausschliesslich,
ob Host und Absender gesetzt und ob Authentifizierung aktiviert sind. Das Passwort wird weder
verglichen noch ausgegeben. Rollen und Required Actions werden nur für die fest vorgegebenen
Namen geprüft; Flows werden auf ihre aktiven Bindungen und eigenen Aliasse geprüft, nicht auf die
einzelnen Ausführungen. Der Abgleich liest keine Benutzer und prüft daher weder die Inhaberzuweisung
noch das konkrete Attribut eines Kontos. Diese Kontoprüfungen erfolgen im
[Ablauf «privaten Inhaber anlegen»](./privater-mandant-go.md): der Token muss `mandant=fabian-aschwanden`
und die Rolle `inhaber` tragen. Dieser Token-Test belegt nur den Claim und die Rolle, nicht die
Zugriffstrennung zwischen Mandanten. Die Gegenprobe zur Verwaltungsisolation liefert
`VerwaltungIsolationTest`. Das Attribut ist einwertig; ein Konto gehört genau zu einem Mandanten.
Der Realm und die Clients sind gemeinsam, separate Benutzerkonten und Mandantenwerte bleiben getrennt.

- **Exit 0:** Alle aufgeführten Punkte stimmen überein.
- **Exit 1:** Bei ausgegebenen Vergleichsergebnissen weicht mindestens ein Punkt ab. Der Vergleich wurde
  vollständig durchgeführt. Das vorgeschaltete Anmeldeskript kann jedoch ebenfalls mit Exit 1 abbrechen;
  dann liegt kein Vergleich vor. Fehlermeldung und Ausgabe beachten.
- **Exit 2:** Ungültiger Aufruf oder fehlende Vorlagendatei; Argumente und Pfad korrigieren.
- **Exit 3:** Gemeldeter Abbruch des Abgleichs, zum Beispiel bei fehlender Realm-Erreichbarkeit, ungültiger Soll-Datei,
  fehlendem `ARCHIV_BASIS_URL` für enthaltene Platzhalter oder einer nicht auswertbaren Antwort.
  Es liegt kein vollständiger Vergleich vor. Anmeldung, Erreichbarkeit, Leserechte, Eingabedatei
  und benötigte Werkzeuge prüfen und erneut ausführen.

Auch andere Fehler des Containers oder eines Hilfsprogramms können den Aufruf abbrechen. Ohne vollständig
ausgegebene Vergleichsergebnisse liegt kein vollständiger Vergleich vor.

Eine Abweichung ist nicht automatisch ein Fehler: Insbesondere kann SMTP bewusst im Betrieb
nachgerüstet worden sein, obwohl die Realm-Datei keine SMTP-Werte enthält. Freigegebenen
Soll-Stand und dokumentierte Betriebsentscheide prüfen; ungeklärte Abweichungen vor der Freigabe echter Belege
klären. Änderungen nur über ein separat freigegebenes Betriebsverfahren ausführen und danach
den Abgleich wiederholen. Keine vertraulichen Werte in Ergebnisprotokolle übernehmen.

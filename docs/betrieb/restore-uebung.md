# Lokale Wiederherstellungsübung

Die Übung liest eine bereits entschlüsselte Sammlung und stellt sie in einem eigenen lokalen Compose-Projekt wieder
her. Sie ersetzt keine Wiederherstellung im Betrieb. Das Projekt verwendet einen lokalen Objektspeicher und ein
internes Netz; es veröffentlicht keine Netzwerkzugänge. Geplante Arbeiten, Mail und KI sind ausgeschaltet.

## Voraussetzungen

- Docker mit Compose, Python und OpenSSL auf dem eigenen Rechner.
- Eine vollständige entschlüsselte Sammlung mit `index` und allen dort genannten Dateien, einschliesslich der
  vollständigen Bucket-Ketten. Für den Vergleich der Dokumentzahlen muss sie Zähler im Format `v2` enthalten.
  Die Sammlung bleibt beim Aufräumen unverändert.
- Die zum Stand der Sicherung passenden lokalen API- und Keycloak-Images. Das API-Artefakt wird zuvor nach den
  Projektvorgaben gebaut. Die Images erhalten für die Übung diese lokalen Namen:

  ```sh
  mvn -f backend/pom.xml verify
  docker build --target archiv -t archiv:restore-roundtrip-archiv-restore-uebung -f backend/src/main/docker/Dockerfile.jvm backend
  docker build -t archiv:restore-roundtrip-kc-archiv-restore-uebung -f deploy/infomaniak/keycloak/Dockerfile deploy
  ```

- Die übrigen Images aus `deploy/backup/test/restore-compose.yml` müssen lokal vorhanden sein. Die Übung lädt
  keine Images nach.

## Ablauf

Die Befehle im Repository ausführen. `ARBEIT` ist ein **neuer absoluter Pfad**, `SAMMLUNG` der absolute Pfad zur
entschlüsselten Sammlung. Für `QUELLSTUFE` die Stufe der Sicherung einsetzen: `A` oder `B`.

```sh
ARBEIT='<absoluter Pfad zum neuen Arbeitsverzeichnis>'
SAMMLUNG='<absoluter Pfad zur entschlüsselten Sammlung>'
QUELLSTUFE='<A oder B>'

bash tools/restore_uebung.sh vorbereiten "$ARBEIT" "$SAMMLUNG" "$QUELLSTUFE"
bash tools/restore_uebung.sh einspielen "$ARBEIT"
bash tools/restore_uebung.sh pruefen "$ARBEIT"
bash tools/restore_uebung.sh aufraeumen "$ARBEIT"
```

`vorbereiten` reserviert das feste Übungsprojekt und legt ausschliesslich lokale Wegwerf-Zugangsdaten an.
`einspielen` lädt Datenbank und Objektketten ins Ziel und führt die bestehenden Restore-Prüfungen aus.
`pruefen` wiederholt den Prüflauf je Mandant, prüft vorhandene Manifeste und öffnet ein Dokument über die
geschützte Schnittstelle. Nur ein vollständig erfolgreicher Prüflauf meldet `BESTANDEN`. Bei
`NICHT BESTANDEN` nennt die Ausgabe den fehlgeschlagenen Schritt; die Wiederherstellung gilt dann nicht als
nachgewiesen.

Nach einem fehlgeschlagenen oder unterbrochenen Einspielen zuerst `aufraeumen` ausführen und die Übung mit einem
neuen Arbeitsverzeichnis beginnen. Das Aufräumen entfernt nur Ressourcen mit der Markierung dieser Übung und die
eigens angelegten Arbeitsdateien. Es löscht weder die Sammlung noch die lokalen Images. Falls das Aufräumen eine
abweichende Markierung oder einen Fehler meldet, keine fremden Docker-Ressourcen entfernen.

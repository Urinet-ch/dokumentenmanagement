# Lokale Wiederherstellungsübung

Diese lokale Übung ersetzt keine Wiederherstellung im Betrieb. Der erste Teil verwendet
ausschliesslich künstliche Daten. Für eine freigegebene echte Sicherung gilt der separate
Abschnitt «Mit entschlüsselter Sicherung üben (Stufe B)».

## Das brauchst du für die künstliche Übung

- Dieses Repository und ein Terminal im Repository-Ordner.
- Docker mit Compose, Maven, Java, Python 3, OpenSSL mit Ed25519-Unterstützung,
  `age`, `age-keygen`, `curl`, `tar` und `jq`.
- Die externen Images aus `deploy/backup/test/restore-compose.yml` und den Dockerfiles
  für API und Keycloak sind bereits lokal vorhanden. Die Übung lädt keine Images herunter.
- Mindestens 4 GiB Arbeitsspeicher für Docker sowie genügend Speicher für Sicherung,
  Container und temporäre Dateien.

Die Übung erstellt zwei künstliche Mandanten (`urinet` und `vhf-gsk`) und Wegwerf-Zugangsdaten.
Sie startet nur ein eigenes Docker-Projekt ohne öffentlich erreichbare Netzwerkzugänge. Andere laufende
Container und deren Daten werden nicht verwendet oder entfernt.

Vor der Vorbereitung prüft das Werkzeug, ob das lokale OpenSSL Ed25519-Schlüssel verarbeiten kann.
Fehlt die Unterstützung, folge dem nächsten Abschnitt.

## OpenSSL 3 installieren und prüfen

Installiere zuerst Homebrew gemäss der Anleitung auf <https://brew.sh/>. Öffne danach ein
Terminal. Auf einem Mac mit Apple-Chip führe diese beiden Befehle einzeln aus:

```sh
/opt/homebrew/bin/brew install openssl@3
export PATH="/opt/homebrew/opt/openssl@3/bin:$PATH"
```

Auf einem Intel-Mac lauten sie stattdessen:

```sh
/usr/local/bin/brew install openssl@3
export PATH="/usr/local/opt/openssl@3/bin:$PATH"
```

Prüfe im selben Terminal, ob OpenSSL 3 verwendet wird und Ed25519 funktioniert:

```sh
openssl version
openssl genpkey -algorithm Ed25519 -out /dev/null && echo 'Ed25519 funktioniert'
```

Die erste Ausgabe muss mit `OpenSSL 3.` beginnen, die zweite `Ed25519 funktioniert` melden.
Führe die Vorbereitung im selben Terminal erneut aus; in einem neuen Terminal ist der
`export`-Befehl erneut nötig.

## Künstliche Sicherung erstellen

Lege einen neuen Ordner an und setze `DATEN` auf seinen vollständigen absoluten Pfad. Der Ordner
muss neu sein und genügend Platz für die Sicherung haben. Wenn der Pfad bereits existiert, bricht
die Prüfung in der folgenden Zeile ohne Meldung ab; wähle dann einen neuen Pfad und führe sie erneut
aus. Die Übung prüft den freien Speicher vor dem Einspielen; das Docker-Volume braucht zusätzlich
Platz für Sicherung, Datenbank und Objektspeicher.

```sh
DATEN='<absoluter Pfad zu einem neuen Ordner>'
test ! -e "$DATEN" && mkdir -p "$DATEN/tmp"
```

Erstelle danach die künstliche Sicherung. Der Befehl baut die dafür benötigten Images und legt den
ausgewählten Lauf, die Klartexte, `sammlung/` mit `index` und die Image-Dateien unter `$DATEN/quelle`
ab. Die Images werden als TAR-Dateien mit Prüfsummen exportiert.

```sh
ARCHIV_RESTORE_MANDANTEN='urinet vhf-gsk' \
TMPDIR="$DATEN/tmp" \
ARCHIV_RESTORE_PROBE_EXPORT_DIR="$DATEN/quelle" \
ARCHIV_RESTORE_UEBUNG_PROJEKT='archiv-restore-uebung-b' \
ARCHIV_RESTORE_PROBE_API_IMAGE='archiv:restore-roundtrip-archiv-restore-uebung-b' \
ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE='archiv:restore-roundtrip-kc-archiv-restore-uebung-b' \
bash deploy/backup/restore-uebung-lokal.sh
```

Warte, bis der Befehl erfolgreich endet. Bei einer Fehlermeldung nicht mit der Wiederherstellung
fortfahren. Die Sicherung ist künstlich; trotzdem darfst du sie nicht veröffentlichen.

## Wiederherstellung ausführen

`ARBEIT` muss auf einen neuen absoluten Pfad zeigen. `AUSWAHL` ist der Pfad zum ausgewählten Lauf
mit `FERTIG`, `LAUF-MANIFEST` und `SHA256SUMS`; `KLARTEXT` enthält die entschlüsselten Dateien und
den Unterordner `kette/`. Das Werkzeug erstellt daraus selbst seine Restore-Sammlung.

```sh
ARBEIT="$DATEN/arbeit"
AUSWAHL="$DATEN/quelle/lauf"
KLARTEXT="$DATEN/quelle/klartext"
QUELLSTUFE='A'
PROJEKT='archiv-restore-uebung-b'

ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh vorbereiten "$ARBEIT" "$AUSWAHL" "$KLARTEXT" "$QUELLSTUFE"
ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh einspielen "$ARBEIT"
ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh pruefen "$ARBEIT"
ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh aufraeumen "$ARBEIT"
```

`vorbereiten` prüft die Sammlung und richtet das leere Ziel ein. `einspielen` stellt die Daten
wieder her. `pruefen` kontrolliert beide Mandanten, den Prüflauf, vorhandene Manifeste und das Öffnen
eines Dokuments. Sind keine Manifeste vorhanden, meldet es dies je Mandant. Nur die Meldung `BESTANDEN`
bedeutet, dass alle vorgesehenen Prüfungen erfolgreich waren; sie belegt nicht, dass Manifeste vorhanden sind.
Bei `NICHT BESTANDEN` steht dahinter, welcher Schritt fehlgeschlagen ist. Nicht weiterarbeiten,
bis die Ursache geklärt ist. Führe `pruefen` am selben Tag wie `einspielen` aus. Nach einem
Neustart von Docker oder des Macs aufräumen und die Übung neu beginnen.

## Fehlerfälle kontrollieren

Führe jeden Fehlerfall mit eigenen Kopien des ausgewählten Laufs und des Klartextordners aus.
Entferne im ersten Fall eine Datei aus der Kopie von `klartext/`. Verändere im zweiten Fall den
Inhalt einer verschlüsselten Datei aus der Laufkopie, ohne `SHA256SUMS` anzupassen. Die Originale
bleiben dadurch unverändert.

Führe für jede Kopie nur `vorbereiten` aus. Beide Fälle müssen mit `NICHT BESTANDEN` enden und
einen verständlichen Grund nennen. Die fehlgeschlagene Vorbereitung entfernt ihre eigenen
Teil-Dateien automatisch; `einspielen` wird dabei nicht gestartet. Eine fehlerhafte Probe gilt
nicht als bestandene Wiederherstellung.

## Aufräumen

Nach einer erfolgreichen Prüfung oder einem Fehlerfall den zugehörigen Arbeitsordner mit
`aufraeumen` entfernen. Das löscht nur Ressourcen, die zu dieser Übung gehören, sowie deren
Wegwerf-Zugangsdaten. Die künstliche Sammlung und lokale Images bleiben erhalten. Entferne sie
erst, wenn du sie nicht mehr brauchst, und lösche ausschliesslich die eigens dafür angelegten
Ordner beziehungsweise Images. Die Ordner `lauf/`, `klartext/` und `sammlung/` sind schreibgeschützt;
vor ihrem Löschen die Schreibrechte für die eigenen Ordner wiederherstellen.

### Unterbrochene Vorbereitung

Führe zunächst `aufraeumen` mit dem ursprünglichen Arbeitsordner und Projektnamen aus. War die
Unterbrechung unmittelbar nach dem Anlegen der Sperre, kann deren Beschriftung noch fehlen.
Nur wenn sicher keine Restore-Übung mehr läuft und der ursprüngliche Arbeitsordner noch nicht
existiert, prüfe im Repository-Ordner:

```sh
ls -la .restore-uebung.lock
```

Enthält die Sperre ausschliesslich die Dateien `markierung`, `arbeitsverzeichnis` und `projekt`
oder ist sie leer, und zeigt eine vorhandene Datei `arbeitsverzeichnis` auf den ursprünglichen
Arbeitsordner, entferne diese Dateien und danach den leeren Sperrordner:

```sh
rm -f -- .restore-uebung.lock/markierung .restore-uebung.lock/arbeitsverzeichnis .restore-uebung.lock/projekt
rmdir -- .restore-uebung.lock
```

Bei anderen Dateien, einem abweichenden Pfad oder einem bereits vorhandenen Arbeitsordner nichts
von Hand entfernen; die Zuordnung muss zuerst geklärt werden.

## Mit entschlüsselter Sicherung üben (Stufe B)

Dieser Abschnitt beschreibt eine **lokale Übung**, keinen Wiederaufbau des Betriebs und keine
Freigabe echter Daten. Verwende ihn nur mit einer ausdrücklich dafür freigegebenen Sicherung und
auf einem dafür zugelassenen Rechner. Die hier ausgeführten Befehle starten und löschen ausschliesslich
das eigene lokale Docker-Übungsprojekt. Sie führen keinen Deploy und keine Wiederherstellung im Betrieb aus.
Die Übung vergleicht den Manifest-Schlüssel mit `docs/manifest-schluessel.pub.pem`; eine Abweichung
stoppt die Vorbereitung.

Für diesen Teil brauchst du Docker mit Compose, Python 3 und OpenSSL 3 oder neuer mit
Ed25519-Unterstützung (siehe «OpenSSL 3 installieren und prüfen») sowie den ausgewählten Lauf, den Klartextordner und die unten
beschriebenen Image-Dateien. Maven und Java sind nur auf dem Mac zum Erstellen der Images nötig.

### Images bereitstellen

Baue das API- und das Keycloak-Anwendungs-Image auf einem Apple-Mac mit derselben Architektur
wie der Übungsrechner und dem gewünschten Repository-Stand. Lege die
exportierten TAR-Dateien und `SHA256SUMS` danach auf dem Notfall-Datenträger ab. Erneuere die Dateien
bei jeder verwendeten Version; Images auf dem Rechner der Übung werden nicht gebaut.

Baue zuerst das API-Artefakt und beide Anwendungs-Images. Ersetze `<API-Version>` und
`<Keycloak-Version>` jeweils durch denselben freigegebenen Versionsstand. Werte in spitzen Klammern
sind Platzhalter und dürfen nicht wörtlich eingegeben werden.

```sh
mvn -f backend/pom.xml -ntp -Dquarkus.quinoa=false -DskipTests package
docker build --target archiv --tag 'archiv:restore-api-<API-Version>' --file backend/src/main/docker/Dockerfile.jvm backend
docker build --tag 'archiv:restore-keycloak-<Keycloak-Version>' --file deploy/infomaniak/keycloak/Dockerfile deploy
bash tools/restore_uebung_images.sh export '<neuer absoluter Ordner>' '<Projektname>' 'archiv:restore-api-<API-Version>' 'archiv:restore-keycloak-<Keycloak-Version>'
```

Übertrage nur diese Image-Dateien und `SHA256SUMS` nach dem freigegebenen Verfahren auf den
Notfall-Datenträger. Auf dem Übungsrechner zuerst die Grundlagen-Images laden; die Versionen und
Prüfsummen entsprechen der Restore-Compose-Datei:

```sh
docker pull pgvector/pgvector:0.8.7-pg17-trixie@sha256:89947206f52eac3a9df9b663df7e76987cbdc623be6576b3a524953d568700d7
docker pull cgr.dev/chainguard/minio:latest@sha256:e8f093ed06f689c29bc6eb714971b0ccbf9134b564a8dea129df3d7acfad55ab
bash tools/restore_uebung_images.sh laden '<Image-Ordner>'
```

`laden` prüft `SHA256SUMS` und die Architektur vor `docker load`. Bei einer Abweichung nicht fortfahren.
Der Projektname ist ein neuer, eindeutiger Name aus Kleinbuchstaben, Zahlen, Bindestrich oder
Unterstrich; verwende denselben Namen beim Export und in jedem `restore_uebung.sh`-Befehl. Docker
muss mindestens 4 GiB Arbeitsspeicher haben. Für die Arbeitsdateien wird freier Speicher
für die Klartexte und eine Reserve benötigt; Docker prüft den Platz im eigenen Volume vor dem Restore.

### Vorbereiten und prüfen

Nimm den bereits ausgewählten und geprüften Lauf sowie genau den Klartextordner, den die Anleitung
`docs/wiederherstellung.md` bei der Entschlüsselung erstellt. Der ausgewählte Lauf muss `FERTIG`,
`LAUF-MANIFEST` und `SHA256SUMS` enthalten. Der Klartextordner enthält `archiv.dump`,
`keycloak.dump`, `keycloak-realm.tar`, `manifest.key`, `inventar-<mandant>.jsonl` und
`kette/<mandant>-<position>.bin`. Die Prüfsummen, die Bucket-Kette und die Entschlüsselung müssen
bereits erfolgreich geprüft sein. Lege für die Übung ein neues, separates Arbeitsverzeichnis an:

```sh
PROJEKT='<Projektname>'
ARBEIT='<neues absolutes Arbeitsverzeichnis>'
AUSWAHL='<ausgewählter Lauf>'
KLARTEXT='<absoluter Pfad zu klartext/>'

ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh vorbereiten "$ARBEIT" "$AUSWAHL" "$KLARTEXT" B
ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh einspielen "$ARBEIT"
ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh pruefen "$ARBEIT"
ARCHIV_RESTORE_UEBUNG_PROJEKT="$PROJEKT" bash tools/restore_uebung.sh aufraeumen "$ARBEIT"
```

Jeder Befehl ist einzeln auszuführen und sein Ergebnis abzuwarten. Nur `BESTANDEN` bedeutet,
dass die Übung vollständig war. Bei einem Fehler `aufraeumen` ausführen und den nächsten Versuch
mit einem neuen Arbeitsverzeichnis starten. Nach einem unterbrochenen Schritt kann `aufraeumen`
auch eine unvollständige Vorbereitung entfernen. Nach einem Neustart von Docker oder des Macs
aufräumen und neu beginnen; `pruefen` am selben Tag wie `einspielen` ausführen.
Wenn Dateien im Klartextordner nicht mehr gebraucht
werden, müssen sie separat und kontrolliert nach dem dafür geltenden Verfahren entfernt werden;
`aufraeumen` löscht diese Eingabedateien nicht.

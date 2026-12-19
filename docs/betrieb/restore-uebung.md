# Lokale Wiederherstellungsübung

Diese Übung zeigt mit künstlichen Daten, ob eine Sicherung in ein neues, lokales Ziel
wiederhergestellt werden kann. Sie ist nur ein Test am eigenen Rechner und ersetzt keine
Wiederherstellung im Betrieb. Verwende niemals echte Dokumente oder Zugangsdaten.

## Das brauchst du

- Dieses Repository und ein Terminal im Repository-Ordner.
- Docker mit Compose, Maven, Java, Python 3, OpenSSL und `age`.
- Die in `deploy/backup/test/restore-compose.yml` genannten Images sind bereits lokal
  vorhanden. Die Übung lädt keine Images herunter.
- Mindestens 4 GiB Arbeitsspeicher für Docker sowie genügend Speicher für Sicherung,
  Container und temporäre Dateien.

Die Übung erstellt zwei künstliche Mandanten (`urinet` und `vhf-gsk`) und Wegwerf-Zugangsdaten.
Sie startet nur ein eigenes Docker-Projekt ohne öffentlich erreichbare Netzwerkzugänge. Andere laufende
Container und deren Daten werden nicht verwendet oder entfernt.

## Künstliche Sicherung erstellen

Lege einen neuen Ordner an und setze `DATEN` auf seinen vollständigen absoluten Pfad. Der Ordner
muss neu sein und genügend Platz für die Sicherung haben. Die Übung prüft den freien Speicher vor
dem Einspielen; das Docker-Volume braucht zusätzlich Platz für Sicherung, Datenbank und Objektspeicher.

```sh
DATEN='<absoluter Pfad zu einem neuen Ordner>'
mkdir -p "$DATEN/tmp"
```

Erstelle danach die künstliche Sicherung. Der Befehl baut die dafür benötigten Images und legt den
ausgewählten Lauf, die Klartexte und die Image-Dateien unter `$DATEN/quelle` ab. Die Images werden
als TAR-Dateien mit Prüfsummen exportiert.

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
wieder her. `pruefen` kontrolliert beide Mandanten, den Prüflauf, die Manifeste und das Öffnen
eines Dokuments. Nur die Meldung `BESTANDEN` bedeutet, dass alle Prüfungen erfolgreich waren.
Bei `NICHT BESTANDEN` steht dahinter, welcher Schritt fehlgeschlagen ist. Nicht weiterarbeiten,
bis die Ursache geklärt ist.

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
Ordner beziehungsweise Images.

## Mit entschlüsselter Sicherung üben (Stufe B)

Dieser Abschnitt beschreibt eine **lokale Übung**, keinen Wiederaufbau des Betriebs und keine
Freigabe echter Daten. Verwende ihn nur mit einer ausdrücklich dafür freigegebenen Sicherung und
auf einem dafür zugelassenen Rechner. Die hier ausgeführten Befehle starten und löschen ausschliesslich
das eigene lokale Docker-Übungsprojekt. Sie führen keinen Deploy und keine Wiederherstellung im Betrieb aus.
Die Übung vergleicht den Manifest-Schlüssel mit `docs/manifest-schluessel.pub.pem`; eine Abweichung
stoppt die Vorbereitung.

### Images bereitstellen

Die Anwendungs-Images werden auf einem dafür vorgesehenen Build-Rechner bereitgestellt. Auf dem
Mac der Übung werden sie **nicht gebaut**. Wenn die API- und Keycloak-Images dort bereits verfügbar
sind, exportiere sie als Dateien mit Prüfsummen:

Lege dafür einen neuen, absoluten Ordner und einen eindeutigen Projekt-Namen fest. Ersetze die
Image-Namen durch die bereits verfügbaren API- und Keycloak-Images. Werte in spitzen Klammern sind
Platzhalter und dürfen nicht wörtlich eingegeben werden.

```sh
bash tools/restore_uebung_images.sh export '<neuer absoluter Ordner>' '<Projektname>' '<API-Image>' '<Keycloak-Image>'
```

Übertrage nur diese Image-Dateien nach dem freigegebenen Verfahren. Auf dem Übungsrechner zuerst die
Grundlagen-Images laden; die Versionen und Prüfsummen entsprechen der Restore-Compose-Datei:

```sh
docker pull pgvector/pgvector:0.8.7-pg17-trixie@sha256:89947206f52eac3a9df9b663df7e76987cbdc623be6576b3a524953d568700d7
docker pull cgr.dev/chainguard/minio:latest@sha256:e4d7e793dd1057d6b5c1157100022f00b3f78ca562aded06e88a6c32f75cb9a6
bash tools/restore_uebung_images.sh laden '<Image-Ordner>'
```

`laden` prüft `SHA256SUMS` vor `docker load`. Bei einer Prüfsummenabweichung nicht fortfahren.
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
ARCHIV_RESTORE_UEBUNG_PROJEKT='<Projektname>' bash tools/restore_uebung.sh vorbereiten '<neues absolutes Arbeitsverzeichnis>' '<ausgewählter Lauf>' '<absoluter Pfad zu klartext/>' B
ARCHIV_RESTORE_UEBUNG_PROJEKT='<Projektname>' bash tools/restore_uebung.sh einspielen '<Arbeitsverzeichnis>'
ARCHIV_RESTORE_UEBUNG_PROJEKT='<Projektname>' bash tools/restore_uebung.sh pruefen '<Arbeitsverzeichnis>'
ARCHIV_RESTORE_UEBUNG_PROJEKT='<Projektname>' bash tools/restore_uebung.sh aufraeumen '<Arbeitsverzeichnis>'
```

Jeder Befehl ist einzeln auszuführen und sein Ergebnis abzuwarten. Nur `BESTANDEN` bedeutet,
dass die Übung vollständig war. Bei einem Fehler `aufraeumen` ausführen und den nächsten Versuch
mit einem neuen Arbeitsverzeichnis starten. Nach einem unterbrochenen Schritt kann `aufraeumen`
auch eine unvollständige Vorbereitung entfernen. Wenn Dateien im Klartextordner nicht mehr gebraucht
werden, müssen sie separat und kontrolliert nach dem dafür geltenden Verfahren entfernt werden;
`aufraeumen` löscht diese Eingabedateien nicht.

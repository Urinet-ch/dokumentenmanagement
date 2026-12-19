# Lokale Wiederherstellungsübung

Diese Übung zeigt mit künstlichen Daten, ob eine Sicherung in ein neues, lokales Ziel
wiederhergestellt werden kann. Sie ist nur ein Test am eigenen Rechner und ersetzt keine
Wiederherstellung im Betrieb. Verwende niemals echte Dokumente oder Zugangsdaten.

## Das brauchst du

- Dieses Repository und ein Terminal im Repository-Ordner.
- Docker mit Compose, Maven, Java, Python 3, OpenSSL und `age`.
- Die in `deploy/backup/test/restore-compose.yml` genannten Images sind bereits lokal
  vorhanden. Die Übung lädt keine Images herunter.
- Genügend freien Speicher für die Sicherung, Container und temporären Dateien.

Die Übung erstellt zwei künstliche Mandanten (`urinet` und `vhf-gsk`) und Wegwerf-Zugangsdaten.
Sie startet nur ein eigenes Docker-Projekt ohne öffentlich erreichbare Netzwerkzugänge. Andere laufende
Container und deren Daten werden nicht verwendet oder entfernt.

## Künstliche Sicherung erstellen

Lege einen neuen Ordner an und setze `DATEN` auf seinen vollständigen absoluten Pfad. Der Ordner
muss neu sein und genügend Platz für die Sicherung haben.

```sh
DATEN='<absoluter Pfad zu einem neuen Ordner>'
mkdir -p "$DATEN/tmp"
```

Erstelle danach die künstliche Sicherung. Der Befehl baut die dafür benötigten lokalen Images und
legt die Sammlung unter `$DATEN/quelle/sammlung` ab. Verwende die beiden unten gezeigten Image-Namen
nicht für eigene Images.

```sh
ARCHIV_RESTORE_MANDANTEN='urinet vhf-gsk' \
TMPDIR="$DATEN/tmp" \
ARCHIV_RESTORE_PROBE_EXPORT_DIR="$DATEN/quelle" \
ARCHIV_RESTORE_PROBE_API_IMAGE='archiv:restore-roundtrip-archiv-restore-uebung' \
ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE='archiv:restore-roundtrip-kc-archiv-restore-uebung' \
bash deploy/backup/restore-uebung-lokal.sh
```

Warte, bis der Befehl erfolgreich endet. Bei einer Fehlermeldung nicht mit der Wiederherstellung
fortfahren. Die Sicherung ist künstlich; trotzdem darfst du sie nicht veröffentlichen.

## Wiederherstellung ausführen

`ARBEIT` muss auf einen neuen absoluten Pfad zeigen. `SAMMLUNG` ist der Pfad zur eben erstellten
Sammlung. Für eine Sicherung aus Stufe A verwendest du `A`, für Stufe B `B`.

```sh
ARBEIT="$DATEN/arbeit"
SAMMLUNG="$DATEN/quelle/sammlung"
QUELLSTUFE='A'

bash tools/restore_uebung.sh vorbereiten "$ARBEIT" "$SAMMLUNG" "$QUELLSTUFE"
bash tools/restore_uebung.sh einspielen "$ARBEIT"
bash tools/restore_uebung.sh pruefen "$ARBEIT"
bash tools/restore_uebung.sh aufraeumen "$ARBEIT"
```

`vorbereiten` prüft die Sammlung und richtet das leere Ziel ein. `einspielen` stellt die Daten
wieder her. `pruefen` kontrolliert beide Mandanten, den Prüflauf, die Manifeste und das Öffnen
eines Dokuments. Nur die Meldung `BESTANDEN` bedeutet, dass alle Prüfungen erfolgreich waren.
Bei `NICHT BESTANDEN` steht dahinter, welcher Schritt fehlgeschlagen ist. Nicht weiterarbeiten,
bis die Ursache geklärt ist.

## Fehlerfälle kontrollieren

Führe jeden Fehlerfall mit einer eigenen Kopie der Sammlung und einem neuen Arbeitsordner aus.
Entferne für den ersten Fall eine in `index` aufgeführte Datei; verändere für den zweiten Fall
den Inhalt einer anderen aufgeführten Datei. Die originale Sammlung bleibt dadurch unverändert.

Starte für jede Kopie die Befehle `vorbereiten` und `einspielen` wie oben. Beide Fälle müssen mit
`NICHT BESTANDEN` enden und einen verständlichen Grund nennen. Führe danach für den jeweiligen
Arbeitsordner `aufraeumen` aus, bevor du den nächsten Fall startest. Eine fehlerhafte Probe gilt
nicht als bestandene Wiederherstellung.

## Aufräumen

Nach einer erfolgreichen Prüfung oder einem Fehlerfall den zugehörigen Arbeitsordner mit
`aufraeumen` entfernen. Das löscht nur Ressourcen, die zu dieser Übung gehören, sowie deren
Wegwerf-Zugangsdaten. Die künstliche Sammlung und lokale Images bleiben erhalten. Entferne sie
erst, wenn du sie nicht mehr brauchst, und lösche ausschliesslich die eigens dafür angelegten
Ordner beziehungsweise Images.

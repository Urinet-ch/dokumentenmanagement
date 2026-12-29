# Datenschlüssel wechseln

Der Wechsel betrifft das Sammelpostfach und verschlüsselte Zugänge in allen vorhandenen Mandantenschemas, auch
abgeschaltete Postfächer. Er verändert keine archivierten
Dateien. Ein Chiffrat ohne Kennung gehört zur Schlüsselversion 1. Neue Chiffrate tragen die Version des aktuellen
Schlüssels; der vorherige Schlüssel dient ausschliesslich zum Lesen.

## Format

Für den Deploy `Version:Base64` verwenden: Die Version besteht aus einer bis zehn ASCII-Ziffern und liegt zwischen
1 und 2147483647; führende Nullen sind erlaubt. Ohne Präfix gilt Version 1. Der Schlüssel besteht aus Standard-Base64
für genau 32 Bytes mit abschliessendem Padding. Gross- und Kleinschreibung sind bedeutsam und dürfen nicht verändert
werden. Umgebender Leerraum und Leerraum unmittelbar nach dem Doppelpunkt werden entfernt; Leerraum innerhalb der
Version oder des Base64-Werts, mehrere Doppelpunkte und eine leere Version sind ungültig.

Die App akzeptiert darüber hinaus auch Versionen mit mehr als zehn Ziffern durch führende Nullen, ein führendes Pluszeichen,
andere von Java erkannte Dezimalziffern sowie Base64 ohne abschliessendes Padding. Der Deploy lehnt diese Schreibweisen
ab; sie sind deshalb nicht zu verwenden. Eine leere oder nur aus Leerraum bestehende Secret-Datei gilt in der App als
fehlend; ein nicht leerer, nur aus Leerraum bestehender Deploy-Wert wird hingegen abgelehnt.

## Vorbereitung

1. Eine vollständige Sicherung erstellen und ihre Wiederherstellbarkeit prüfen. Den bisherigen Schlüssel mit seiner
   Version aus dem Passwort-Manager bereithalten; GitHub zeigt den bestehenden Secret-Wert nicht an. Auch ältere
   Sicherungen benötigen den jeweils zugehörigen Schlüssel.
2. Ein Wartungsfenster wählen. Während des Wechsels dürfen keine älteren Instanzen oder anderen Schreiber mit alter
   Schlüsselkonfiguration Zugänge anlegen oder ändern. Das gilt auch für Mandanten in Provisionierung oder Abbau.
3. Einen neuen, unabhängigen Schlüssel aus 32 kryptografisch zufälligen Bytes erzeugen und sicher verwahren. Werte nie
   in Argumente, Umgebungsvariablen, Protokolle oder das Repository schreiben.
4. Jeder Schlüssel erhält eine positive, bisher nicht für einen anderen Schlüssel verwendete ganzzahlige Version.
   Die Secret-Datei enthält `Version:Base64` als eine Zeile. Der bisherige Inhalt ohne Präfix bedeutet Version 1.
   Aktuelle und vorherige Version müssen verschieden sein.

## Durchführung

1. Den bisherigen Wert aus dem Passwort-Manager als GitHub-Secret `ARCHIV_DATA_KEY_VORHER` und den neuen Wert als
   `ARCHIV_DATA_KEY` in der GitHub-Umgebung `produktion` setzen. Der Deploy stellt sie als Secret-Dateien
   `archiv_data_key_vorher` und `archiv_data_key`
   bereit. Konfiguration und Anwendung gemäss freigegebenem Deploy-Verfahren bereitstellen, bevor Zugänge geschrieben
   werden.
2. Im Wartungsfenster den Trockenlauf im kurzlebigen Dienst `api` über das freigegebene Admin-Verfahren ausführen.
   Die Platzhalter entsprechen dem [Admin-Aufruf in der README](../../README.md#admin-kommandos-auf-der-vps):

   ```bash
   sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
     run --rm --no-deps -T -l traefik.enable=false api \
     sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar datenschluessel neu-verschluesseln'
   ```

   Das Kommando meldet Anzahlen getrennt nach Postfächern, Quellen und Sammelpostfach. Ein Fehler oder ein fehlendes
   Mandantenschema, dessen Abbau nicht abgeschlossen ist, bricht den Lauf ab. Ein fehlendes Schema eines bereits
   vollständig abgebauten Mandanten wird übersprungen.
3. Nach erfolgreicher Prüfung denselben Aufruf mit `--ausfuehren` nach `neu-verschluesseln` ausführen. Das
   Sammelpostfach und jeder Mandant werden jeweils in einer eigenen Transaktion bearbeitet. Bereits abgeschlossene
   Bereiche bleiben bei einem späteren Fehler gespeichert; beide Schlüssel verfügbar lassen und nach Behebung erneut
   starten.
4. Trockenlauf wiederholen. Erst wenn er erfolgreich endet und in allen drei Bereichen «zu ändern» null ist,
   `ARCHIV_DATA_KEY_VORHER` entfernen und die Konfiguration per Deploy aktualisieren. Den Schlüssel für Sicherungen
   weiterhin sicher aufbewahren.
5. Falls Zugangsdaten selbst erneuert werden müssen, die Passwörter auch beim jeweiligen Anbieter ändern und die
   Zugänge im Archiv neu einrichten.

## Nach einer Wiederherstellung

Die Schlüsselversion der Sicherung anhand der Notfallunterlagen bestimmen und den zugehörigen Schlüssel aus dem
Passwort-Manager bereitstellen. Eingänge währenddessen geschlossen halten. Enthält die Sicherung nur eine ältere
Version, den zugehörigen Schlüssel als vorherigen und den gewünschten als aktuellen Schlüssel bereitstellen.
Enthält sie nach einem unterbrochenen Wechsel zwei Versionen, zuerst beide zugehörigen Schlüssel bereitstellen und
alle Zugänge wie oben auf einen dieser Schlüssel vereinheitlichen. Danach bei Bedarf den zuletzt verwendeten Schlüssel
als vorherigen und den gewünschten als aktuellen Schlüssel bereitstellen. Trockenlauf, Ausführung und abschliessenden
Trockenlauf durchführen. Erst nach erfolgreicher Prüfung den vorherigen Schlüssel aus der laufenden Konfiguration
entfernen und Eingänge wieder öffnen. Passwörter bei Bedarf beim Anbieter und im Archiv erneuern; ältere Schlüssel für
weitere Sicherungen aufbewahren.

## Rückweg

Solange beide Schlüssel verfügbar sind, kann die Rotation mit vertauschten aktuellen und vorherigen Secret-Dateien
und dem gleichen Kommando zurückgeführt werden. Zuerst Trockenlauf, dann Ausführung und abschliessend erneut
Trockenlauf. Version und Schlüssel bleiben dabei jeweils zusammen.

Diese Rückrotation funktioniert nur mit einer schlüsselbewussten Anwendung und beiden Schlüsselversionen; sie ist
kein Image-Rollback. Ein älteres Anwendungsimage kennt das neue Chiffratformat nicht, auch nicht bei Version 1.
Ein Image-Rollback allein stellt die Lesbarkeit deshalb nicht wieder her. Für die Rückkehr auf ein solches Image ist
die vor dem Wechsel erstellte Sicherung samt zugehörigem Schlüssel wiederherzustellen; spätere Änderungen würden
dabei verloren gehen. Vor einem Imagewechsel den Rückweg und das Wartungsfenster ausdrücklich berücksichtigen.
Für den am 16.12.2026 erfolgten Wechsel auf Stufe B war keine Datenschlüsselrotation vorgesehen; siehe
[Rückweg beim Wechsel](./rueckweg-wechsel.md).

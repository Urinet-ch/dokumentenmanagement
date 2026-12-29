# Manifest-Schlüssel (Ed25519)

Das Tages-Manifest (Spec 01, Req 15.2; Aufgabe 5.2) wird mit einem Ed25519-Schlüssel signiert. Der private
Schlüssel liegt nur als Secret-Datei `/run/secrets/archiv_manifest_key` auf dem Server (Req 16.9) und zusätzlich im
Passwort-Manager; der öffentliche Schlüssel liegt unter `docs/manifest-schluessel.pub.pem`, damit jedes Manifest
ohne Zugang zum Server prüfbar ist.

## Prüfen ohne Datenbank

Das Prüfwerkzeug braucht nur die Ablage (Lesezugriff auf den Bucket des Mandanten) und den öffentlichen Schlüssel:

```sh
archiv manifest pruefen <datum> [<bis-datum>] --mandant <code> --ohne-datenbank
```

Mit `--ohne-datenbank` startet es ohne Datenbank (keine Migration, keine Verbindung) und prüft Signatur, kanonische
Form, Hash-Kette mit Erneuerung und jeden Zeitstempel gegen seine abgelegten Prüfdaten. Welche Zeitstempel zu einem
Manifest festgehalten sind, liest es aus `vorher` des Folgemanifests. Für den jüngsten Tag eines Zeitraums ohne
Folgemanifest ist das nicht bestimmbar; das meldet es («festgehaltene Zeitstempel ohne Datenbank nicht bestimmbar»),
und ein unvollständiger Zeitstempel dieses Tages ist dann nur eine Meldung. `--mandant` ist Pflicht, weil die Liste der
Mandanten in der Datenbank steht.

Ohne den Schalter und mit konfigurierter Datenbank prüft das Werkzeug zusätzlich gegen die festgehaltenen Manifeste
(strenger): Die Datenbank bestimmt auch am jüngsten Tag, welche Zeitstempel festgehalten sind, und jede Abweichung
zwischen Datenbank, Ablage und Folgemanifest ist ein Fehler. Ist die Datenbank konfiguriert, aber nicht erreichbar,
endet das Werkzeug mit Exit 3, statt still auf die schwächere Prüfung auszuweichen.

Der signierte Manifestinhalt umfasst inzwischen zusätzliche SHA-256-Wurzeln für append-only-Protokolltabellen.
Ältere Manifeste ohne diese Wurzeln bleiben gültig und werden nicht umgeschrieben. Beim Wiederherstellen fehlender
Datenbankeinträge vergleicht das Archiv für solche alten Manifeste nur die vier bisherigen Protokolltabellen.
Zeilen der neu abgedeckten Tabellen im alten Fenster werden weder geprüft noch in der Tagesausgabe genannt und
führen nicht zur Ablehnung. Das nächste Manifest mit den erweiterten Wurzeln nimmt die dann vorhandenen Zeilen auf.
Für die Beurteilung einer Wiederherstellung belegt ein altes Manifest daher weder, dass diese Tabellen im damaligen
Fenster leer waren, noch die Vollständigkeit ihrer Zeilen. Der Übergang zwischen altem und erweitertem Inhalt ist
mit synthetischen Daten in `ManifestWiederherstellungTest` abgedeckt.

Gestartet wird das Werkzeug mit derselben Konfiguration wie das Archiv. Im Profil `prod` verlangt die Startprüfung
weiterhin die Secret-Dateien aus `archiv.secrets.pflicht`. Ausserhalb des Servers braucht es darum eine eigene
Konfiguration mit Lesezugriff auf den Bucket; eine solche Revisions-Konfiguration ist noch nicht vorbereitet. Auf der
VPS kann `manifest pruefen` als kurzlebiges Kommando im Dienst `api` laufen; es benötigt keine Eigentümerverbindung.
Mit Datenbank liest es über die App-Rolle, mit `--ohne-datenbank` startet es ohne Datenbankzugriff.

## Erzeugen (einmalig, Inhaber)

Auf einem vertrauenswürdigen Rechner, nicht auf dem Server und nicht in einer Agenten-Sitzung:

```sh
umask 077
openssl genpkey -algorithm ed25519 -out archiv_manifest_key.pem
openssl pkey -in archiv_manifest_key.pem -pubout -out manifest-schluessel.pub.pem
```

1. Inhalt von `archiv_manifest_key.pem` (PKCS#8-PEM, mit `-----BEGIN PRIVATE KEY-----`) als GitHub-Secret
   `ARCHIV_MANIFEST_KEY` im Repo setzen. Der Deploy-Workflow schreibt ihn als Secret-Datei `archiv_manifest_key` ins
   Bundle und bricht ab, wenn das Secret fehlt.
2. Denselben Inhalt im Passwort-Manager ablegen (Notfallunterlagen, `tech.md` «Plattform und Betrieb»).
3. `manifest-schluessel.pub.pem` per PR unter `docs/manifest-schluessel.pub.pem` ablegen.
4. Die lokale Datei `archiv_manifest_key.pem` sicher löschen.

Der öffentliche Schlüssel wird nie aus dem privaten abgeleitet. Das Archiv liest ihn aus
`archiv.manifest.oeffentlicher-schluessel` (SPKI-PEM), aus der Datei `archiv.manifest.oeffentlicher-schluessel-datei`
oder aus `docs/manifest-schluessel.pub.pem`, das der Build ins Artefakt kopiert. Ohne öffentlichen Schlüssel bricht
das Prüfwerkzeug ab, und das Signieren kann nicht prüfen, ob der private Schlüssel zum veröffentlichten passt; passt er
nicht, bricht das Signieren ab. Darum muss `docs/manifest-schluessel.pub.pem` vor dem ersten Deploy auf `main` liegen.

## Wechsel

Ein Schlüsselwechsel macht alte Manifeste nicht ungültig, sie bleiben mit dem alten öffentlichen Schlüssel prüfbar.
Den alten öffentlichen Schlüssel darum unter `docs/` behalten und mit dem Datum des letzten damit signierten Manifests
benennen. Das Prüfwerkzeug `archiv manifest pruefen` prüft heute mit einem Schlüssel; einen Zeitraum über einen
Wechsel hinweg in zwei Aufrufen prüfen.

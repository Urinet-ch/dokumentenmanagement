# QR-Zahlungsempfänger nachtragen
Das Kommando `archiv qr-empfaenger nachtragen <mandant>` ergänzt bei bestehenden Dokumenten den fehlenden
Zahlungsempfänger in `dokument.qr_daten` aus der gespeicherten PDF/A (Entscheid 27.12.2026, Spec 09 Folge 56.6).
Es ruft kein Sprachmodell auf und ist wiederholbar: Bereits ergänzte Dokumente werden nicht erneut ergänzt.
Neben `qr_daten` steigen bei jedem ergänzten Dokument `version` und `geaendert`, und es entsteht ein Eintrag in
`webseite_aenderung`.

## Aufruf auf der VPS
Wie die übrigen Betreiberkommandos ohne Eigentümerzugriff im kurzlebigen Dienst `api` (siehe
[Admin-Kommandos](../../README.md#admin-kommandos-auf-der-vps)); nie per `docker exec` im laufenden Container.
Platzhalter vor dem Aufruf ersetzen:
```bash
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false api \
  sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar qr-empfaenger nachtragen <mandant>'
```
- **Ruhige Zeit wählen:** Der Lauf rendert lesbare PDF/A-Dateien (Grenzen `archiv.ki.render-*`) und braucht dafür
  einen zweiten API-Container. Nicht während eines Imports, einer Sicherung oder gleichzeitiger OCR starten:
  Der Werkzeugdienst wird auch von der OCR belegt.
- **Arbeitsverzeichnis:** `archiv.qr-empfaenger.arbeitsverzeichnis`, Standard
  `${archiv.arbeit.verzeichnis}/qr-empfaenger`. Im Container (Benutzer ohne Home, Dateisystem `read_only`) liegt es
  damit im Volume «arbeit». Für die Prüfung wird die PDF/A dort mit Rechten 700/600 abgelegt und anschliessend
  gelöscht; bei einem unvorhergesehenen Prozessabbruch ist die Bereinigung nicht zugesichert.
- Je Mandant ein Aufruf. Der Lauf arbeitet ausschliesslich im Schema dieses Mandanten.

## Was geprüft wird
- Kandidaten: nicht verworfen, PDF/A vorhanden (`pdfa_fehlt` nicht gesetzt), Schlüssel, Version und SHA-256 der PDF/A
  gespeichert, Zahlungsempfänger fehlt, kein offener oder laufender `KI_VORSCHLAG`-Auftrag und keine offene, nicht
  abgelaufene `klassifizierung_sperre` (sonst scheiterte das Zurückschreiben vom Mac).
- Vor dem Lesen: Der Schlüssel muss zum Dokument passen, die SHA-256 der geladenen Datei muss stimmen.
- Beim Speichern: Schlüssel, PDF/A-Version, SHA-256 und fehlender Empfänger sowie Status, Aufträge und Sperre werden
  erneut geprüft. Bei Abweichung wird das Dokument nicht ergänzt. Die Einträge `qr` und `qrCode` werden durch die neu
  gelesenen Daten ersetzt; andere Einträge auf derselben Ebene in `qr_daten` bleiben erhalten.

## Ausgabe und Exit-Codes
Die Ergebniszeile enthält nur Zähler, keine QR-Werte und keine Dokument-IDs:
```
QR-Empfänger: <n> Dokumente geprüft, <m> ergänzt, <k> nicht lesbar, <f> Fristabläufe beim QR-Leser.
```
- `geprüft`: bearbeitete Kandidaten, auch wenn ihre PDF/A nicht gelesen werden konnte. Ohne gültigen QR-Code mit
  Empfänger wird nichts ergänzt; solche Dokumente werden bei einem späteren Lauf erneut geprüft.
- `nicht lesbar`: Schlüssel unbekannt oder abweichend, Prüfsumme abweichend, PDF/A fehlt im Objektspeicher, oder die
  Darstellung scheitert am Werkzeug, an der Zeitgrenze oder an einer Grenze (Seiten, Pixel, Ressourcen). Das Dokument
  wird übersprungen, der Lauf geht weiter.
- `Fristabläufe beim QR-Leser`: Der QR-Leser hat wegen der Zeitgrenze nicht alle Seiten geprüft. Bereits gefundene
  Codes bleiben erhalten; der Exit-Code ändert sich dadurch nicht.
- Abbruch statt «nicht lesbar»: volle Platte oder Netzabbruch beim Kopieren, Ein-/Ausgabe im Arbeitsverzeichnis,
  Objektspeicher gestört, Werkzeugdienst nicht erreichbar oder weist den Auftrag ab, Werkzeug nicht startbar.
  Die Fehlerzeile nennt den Klassennamen und bei Fachfehlern zusätzlich den Fehlercode, aber keine Fehlerdetails.
  Für einen nicht angelegten oder inaktiven Mandanten nennt die Fehlermeldung den eingegebenen Mandantencode.

| Exit | Bedeutung |
| --- | --- |
| 0 | Lauf vollständig, kein Dokument nicht lesbar |
| 1 | Lauf vollständig, mindestens ein Dokument nicht lesbar: Ursache je Dokument separat klären (Prüflauf); oder Mandant nicht angelegt bzw. nicht aktiv |
| 2 | Aufruf ungültig |
| 3 | technischer Fehler (Arbeitsverzeichnis, Platte, Netz, Objektspeicher, Werkzeugdienst, Unterbruch); Lauf später wiederholen |

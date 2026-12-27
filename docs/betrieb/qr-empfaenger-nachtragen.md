# QR-Zahlungsempfänger nachtragen
Das Kommando `archiv qr-empfaenger nachtragen <mandant>` ergänzt bei bestehenden Dokumenten den fehlenden
Zahlungsempfänger in `dokument.qr_daten` aus der gespeicherten PDF/A (Entscheid 27.12.2026, Spec 09 Folge 56.6).
Es ruft kein Sprachmodell auf, ändert keine anderen Felder und ist wiederholbar: Ein zweiter Lauf ergänzt nichts mehr.

## Aufruf auf der VPS
Wie die übrigen Betreiberkommandos ohne Eigentümerzugriff im kurzlebigen Dienst `api` (siehe
[Admin-Kommandos](../../README.md#admin-kommandos-auf-der-vps)); nie per `docker exec` im laufenden Container.
Platzhalter vor dem Aufruf ersetzen:
```bash
sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> -f /srv/etc/archiv-compose-run.yml \
  run --rm --no-deps -T -l traefik.enable=false api \
  sh -c 'exec java $JAVA_OPTS_APPEND -jar /deployments/quarkus-run.jar qr-empfaenger nachtragen <mandant>'
```
- **Ruhige Zeit wählen:** Der Lauf rendert jede betroffene PDF/A (Grenzen `archiv.ki.render-*`) und braucht dafür
  einen zweiten API-Container. Nicht während eines Imports oder einer Sicherung starten.
- **Arbeitsverzeichnis:** `archiv.qr-empfaenger.arbeitsverzeichnis`, Standard
  `${archiv.arbeit.verzeichnis}/qr-empfaenger`. Im Container (Benutzer ohne Home, Dateisystem `read_only`) liegt es
  damit im Volume «arbeit». Jede PDF/A liegt dort nur während ihrer Prüfung (Rechte 700/600) und wird danach gelöscht.
- Je Mandant ein Aufruf. Der Lauf arbeitet ausschliesslich im Schema dieses Mandanten.

## Was geprüft wird
- Kandidaten: nicht verworfen, PDF/A vorhanden (`pdfa_fehlt` nicht gesetzt), Schlüssel, Version und SHA-256 der PDF/A
  gespeichert, Zahlungsempfänger fehlt, kein offener oder laufender `KI_VORSCHLAG`-Auftrag.
- Vor dem Lesen: Der Schlüssel muss zum Dokument passen, die SHA-256 der geladenen Datei muss stimmen.
- Beim Speichern: Schlüssel, Version, SHA-256 und fehlender Empfänger werden erneut geprüft; ein inzwischen geändertes
  Dokument bleibt unverändert. Bestehende Schlüssel in `qr_daten` bleiben erhalten.

## Ausgabe und Exit-Codes
Die Ausgabe enthält nur Zähler, keine QR-Werte und keine Dokument-IDs:
```
QR-Empfänger: <n> Dokumente geprüft, <m> ergänzt, <k> nicht lesbar.
```
- `geprüft`: Kandidaten, deren PDF/A gelesen wurde. Ohne gültigen QR-Code mit Empfänger wird nichts ergänzt; solche
  Dokumente werden bei einem späteren Lauf erneut geprüft.
- `nicht lesbar`: Schlüssel oder Prüfsumme weichen ab, die PDF/A fehlt im Objektspeicher oder lässt sich nicht
  darstellen. Das Dokument wird übersprungen, der Lauf geht weiter.

| Exit | Bedeutung |
| --- | --- |
| 0 | Lauf vollständig, kein Dokument nicht lesbar |
| 1 | Lauf vollständig, mindestens ein Dokument nicht lesbar: Ursache je Dokument separat klären (Prüflauf) |
| 2 | Aufruf ungültig |
| 3 | technischer Fehler (Arbeitsverzeichnis, Objektspeicher gestört, Unterbruch); Lauf später wiederholen |

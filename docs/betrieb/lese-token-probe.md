# Live-Probe mit dem Lese-Token (Spec 15, Aufgabe 51.3)

Die automatisierten Nachweise zu 51.3 laufen in der CI (`features/sicherheit/lesezugriff/`, Tag `@spec-15`). Dieser
Teil ergänzt sie am echten Zugangsweg: Fabian führt ihn auf seinem Mac mit seinem Lese-Token aus. Das Werkzeug ist
`tools/lese_token_probe.py`; Konfiguration und Token-Ablage wie bei `tools/archiv_lesen.py` (`tools/README.md`,
«Lesezugriff vom Mac» und «Vorbereitete Lese-Token-Probe»).

## Voraussetzungen
- Lese-Token im Schlüsselbund (`security add-generic-password … -w` ohne Wert, siehe `tools/README.md`). Das Token
  gehört in keine Datei, keinen Chat und keine Befehlszeile.
- Zwei Konfigurationsdateien ausserhalb des Repositorys, je mit `url` ohne Pfad:
  - Tailnet-Weg mit `konto` (Mandant), z. B. die bestehende `~/.config/urinet-archiv/lesen.json`;
  - öffentlicher Weg, eine zweite Datei nur mit `url`.
  Die beiden Ursprünge müssen verschieden sein. Adressen stehen in der Betriebsdokumentation, nicht hier.
- Die ID eines vorhandenen synthetischen Dokuments, das das Token sehen darf; die Probe liest nur den Status, nicht den
  Inhalt. Der Abruf steht als `ANZEIGEN` im Protokoll.
- Tailscale verbunden; vorab die lokalen Tests: `python3 -m unittest tools/tests/test_lese_token_probe.py`.

## Ablauf
```sh
python3 tools/lese_token_probe.py --konfiguration ~/.config/urinet-archiv/lesen.json \
  --oeffentlich-konfiguration <oeffentlich.json> --dokument-id <uuid>
```
Erwartet ist für jeden ausgeführten Prüffall `OK` und Exit-Code 0. Ohne `--spitze` meldet das Werkzeug zusätzlich
`NICHT AUSGEFÜHRT: Anfragegrenze (optional).` Bei Fehlern endet es mit Exit-Code 1, bei ungültigen
Kommandoargumenten mit 2 und bei Abbruch mit 130.

| Probe | erwartet | belegt |
| --- | --- | --- |
| Dokumentarten, Suche, Metadaten über Tailnet | 200 | Token gilt am Tailnet-Weg |
| Öffentlicher Weg mit und ohne Merkmal | 401 | Merkmal von aussen wirkungslos (mit ungültigem Token) |
| Chat, Wissen | 403 | nur die Lese-Endpunkte |
| POST, PUT, DELETE an Dokumentarten | 403 oder 405 | nur `GET` |
| Pfad ausserhalb der API | 404 | Tailnet-Router nur `/api/` |

Optional, einzeln nacheinander:
- `--oeffentlich-mit-echtem-token`: die öffentliche Probe mit Merkmal nimmt das echte Token (Warnung vorab).
  Erwartet 401; damit ist belegt, dass ein gültiges Token von aussen auch mit gefälschtem Merkmal nichts erhält.
- `--spitze 100` (konfigurierte Anfragespitze der Lese-Tokens, Standard 100): erwartet `OK: Anfragegrenze` mit
  HTTP 429, der Zahl der bis dahin angenommenen Anfragen und `Retry-After`, falls vorhanden. Die Probe sendet bis zur ersten 429
  höchstens das Fünffache der Spitze und höchstens acht Anfragen gleichzeitig; bereits laufende Anfragen werden
  abgewartet. Ohne 429 oder bei einer anderen Antwort als 200 oder 429 meldet sie einen Fehler. Sie unterscheidet
  nicht, ob die App oder die Drossel des Reverse-Proxys begrenzt hat. Die Grenzprobe läuft nur, wenn die übrigen
  Prüffälle erfolgreich waren. Danach einige Sekunden warten, bis sich die
  Grenze wieder füllt.

## Nachkontrolle in der App
Im Zugriffsprotokoll des Mandanten, gefiltert nach `token:<id>`:
- je ein `SUCHEN` (mit Trefferzahl, ohne Suchbegriff) und ein `ANZEIGEN` für das Dokument;
- `VERWEIGERT` für abgewiesene Proben, die einen Endpunkt treffen; die 404-Probe ausserhalb der API und
  Antworten 405 schreiben keinen Eintrag;
- mit `--oeffentlich-mit-echtem-token` zusätzlich ein `VERWEIGERT` (Grund `ZUGANGSWEG`) für die öffentliche Probe.

Danach mit `archiv_lesen.py` einmal `holen` ausführen und `HERUNTERLADEN` im Protokoll prüfen.

## Rückmeldung
Nur die Zeilen `OK`/`FEHLER`, den Exit-Code und die gesehenen Protokollaktionen melden, ohne Adressen, Token-ID oder
Token. Ein `FEHLER` geht als Befund an 51.4 (B16).

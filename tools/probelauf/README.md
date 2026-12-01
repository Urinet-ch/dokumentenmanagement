# Synthetischer Stapel-Probelauf (Spec 09, Aufgabe 29.10)

Erzeugt einen druckfertigen 20-Blatt-Probestapel und eine separate synthetische
100-Seiten-Datei für die Speichermessung nach Requirement 2.9. Die PDFs enthalten
ausschliesslich erfundene Angaben und tragen auf Belegen und Trennblättern gut
sichtbar «MUSTER». Die Ausgabe bleibt ausserhalb des Repositorys und der
Golden-Wurzel; vorhandene fremde Dateien werden nicht ersetzt.

## Einrichten und Erzeugen

```sh
python3 -m venv ~/urinet-archiv-probelauf-venv
~/urinet-archiv-probelauf-venv/bin/pip install -r tools/probelauf/requirements.txt
~/urinet-archiv-probelauf-venv/bin/python -m tools.probelauf.generator --out ~/urinet-archiv-probelauf
```

Der Ordner enthält `probestapel.pdf`, `speicherprobe-100-seiten.pdf` und
`erwartung.json`. Den Probestapel mit 20 Blatt im Profil «Archiv Stapel» und
Duplex-Scan einlesen. Die 5 Trennblätter umfassen genau zwei mit Art
`QUITTUNG`; das beidseitige Ordner-Deckblatt trägt den Titel «Musterordner 2026».
Die Erwartung enthält 7 Dokumente: aufeinanderfolgende Inhaltsseiten gehören
bis zum nächsten Trennblatt zum selben Dokument; Leerseiten trennen nicht.
Leere Rückseiten sowie die Pflichtseite 8 als knapp leere Seite sind im
Erwartungsdatensatz aufgeführt. Die fachliche Dublettengruppe D02/D04 bleibt
ein Beispiel aus zwei getrennten Dokumenten; Generator und Vergleichswerkzeug
verwerfen sie nicht.

Die Trennblatt- und Deckblattseiten im PDF sind in Python nachgebildet; sie sind
nicht die Originale aus der Web-App. Für die Abnahme die Originalblätter aus
`/trennblaetter` auf farbigem Papier verwenden: Beim Zusammenstellen des
Probestapels die nachgebildeten Blattpaare an den in `erwartung.json`
aufgeführten Positionen durch die jeweiligen Originalblätter ersetzen. Die
Web-App muss im Testmandanten die aktive Dokumentart `QUITTUNG` haben. Der
Generator selbst sendet keine Anfragen an das Archiv, andere Netzwerke oder
KI-Dienste.

## Stapelprotokoll vergleichen

Der Vergleicher liest das JSON des Web-App-`StapelProtokoll` (wie in #833) und
das frühere Vorbereitungsformat der Fixture. Im API-Format stehen `meldungen`
auf der obersten Ebene, `dokumente` enthält `id`, `von` und `bis`, und
`seiten` enthält `nummer`, `typ`, `knappLeer`, `dokumentId` sowie
`seiteImDokument`. Beispiel:

```json
{
  "stapel": {
    "profil": "STAPEL",
    "status": "GETRENNT",
    "seiten": 40,
    "inhalt": 14,
    "trenn": 10,
    "ordner": 2,
    "leer": 14,
    "dokumente": 7,
    "bilanzOk": true
  },
  "seiten": [
    {"nummer": 1, "typ": "INHALT", "knappLeer": false, "dokumentId": "<id>", "seiteImDokument": 1},
    {"nummer": 8, "typ": "LEER", "knappLeer": true, "dokumentId": null, "seiteImDokument": null}
  ],
  "dokumente": [
    {"id": "<id>", "von": 1, "bis": 3}
  ],
  "meldungen": [{"code": "SEITE_KNAPP_LEER", "seite": 8}]
}
```

Der Vergleicher ignoriert IDs und prüft Profil, Status, Bilanz, Seitentypen,
knapp-leer-Markierungen, Seitenzuordnungen und Seitenbereiche. Das API-DTO
liefert keine Art- und Ordnerhinweise; deren erwartete Werte und
`ohneTrennblatt` werden zusätzlich vom Backend-JUnit-Test direkt gegen
`StapelTrenner` geprüft. Das frühere Fixture-Format mit `stapel.meldungen` und
`dokumente[].seiten/hinweis` wird weiterhin eingelesen.

Für diese Vorbereitung gilt `uebernommen = inhalt`; `verworfen` umfasst
Trennblatt-, Ordner- und Leerseiten. `knappLeer` ist eine Teilmenge der Leerseiten. Seite 8 muss knapp leer gemeldet
werden; zusätzliche knapp-leere Seiten sind zulässig, wenn sie zu den
erwarteten Leerseiten gehören. Der Vergleicher meldet solche Seiten als
Bemerkung. Den Vergleich vor einer Entscheidung im Eingangskorb durchführen:
danach ist der Stapelstatus nicht mehr `GETRENNT`.

```sh
~/urinet-archiv-probelauf-venv/bin/python -m tools.probelauf.vergleichen \
  ~/urinet-archiv-probelauf/erwartung.json \
  stapelprotokoll.json
```

Das Protokoll gibt es nicht als Export-Knopf. Es wird vor einer Entscheidung im
Eingangskorb mit `GET <API-BASIS-URL>/api/v1/stapel/<STAPEL-ID>` abgerufen und
als `stapelprotokoll.json` gespeichert. Das API-Token steht als einzelner Wert
in einer Datei mit Rechten 600 unter
`~/.config/urinet-archiv/token`; `ARCHIV_TOKEN_DATEI` darf nur den Pfad zur
Datei enthalten. Der folgende Aufruf liest das Token direkt aus dieser Datei
und überträgt die Antwort ohne Ausgabe des Tokens:

```sh
python3 - <<'PY'
import os
from pathlib import Path
from urllib.request import Request, urlopen

token_datei = Path(os.environ.get(
    "ARCHIV_TOKEN_DATEI", Path.home() / ".config/urinet-archiv/token"
))
request = Request(
    "<API-BASIS-URL>/api/v1/stapel/<STAPEL-ID>",
    headers={"Authorization": f"Bearer {token_datei.read_text(encoding='utf-8').strip()}"},
)
with urlopen(request) as antwort:
    Path("stapelprotokoll.json").write_bytes(antwort.read())
PY
```

Exit-Code 0 bedeutet «Gate Probelauf erfüllt», 1 bedeutet Abweichungen oder ein
unvollständiges Protokoll; 2 weist auf eine unlesbare Eingabe/Erwartungsdatei
hin. Die in `dublettengruppe` bezeichneten Beispielbelege sind getrennte
Dokumente. Ihre fachliche Dublettenentscheidung bleibt ein manueller Schritt
im Eingangskorb und ist nicht Teil dieses Stapelprotokoll-Gates.

## Tests

```sh
~/urinet-archiv-probelauf-venv/bin/python -m pytest -q tools/probelauf/tests
```

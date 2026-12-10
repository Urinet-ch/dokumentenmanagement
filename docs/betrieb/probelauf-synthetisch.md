# Synthetischer Probelauf: Anleitung

Diese Anleitung führt durch Aufgabe 29.10 (Spec 09, Requirements 2.9 und 16.1)
und die Messung der Scanzeit aus 28.6. Es werden ausschliesslich synthetische
Testseiten in einem Testmandanten verwendet. Keine echten Belege, Personen-
oder Betriebsdaten in den Probelauf, lokale Dateien oder den Abnahmebericht
übernehmen. Den Probelauf nie in der Produktion ausführen.

## 1. Generator und Vergleich lokal prüfen

Die Werkzeuge arbeiten lokal und senden keine Anfragen an das Archiv oder an
KI-Dienste. Die Tests verwenden synthetische Stapelprotokolle als Stubs.
Ausgaben bleiben ausserhalb des Repositorys und der Golden-Wurzel.

Im Repository-Hauptverzeichnis:

```sh
python3 -m venv ~/urinet-archiv-probelauf-venv
~/urinet-archiv-probelauf-venv/bin/pip install -r tools/probelauf/requirements.txt
~/urinet-archiv-probelauf-venv/bin/python -m pytest -q tools/probelauf/tests
~/urinet-archiv-probelauf-venv/bin/python -m tools.probelauf.generator --out ~/urinet-archiv-probelauf
```

Der Generator bricht ab, wenn der Ausgabeordner nicht leer und nicht bereits
durch den Generator markiert ist. In diesem Fall einen neuen, leeren Ordner
ausserhalb des Repositorys und der Golden-Wurzel wählen; keine fremden Dateien
verschieben oder überschreiben. Die Ausgabe enthält `probestapel.pdf`,
`speicherprobe-100-seiten.pdf` und `erwartung.json`.

## 2. Scannerprofile und Trennblätter vorbereiten

Am Scanner die drei Profile gemäss Aufgabe 28.6 einrichten. Adressen,
Gerätekennungen und Zugangsdaten bleiben in der Geräte- bzw. Betriebs-
konfiguration und gehören nicht in dieses Repo oder den Abnahmebericht.

| Profil | Zielordner | Einstellungen |
| --- | --- | --- |
| «Archiv Stapel» | `/stapel` | Duplex, lange Kante, Farbe, 300 dpi, mehrseitiges PDF |
| «Archiv Einzeln» | `/einzeln` | Einzeldokument |
| «Archiv Glas» | `/glas` | Vorlagenglas, einseitig |

Beim Gerät ausserdem «Hintergrundfarbe entfernen» ausschalten und den
Dateinamen so einstellen, dass er keinen Dokumentinhalt enthält. Für alle
Profile den eingerichteten SFTP-Zielweg verwenden. Die Weboberfläche des
Scanners und ihre Zugangsdaten nicht in Befehle, Logs oder Bericht kopieren.

Im Testmandanten muss die Dokumentart `QUITTUNG` aktiv sein. Über die
Trennblatt-Seite der Web-App die Trennblätter ohne Art, mit Art `QUITTUNG`
und das Ordner-Deckblatt erzeugen. Auf farbigem Papier beidseitig drucken;
die App-PDFs sind die Originale für den Lauf, nicht die im Teststapel
nachgebildeten QR-Seiten.

## 3. Druckstapel zusammenstellen und Profile prüfen

1. `probestapel.pdf` auf A4 und beidseitig drucken. Das sind 20 physische
   Blätter bzw. 40 Seiten. Keine Skalierung verwenden.
2. Die im `erwartung.json` markierten nachgebildeten Blattpaare durch die
   passenden Original-Trennblätter bzw. das Ordner-Deckblatt ersetzen. Die
   Seiten sind fortlaufend nummeriert: je zwei Seiten eines Paars gehören zu
   einem physischen Blatt. Es gibt fünf Trennblätter (zwei mit Art) und ein
   Ordner-Deckblatt. Die Originale beidseitig und auf farbigem Papier
   verwenden.
3. Mit einer einzelnen gedruckten Musterseite die Profile «Archiv Einzeln»
   und «Archiv Glas» separat prüfen. Diese Profile dürfen den 20-Blatt-
   Probestapel nicht verarbeiten: Der Abnahmelauf verwendet ausschliesslich
   «Archiv Stapel» mit Trennung. Profileinzeltests ebenfalls nur im
   synthetischen Testmandanten durchführen. Das Archiv verarbeitet Dateien
   aus «Archiv Einzeln» und «Archiv Glas» ohne Trennung als je ein Dokument
   und entfernt Leerseiten.
4. Den zusammengestellten 20-Blatt-Stapel im Profil «Archiv Stapel» scannen.
   Keine Zusatzseiten einlegen. Die Seite 8 ist absichtlich knapp leer und
   muss als solche erkannt werden.

## 4. Stapelprotokoll sichern und vergleichen

Das Protokoll vor jeder Entscheidung im Eingangskorb abrufen, solange der
Stapel den Status `GETRENNT` hat. Einen Export-Knopf gibt es nicht. Token aus
der lokalen Datei lesen lassen; nie als Kommandozeilenargument oder
Umgebungsvariable einsetzen. Falls nötig, die Dateirechte auf dem Mac setzen:

```sh
chmod 600 ~/.config/urinet-archiv/token
```

Im Repository-Hauptverzeichnis den folgenden Python-Aufruf ausführen. Die
beiden Platzhalter im Skript durch die Werte der Testumgebung ersetzen. Das
Skript schreibt das Protokoll nur in den lokalen Ausgabeordner und gibt das
Token nicht aus:

```sh
python3 - <<'PY'
from pathlib import Path
from urllib.request import Request

from tools.archiv_client import _OEFFNER, _adresse, token_lesen

api_basis_url = "<API-BASIS-URL>"
stapel_id = "<STAPEL-ID>"
ziel = Path.home() / "urinet-archiv-probelauf" / "stapelprotokoll.json"
request = Request(
    _adresse(api_basis_url) + f"/api/v1/stapel/{stapel_id}",
    headers={"Authorization": f"Bearer {token_lesen()}"},
)
with _OEFFNER.open(request, timeout=120) as antwort:
    ziel.write_bytes(antwort.read())
print(f"Stapelprotokoll gespeichert: {ziel}")
PY
```

Das Vergleichswerkzeug gegen die vom Generator erzeugte Erwartung ausführen:

```sh
~/urinet-archiv-probelauf-venv/bin/python -m tools.probelauf.vergleichen \
  ~/urinet-archiv-probelauf/erwartung.json \
  ~/urinet-archiv-probelauf/stapelprotokoll.json
```

Exit-Code `0` bedeutet, dass das Protokoll das Gate erfüllt; `1` meldet
Abweichungen oder ein unvollständiges Protokoll; `2` bedeutet, dass eine
Eingabe nicht gelesen oder geprüft werden konnte. Bei einem Fehler nichts
bestätigen oder verwerfen: Abweichung im Testmandanten untersuchen und den
Lauf mit einem frischen synthetischen Teststapel wiederholen.

Das API-Protokoll enthält keine Art- und Ordnerhinweise. Im Eingangskorb alle
sieben erzeugten Dokumente öffnen und Art-Vorschlag sowie Ordner-Hinweis mit
`erwartung.json` vergleichen. Erwartete Dokumentseiten und Bereiche stehen
dort ebenfalls. Die Dublettengruppe ist nur ein Testbeispiel; das Werkzeug
verwirft keine Dokumente und trifft keine Dublettenentscheidung.

## 5. Speichermessung mit 100 Seiten

Die Datei `speicherprobe-100-seiten.pdf` im synthetischen Testmandanten
seitenweise analysieren lassen. Maximalen Speicherverbrauch mit dem für die
Testumgebung verfügbaren Messwerkzeug aufnehmen und gegen das für die API
geltende Budget prüfen. Im Bericht nur Messwert sowie Messwerkzeug und Ort
generisch angeben; keine Hostnamen, Adressen, Container- oder
Mandantenkennungen eintragen.

## 6. Scanzeit für 50 Blatt messen

`speicherprobe-100-seiten.pdf` enthält 100 synthetische Seiten. Diese Datei
beidseitig und ohne Skalierung drucken; das ergibt 50 physische Blätter. Ohne
Trennblätter im Profil «Archiv Stapel» scannen. Dies ist ein eigener Messlauf,
nicht der 20-Blatt-Abnahmestapel.

Die Zeitmessung beim Start des Scanauftrags beginnen und stoppen, sobald der
Scanner den Auftrag abgeschlossen und die Datei vollständig übertragen hat.
Messung und Gerät nicht mit echten Dokumenten testen. Ergebnis in Minuten und
Sekunden in der Abnahmetabelle notieren; keine Hochrechnung anstelle der
Messung verwenden.

## 7. Abnahmebericht ausfüllen

`docs/abnahme/09-probelauf.md` ist die leere Ergebnistabelle. Nur synthetische
Prüfergebnisse, Messwerte und generische Messorte eintragen. Das Gate
«Probelauf» ist erfüllt, wenn alle erwarteten Dokumente und Seitenbereiche,
die Sichtprüfung, die Seitenbilanz und die Pflicht-Erkennung der knapp leeren
Seite 8 stimmen. Abweichungen offen dokumentieren; ein nicht bestandenes
Gate nicht als erfüllt markieren.

Den Bericht nicht um echte Belegwerte, Betriebsadressen, Schlüssel,
Token, Hostnamen oder andere Zugangsdaten ergänzen. Die Scanzeit für 50 Blatt
separat als Messwert festhalten; sie ersetzt weder die 20-Blatt-Abnahme noch
die 100-Seiten-Speichermessung.

# golden-lauf – Prototyp-Pipeline auf dem Golden-Datensatz (Aufgabe 0.5)

Kommandozeilen-App (Java 25, Quarkus 3.40.1, `quarkus-langchain4j-openai`). Je Beleg: Datei → OCRmyPDF im lokalen
Docker-Image → `pdftotext` → `pdftoppm -r 300` → Swiss QR Code (ZXing) → genau ein KI-Aufruf bei Infomaniak
(`json_schema` strict) → Nachbearbeitung → Vergleich nach Req 0.7. Ist das Original ein Bild (JPEG, PNG, HEIC/HEIF, TIFF;
Typ am Dateiinhalt erkannt, nie an Endung oder `kategorie`), erhält das Modell statt des OCR-Texts die von OCRmyPDF
gerenderten Seiten (Req 7.1, Bildweg `fotos`); die OCR läuft trotzdem für Volltext und QR-Code. Kennzahlen:
[docs/spikes/golden-ergebnis.md](../../docs/spikes/golden-ergebnis.md).

## Voraussetzungen

- Docker. OCR-Image einmal bauen (OCRmyPDF 17.13.0 + Italienisch + poppler-utils, Container ohne Netzwerk):
  ```sh
  docker build -t golden-ocr:17.13.0 spikes/golden-lauf/ocr
  ```
  `pdftotext` und `pdftoppm` laufen im Container, `brew install poppler` ist nicht nötig. HEIC wandelt macOS mit
  `sips -s format jpeg` vor der OCR. Gepinnt ist nur der Basis-Tag `jbarlow83/ocrmypdf:v17.13.0`; die apt-Pakete
  (`tesseract-ocr-ita`, `poppler-utils`) sind nicht versioniert und entsprechen dem Stand beim Bauen. Der Container
  läuft wie das Basis-Image als Benutzer `app` (uid 1000).
- Token als Datei (Regel 7), nie als Umgebungsvariable: `-Darchiv.ki.token-datei=$HOME/.config/urinet-archiv/infomaniak_ai_token`.
- `ARCHIV_GOLDEN_DIR` (Standard `~/urinet-archiv-golden`) mit `synthetisch/erwartet.json` (ab golden_synth mit Kopfeintrag
  `mandant`), optional `erwartet.json` und `mandant-kennungen.json` für die echten Belege. Docker muss diesen Ordner
  einbinden dürfen (Docker Desktop: Ordner unter dem Home-Verzeichnis).
- Start im Repository (die App liest die Dokumentarten aus `.kiro/specs/01-archiv-kern/design.md`).

## Aufruf

```sh
cd spikes/golden-lauf
mvn package
java -Darchiv.ki.token-datei=$HOME/.config/urinet-archiv/infomaniak_ai_token -jar target/quarkus-app/quarkus-run.jar [Schalter]
```

| Schalter | Belege | Zweck |
| --- | --- | --- |
| (keiner) | 30 synthetische, `teil = abstimmen` | Prompt und Schwelle abstimmen (Req 0.8) |
| `--gate` | 20 synthetische, `teil = zurueckgehalten` | Gate-Lauf; **startet nur Fabian**, nie zum Abstimmen |
| `--realitaet` | echte Belege mit `bestaetigt: true` ohne Prüfmarke | Realitätsprüfung (Req 0.10), zählt nie für das Gate; Bild-Originale gehen als gerenderte Seiten an Infomaniak AI |
| `--k1` | wie ohne Schalter | Variante K1: jeder Beleg als Seitenbild (Bildweg `alle`, nur Abstimmungsteil) |
| `--limit N` | erste N | Probelauf |

Vor dem ersten Beleg bricht die App ab, wenn `archiv.ki.basis-url` (verwendet vom Client `KiModell`) oder
`quarkus.langchain4j.openai.base-url` nicht per `https` exakt auf `api.infomaniak.com` zeigt (Req 16.22). Kein Profil
`lokal`, kein LM Studio (ADR-012). Je Aufruf geht genau ein Request raus: `KiModell` setzt `maxRetries(0)`, weil
`quarkus.langchain4j.openai.max-retries` den Wert 0 ablehnt und 1 eine Wiederholung bedeutet. Eine Nachfrage (Req 7.3)
gibt es nur bei Parse- oder Schemafehlern; Timeouts und HTTP-Fehler zählen als Fehlschlag mit Grund.

## Prompt-Hash

Die Konsole zeigt `Prompt v8-<12 Hex>`. Der Digest deckt den fertig gerenderten System-Prompt (Rolle, Arten-Liste,
Feldregeln, Reihenfolge, Mandantenname und Markierungen aus `golden.eigene-arten`), die Benutzer-, Nachfrage- und
K1-Vorlage, das erzeugte JSON-Schema, die Reihenfolge von `ArtCode` und den Bildweg (`fotos`, bei `--k1` `alle`) ab.
Der System-Prompt wird gerendert und fertig an das Modell übergeben; QR-Zeile und OCR-Text werden wie im Backend als
JSON-Zeichenketten eingesetzt. Korrekturbeispiele sind ausgeschaltet. Abstimmen und `--gate` nutzen denselben
synthetischen Mandanten und haben denselben Hash.
Bei `--realitaet` ist er gleich, solange `golden.mandant-name` für beide Teile gilt. Nicht abgedeckt sind QR-Format,
Kürzung (`MAX_ZEICHEN`), Bildaufbereitung (`Seitenbild`) und Modell/Parameter; massgeblich sind deshalb auch der Commit
(Gate-Lauf Schritt 1) und das Modell in `kennzahlen.md`.

## Nachbearbeitung

- Ein Swiss QR Code mit IBAN ausserhalb `mandant.kennungen` schliesst den Mandanten als Aussteller aus.
- Sonst ist der Mandant Aussteller, wenn der QR-Zahlungsempfänger seine IBAN trägt oder seine IBAN/UID im Kopf- oder
  Fussbereich einer Seite steht: die ersten und letzten `KOPF_FUSS_ZEILEN = 10` nicht leeren Zeilen (Seiten durch
  Seitenvorschub getrennt). Begründung für 10: Briefkopf mit Firma, Adresse, Telefon, E-Mail, UID/MWST und die
  Fusszeile mit Bankverbindung passen in je 10 Zeilen; Anrede, Positionen und Zahlungshinweise (z. B. «Gutschrift auf
  Ihr Konto …») liegen bei einseitigen Briefen meist dazwischen. Bei sehr kurzen Seiten (bis 20 Zeilen) gilt die
  ganze Seite.
- Eigene Art ohne Kennung des Mandanten: Sicherheit der Art 0; bei fremdem QR-Zahlungsempfänger werden
  `AUSGANGSRECHNUNG` und `OFFERTE` zu `LIEFERANTENBELEG` (Sicherheit 0.5, Standard-Vertraulichkeit), `LOHNABRECHNUNG`
  nie. `mandant.kennungen.ibans` muss auch die QR-IBANs des Mandanten enthalten.
- R3: Belegdatum strikt nach `golden.eingangsdatum` (Standard `2026-11-10`) → Datum-Sicherheit 0; der gleiche Tag nicht.
- E1: Betrag 0 des Modells ohne QR-Betrag → leer (ein QR-Betrag, auch 0.00, bleibt).
- E2: rohe und nachbearbeitete Art `LIEFERANTENBELEG`, kein Swiss QR Code, keine `partnerIban`, keine Fälligkeit und
  Art nicht vom Belegnummer-Muster gesetzt → `QUITTUNG` mit Art-Sicherheit 0.5.
- R3, E1 und E2 sind Prototyp-Regeln (Fabian, 09.11.2026), auf dem Abstimmungsteil gefunden und gemessen.
- E3 leert Belegnummern nur aus Nullen; A1 begrenzt die Sicherheit einer Nummer ohne passendes Muster des
  ausstellenden Mandanten auf 0.7. Die Vertraulichkeit stammt aus dem Standard der endgültigen Art.
- Ungültige QR-Beträge bleiben leer und unsicher; Modellbeträge ausserhalb `NUMERIC(12,2)` ebenso.

## Laufidentität

Konsole, `kennzahlen.md` und `ergebnisse.json` nennen Prompt-Hash, Modell (`archiv.ki.chat-modell`), Fassung der
Nachbearbeitung (`Nachbearbeitung.FASSUNG`, bei jeder Regeländerung hochgezählt) und `golden.eingangsdatum`.

### Ursprünglicher Gate-Lauf mit Prompt v5 (nur Fabian)

1. Commit = Merge-Commit von PR #21 (Gate-Vorbereitung), ohne spätere Änderungen im Spike; `cd spikes/golden-lauf && mvn package`.
   Kein Gate-Lauf vor dem Merge von PR #21.
2. Schwelle 0.8 (entschieden von Fabian am 09.11.2026; gemma-4-31B-it, kleinste Schwelle 0.00 in vier Läufen).
3. `java -Darchiv.ki.token-datei=$HOME/.config/urinet-archiv/infomaniak_ai_token -jar target/quarkus-app/quarkus-run.jar --gate`.
   Modell, Preise, Schwelle, Eingangsdatum und Bildweg für Fotos sind Standard. Zusatzparameter machen den Lauf ungültig.
4. Konsolenzeile mit den eingefrorenen Werten vergleichen: Prompt `v5-fb5c021d33fc`, Modell `google/gemma-4-31B-it`,
   Nachbearbeitung `nb-2026-11-09`, Eingangsdatum `2026-11-10`; Schwelle 0.8 in `kennzahlen.md`. Weicht einer ab, gilt
   der Lauf nicht.
   Der Hash deckt Vorlagen, Schema, ArtCodes und Bildweg ab, nicht QR-Format, Kürzung, Bildaufbereitung und
   Modell/Parameter; massgeblich ist deshalb auch der Commit nach Schritt 1.
5. Kennzahlen des Prüfteils in golden-ergebnis.md eintragen. Bestanden bei mindestens 18/20 Belegen mit Art, Datum,
   Partner, Betrag richtig und erfüllter Req 0.9 (Req 0.3); «keine ≤ 1.0» im Prüfteil heisst nicht bestanden.

### Lauf nach Aufgabe 3.8 (Golden-Generator nach F4/F6, vorgeschlagen 12.11.2026)
Erwartungen nach F4/F6 (PR #82): Prämienrechnungen und Mahnungen mit Gebühr = `LIEFERANTENBELEG`. Der Prompt v5 legte
in der Art-Regel noch «Prämienrechnungen und Mahnungen von Versicherungen VERSICHERUNG» fest; Prompt v6 setzt F4/F6 und
P40-2 um, die Prototyp-Regel E3 leert eine Belegnummer nur aus Nullen. Abgestimmt nur auf dem Abstimmungsteil.
1. Commit = Merge-Commit von PR #90, ohne spätere Änderungen im Spike; `cd spikes/golden-lauf && mvn package`.
2. Golden-Daten vorher mit dem Generator ab PR #82 neu erzeugen (`tools/golden_synth/README.md`, Seed 20261108).
3. Aufruf wie oben mit `--gate`. Eingefroren: Prompt `v6-7a39224f2f5e`, Modell `google/gemma-4-31B-it`, Nachbearbeitung
   `nb-2026-11-12`, Eingangsdatum `2026-11-10`, Schwelle 0.8. Weicht einer ab, gilt der Lauf nicht.
4. Bestanden wie oben (≥ 18/20, Req 0.9). Kennzahlen in `docs/spikes/golden-ergebnis.md`, «Lauf nach Aufgabe 3.8».

### Lauf mit Prompt v7

Der v7-Gate-Lauf und sein Ergebnis stehen in
[`docs/spikes/golden-ergebnis.md`](../../docs/spikes/golden-ergebnis.md). Seine Laufvorgabe war:

Eingefroren: Prompt `v7-34d1317f6ec5`, Modell `google/gemma-4-31B-it`, Nachbearbeitung `nb-2026-11-12`,
Eingangsdatum `2026-11-10`, Schwelle `0.8`, Bildweg `fotos`. Weicht einer dieser Werte ab, gilt der Lauf nicht.
Die Werte sind nur die Laufvorgabe und kein Ergebnisnachweis.

Als Vergleichsbasis für v8 dient der v6-Gate-Lauf vom 12.11.2026 in
[`docs/spikes/golden-ergebnis.md`](../../docs/spikes/golden-ergebnis.md): 19/20 Belege mit Art, Datum, Partner und Betrag
richtig, 95/100 Felder richtig, 0 falsche Felder ab Schwelle 0.8, ein Fehlschlag ohne Modellantwort, mittlere KI-Zeit
12.4 s je Beleg und Kosten von ca. CHF 0.007.

### Lauf mit Prompt v8

Fabian hat am 16.12.2026 eine neue Abnahme entschieden. **v8 ist noch nicht abgenommen**; der Gate-Lauf vom
16.12.2026 erfüllt die Kriterien ([`golden-ergebnis.md`](../../docs/spikes/golden-ergebnis.md)). Den Prüfteil nie zum
Abstimmen ansehen; den Gate-Lauf startet nur Fabian. Der bisherige Datensatz bleibt unverändert. Ein anderer Seed
allein ändert nur Datum und Nummern. Darum erzeugt Schritt 2 mit dem Schalter `--varianten`: Partner, Beträge,
Positionen, Adressen, Formulierungen und Layout wechseln je Seed. Der Test `tools/golden_synth/tests/test_varianten.py`
misst am Vergleich der Seeds 1 und 2, dass sich mindestens 90 % der Belege in Partner und Betrag unterscheiden; Art-
Verteilung, Randfälle und die Teilung 30/20 bleiben wie im Standardlauf. Der Prüfteil ist damit bei Partnern und
Beträgen neu und nicht mehr derselbe wie bei v6 und v7.

1. Im Repository auf dem für den Lauf freigegebenen, unveränderten Merge-Commit bauen und Generator einrichten:

   ```sh
   docker build -t golden-ocr:17.13.0 spikes/golden-lauf/ocr
   python3 -m venv tools/golden_synth/.venv
   tools/golden_synth/.venv/bin/pip install -r tools/golden_synth/requirements.txt
   cd spikes/golden-lauf
   mvn verify -Dquarkus.quinoa=false
   cd ../..
   ```

2. Neues Verzeichnis wählen, das noch nicht existiert. Bisherige Daten bleiben unberührt:

   ```sh
   export ARCHIV_GOLDEN_DIR="$HOME/urinet-archiv-golden-v8-20261216"
   if test -e "$ARCHIV_GOLDEN_DIR"; then
     echo "Verzeichnis existiert bereits; Lauf abbrechen."
   else
     tools/golden_synth/.venv/bin/python -m tools.golden_synth --seed 20261216 --varianten --out "$ARCHIV_GOLDEN_DIR/synthetisch"
   fi
   ```

3. Datensatz maschinell prüfen, ohne Belege oder Erwartungen des Prüfteils auszugeben:

   ```sh
   tools/golden_synth/.venv/bin/python - <<'PY'
   import json
   import os
   from collections import Counter
   from pathlib import Path
   import jsonschema

   basis = Path(os.environ["ARCHIV_GOLDEN_DIR"]) / "synthetisch"
   daten = json.loads((basis / "erwartet.json").read_text())
   schema = json.loads(Path("tools/golden_synth/erwartet.schema.json").read_text())
   jsonschema.validate(daten, schema)
   belege = daten["belege"]
   assert daten["seed"] == 20261216 and daten.get("varianten") is True and len(belege) == 50
   assert Counter(b["teil"] for b in belege) == {"abstimmen": 30, "zurueckgehalten": 20}
   assert len({b["datei"] for b in belege}) == 50
   assert all((basis / b["datei"]).is_file() for b in belege)
   print("Schema, Seed, Schalter, 30/20-Teilung und 50 Dateien geprüft.")
   PY
   ```

4. Nur den Abstimmungsteil laufen lassen, Ergebnisse prüfen und Prompt, Modell, Schwelle und Regeln vor dem Gate
   einfrieren. Für den hier vorbereiteten Stand sind Änderungen nicht vorgesehen:

   ```sh
   cd spikes/golden-lauf
   java -Darchiv.ki.token-datei="$HOME/.config/urinet-archiv/infomaniak_ai_token" \
     -jar target/quarkus-app/quarkus-run.jar
   ```

5. Erst nach dem Einfrieren startet Fabian den Gate-Lauf ohne Zusatzschalter:

   ```sh
   set -o pipefail
   java -Darchiv.ki.token-datei="$HOME/.config/urinet-archiv/infomaniak_ai_token" \
     -jar target/quarkus-app/quarkus-run.jar --gate | tee "$ARCHIV_GOLDEN_DIR/gate-konsole.txt"
   ```

6. Bericht anhand des ausgegebenen Pfads auswerten:

   ```sh
   GATE_BERICHT=$(sed -n 's/^Bericht: //p' "$ARCHIV_GOLDEN_DIR/gate-konsole.txt" | tail -1)
   test -n "$GATE_BERICHT" && cat "$GATE_BERICHT/kennzahlen.md"
   ```

Eingefroren: Commit des freigegebenen Stands, Prompt `v8-56069190cb30`, Modell `google/gemma-4-31B-it`,
Nachbearbeitung `nb-2026-11-12` einschliesslich A1, Eingangsdatum `2026-11-10`, Schwelle `0.8` (≥), Bildweg
`fotos`, Korrekturbeispiele aus, Seed `20261216`. Temperatur 0, `json_schema` strict; Preise CHF 0.20 / 0.40 je
Million Eingabe-/Ausgabe-Tokens. Weicht ein eingefrorener Wert ab, ist der Lauf kein gültiger Nachweis. Nach dem
Gate-Lauf dürfen Prompt, Modell, Schwelle und Regeln für denselben Prüfteil nicht mehr geändert werden (Req 0.9).

Bestanden sind **beide** Kriterien: mindestens 18/20 Belege mit Art, Datum, Partner und Betrag korrekt (Req 0.3)
und höchstens ein falsches Feld mit Sicherheit ≥ 0.8 nach Nachbearbeitung (Req 0.9). «Keine ≤ 1.0» bedeutet nicht
bestanden. Der v6-Gate-Lauf kostete ca. CHF 0.007 und benötigte im Mittel 12.4 s KI-Zeit je Beleg. Grob hochgerechnet
sind für 30 Abstimmungs- und 20 Gate-Belege zusammen ca. CHF 0.018 und rund 10 Minuten reine KI-Zeit zu erwarten;
OCR, Wartezeiten, Fehlschläge und Wiederholungen kommen hinzu.

Nach dem Lauf in `docs/spikes/golden-ergebnis.md` einen eigenen v8-Abschnitt ergänzen: Datum, Commit, Seed und
Laufidentität, Anzahl Belege und Treffer je Feld sowie insgesamt, Gate-Belege, Fehler ≥ 0.8 und kleinste Schwelle,
Fehlschläge, Tokenzahlen, Kosten, KI-/OCR-Zeiten und ausdrückliches Ergebnis zu Req 0.3 und 0.9. Bisherige Nachweise
bleiben unverändert. Erst nach bestandenem Gate in einer anschliessenden Änderung `GATE_KENNUNG` im Backend auf die
gemessene Kennung setzen; die bestehende Log-Warnung bei Abweichung bleibt als Schutz bei späteren Änderungen bestehen.

## Ausgabe

- Konsole: nur Beleg-ID (synthetisch Dateiname, echt die ersten 8 Zeichen des SHA-256 des Dateinamens), Feld, richtig/falsch.
- `$ARCHIV_GOLDEN_DIR/berichte/<JJJJ-MM-TT-HHMMSS>-<modus>[-k1][-limitN]/` (Startzeitpunkt): `ergebnisse.json`
  (Vollbericht je Beleg) und `kennzahlen.md` (nur Zahlen und IDs, für `docs/spikes/golden-ergebnis.md`). Der Ordner
  entsteht vor dem ersten KI-Aufruf; gibt es ihn schon, bricht der Lauf ab, statt einen Bericht zu überschreiben.
- OCR-Cache: `$ARCHIV_GOLDEN_DIR/.cache-golden-lauf/` (Text, Seitenbilder je Dateiinhalt). Ein Eintrag gilt erst mit der
  Datei `fertig` als vollständig; schlägt ein OCR-Schritt fehl, wird der Arbeitsordner gelöscht. Enthält Kopien der
  Belege und bleibt deshalb im Golden-Ordner; zum Löschen den Ordner entfernen.

## Tests

```sh
mvn verify                                     # Unit-Tests, ohne Netz und ohne Golden-Daten
mvn test -Dtest=GoldenDatensatzIT -Dgolden=true -Darchiv.ki.token-datei=$HOME/.config/urinet-archiv/infomaniak_ai_token
```

`GoldenDatensatzIT` läuft nur manuell (nie in der CI) auf dem Abstimmungsteil und wird ohne Token-Datei oder Golden-Daten übersprungen.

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
Leere Rückseiten sowie eine knapp leere Rückseite sind im Erwartungsdatensatz
aufgeführt. Zwei eigenständige Mehrseitenbelege teilen dieselben erfundenen
Angaben als Beispiel einer fachlichen Dublette; die Generator- und
Vergleichswerkzeuge verwerfen sie nicht.

Trennblatt-Seiten verwenden die QR-Inhalte, Duplex-Wiederholung und das
A4-Drucklayout aus dem Trennblatt-Generator (Aufgabe 27.5). Es werden keine
Anfragen an das Archiv, Netzwerke oder KI-Dienste ausgeführt.

## Stapelprotokoll vergleichen

Die Web-App auf `main` hat noch keinen Stapelprotokoll-Export. Der
Vergleicher nimmt daher ein JSON-Protokoll nach dem Modell aus
`09-produktivimport/design.md` an:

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
    "dokumente": 10,
    "bilanzOk": true,
    "meldungen": [{"code": "SEITE_KNAPP_LEER", "seite": 8}]
  },
  "dokumente": [
    {
      "seiten": [1, 3],
      "hinweis": "{\"profil\":\"STAPEL\",\"artVorbelegt\":null,\"ordner\":null,\"stapel\":\"<id>\",\"seiten\":{\"von\":1,\"bis\":3},\"ohneTrennblatt\":true}"
    }
  ]
}
```

`stapel` bildet die persistierten Bilanzfelder und Meldungen ab. Jedes Element
unter `dokumente` enthält die exakten Seitenzuordnungen aus
`stapel_seite`; `hinweis` ist das gespeicherte Dokument-Hinweis-JSON aus
`StapelDokumentErzeuger`. Der Vergleicher ignoriert IDs, erwartet aber
Profil, Status, Bilanz, alle Dokumentseiten, Art-/Ordnerhinweise und
`ohneTrennblatt` exakt.

Für diese Vorbereitung gilt `uebernommen = inhalt`; `verworfen` umfasst
Trennblatt-, Ordner- und Leerseiten. `knappLeer` ist eine Teilmenge der
Leerseiten und wird anhand der `SEITE_KNAPP_LEER`-Meldungen verglichen.

```sh
~/urinet-archiv-probelauf-venv/bin/python -m tools.probelauf.vergleichen \
  ~/urinet-archiv-probelauf/erwartung.json \
  <pfad-zum-exportierten-stapelprotokoll.json>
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

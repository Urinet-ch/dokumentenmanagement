"""Erzeugt den druckfertigen, vollstaendig synthetischen Stapel-Probelauf."""

from __future__ import annotations

import argparse
import io
import json
import os
from pathlib import Path
from urllib.parse import quote

import qrcode
from qrcode.constants import ERROR_CORRECT_M
from reportlab.lib.pagesizes import A4
from reportlab.lib.units import mm
from reportlab.lib.utils import ImageReader
from reportlab.pdfgen import canvas

REPO = Path(__file__).resolve().parents[2]
MARKER = ".urinet-probelauf"
STANDARD_AUSGABE = Path("~/urinet-archiv-probelauf")
ERWARTUNGSDATEI = Path(__file__).with_name("erwartung.json")
SCHRIFT = "Helvetica"
FETT = "Helvetica-Bold"
BREITE, HOEHE = A4
TRENN_HINWEIS = "Beidseitig auf farbiges Papier drucken. Wiederverwendbar."


def _url_kodieren(text: str) -> str:
    return quote(text, safe="*-._").replace("~", "%7E")


def _golden_wurzel() -> Path:
    return Path(os.environ.get("ARCHIV_GOLDEN_DIR", "~/urinet-archiv-golden")).expanduser().resolve()


def _pruefe_ausgabe(ziel: Path) -> None:
    if ziel == REPO or ziel.is_relative_to(REPO):
        raise ValueError(f"Ausgabe im Repository ist nicht erlaubt: {ziel}")
    golden = _golden_wurzel()
    if ziel.is_relative_to(golden) or golden.is_relative_to(ziel):
        raise ValueError(f"Ausgabe in oder ueber der Golden-Wurzel ({golden}) ist nicht erlaubt.")
    if ziel.exists() and any(ziel.iterdir()) and not (ziel / MARKER).is_file():
        raise ValueError(f"{ziel} ist nicht leer und traegt keinen Generator-Marker {MARKER}.")


def _canvas() -> tuple[canvas.Canvas, io.BytesIO]:
    ausgabe = io.BytesIO()
    pdf = canvas.Canvas(ausgabe, pagesize=A4, invariant=1, pageCompression=1)
    pdf.setCreator("tools/probelauf")
    pdf.setTitle("Synthetischer Stapel-Probelauf - MUSTER")
    return pdf, ausgabe


def _qr_png(text: str) -> io.BytesIO:
    code = qrcode.QRCode(
        version=None,
        error_correction=ERROR_CORRECT_M,
        box_size=8,
        border=4,
    )
    code.add_data(text)
    code.make(fit=True)
    bild = code.make_image(fill_color="black", back_color="white")
    puffer = io.BytesIO()
    bild.save(puffer, format="PNG")
    puffer.seek(0)
    return puffer


def _markierung(pdf: canvas.Canvas, groesse: int = 72, grau: float = 0.88) -> None:
    pdf.saveState()
    pdf.setFillGray(grau)
    pdf.setFont(FETT, groesse)
    pdf.translate(BREITE / 2, HOEHE / 2)
    pdf.rotate(35)
    pdf.drawCentredString(0, 0, "MUSTER")
    pdf.restoreState()


def _belegseite(pdf: canvas.Canvas, dokument: dict, seite_im_dokument: int) -> None:
    pdf.setFillColorRGB(0.08, 0.12, 0.2)
    pdf.setFont(FETT, 20)
    pdf.drawString(22 * mm, HOEHE - 25 * mm, "SYNTHETISCHER MUSTERBELEG")
    pdf.setFillColorRGB(0.12, 0.2, 0.34)
    pdf.setFont(FETT, 14)
    pdf.drawString(22 * mm, HOEHE - 42 * mm, dokument["gegenpartei"])
    pdf.setFillColorRGB(0, 0, 0)
    pdf.setFont(SCHRIFT, 11)
    pdf.drawString(22 * mm, HOEHE - 60 * mm, f"Belegnummer: {dokument['belegnummer']}")
    pdf.drawString(22 * mm, HOEHE - 69 * mm, "Datum: 15.11.2026 (synthetisch)")
    pdf.drawString(22 * mm, HOEHE - 78 * mm, "Beschreibung: erfundene Musterleistung")
    pdf.drawString(22 * mm, HOEHE - 95 * mm, f"Betrag: {dokument['betrag']}")
    pdf.setStrokeColorRGB(0.45, 0.5, 0.56)
    pdf.line(22 * mm, HOEHE - 103 * mm, BREITE - 22 * mm, HOEHE - 103 * mm)
    pdf.setFont(SCHRIFT, 9)
    pdf.drawString(22 * mm, 18 * mm, f"Synthetischer Probelauf | {seite_im_dokument} | MUSTER")
    _markierung(pdf)
    pdf.showPage()


def _leerseite(pdf: canvas.Canvas, knapp: bool) -> None:
    if knapp:
        pdf.setFillColorRGB(0, 0, 0)
        pdf.setFont(SCHRIFT, 5)
        pdf.drawString(22 * mm, HOEHE - 25 * mm, "MUSTER")
        pdf.rect(105 * mm, HOEHE - 110 * mm, 1, 1, stroke=0, fill=1)
    pdf.showPage()


def _trennblattseite(pdf: canvas.Canvas, art: str | None) -> None:
    code = "URINET-TRENN;v=1" if art is None else f"URINET-TRENN;v=1;art={art}"
    pdf.setFillColorRGB(0, 0, 0)
    pdf.setFont(FETT, 22)
    pdf.drawCentredString(BREITE / 2, HOEHE - 28 * mm, "TRENNBLATT")
    pdf.setFont(FETT, 36)
    pdf.drawCentredString(
        BREITE / 2, HOEHE - 51 * mm, "Ohne Art" if art is None else "Quittung / Spesen"
    )
    if art is not None:
        pdf.setFont(SCHRIFT, 14)
        pdf.drawCentredString(BREITE / 2, HOEHE - 61 * mm, f"Art {art}")
    pdf.setFont(FETT, 13)
    pdf.drawCentredString(BREITE / 2, HOEHE - 72 * mm, "MUSTER")
    qr = _qr_png(code)
    kante = 60 * mm
    pdf.drawImage(ImageReader(qr), (BREITE - kante) / 2, HOEHE / 2 - 15 * mm - kante / 2,
                  width=kante, height=kante, preserveAspectRatio=True, mask="auto")
    pdf.setFont(SCHRIFT, 9)
    pdf.drawCentredString(BREITE / 2, 20 * mm, TRENN_HINWEIS)
    pdf.showPage()


def _ordnerblattseite(pdf: canvas.Canvas, titel: str) -> None:
    text = _ordner_qr_inhalt(titel)
    pdf.setFillColorRGB(0, 0, 0)
    pdf.setFont(FETT, 22)
    pdf.drawCentredString(BREITE / 2, HOEHE - 28 * mm, "ORDNER")
    pdf.setFont(FETT, 36)
    pdf.drawCentredString(BREITE / 2, HOEHE - 51 * mm, titel)
    pdf.setFont(FETT, 13)
    pdf.drawCentredString(BREITE / 2, HOEHE - 61 * mm, "MUSTER")
    qr = _qr_png(text)
    kante = 60 * mm
    pdf.drawImage(ImageReader(qr), (BREITE - kante) / 2, HOEHE / 2 - 15 * mm - kante / 2,
                  width=kante, height=kante, preserveAspectRatio=True, mask="auto")
    pdf.setFont(SCHRIFT, 9)
    pdf.drawCentredString(BREITE / 2, 20 * mm, TRENN_HINWEIS)
    pdf.showPage()


def _ordner_qr_inhalt(titel: str) -> str:
    return f"URINET-ORDNER;v=1;titel={_url_kodieren(titel)}"


def _druckstapel(erwartung: dict) -> bytes:
    pdf, puffer = _canvas()
    seitenart: dict[int, tuple[str, dict | None]] = {}
    for dokument in erwartung["dokumente"]:
        for nr in dokument["seiten"]:
            seitenart[nr] = ("inhalt", dokument)
    for satz in erwartung["stapel"]["trennblaetter"]:
        for nr in satz["seiten"]:
            seitenart[nr] = ("trenn", satz)
    for deckblatt in erwartung["stapel"]["ordnerDeckblaetter"]:
        for nr in deckblatt["seiten"]:
            seitenart[nr] = ("ordner", deckblatt)
    knapp_leere = set(erwartung["knappLeereSeiten"])

    dokument_seiten = {
        nr: index
        for dokument in erwartung["dokumente"]
        for index, nr in enumerate(dokument["seiten"], start=1)
    }
    for nr in range(1, erwartung["stapel"]["seitenGesamt"] + 1):
        art, eintrag = seitenart.get(nr, ("leer", None))
        if art == "inhalt":
            _belegseite(pdf, eintrag, dokument_seiten[nr])
        elif art == "trenn":
            _trennblattseite(pdf, eintrag["art"])
        elif art == "ordner":
            _ordnerblattseite(pdf, eintrag["titel"])
        else:
            _leerseite(pdf, nr in knapp_leere)
    pdf.save()
    return puffer.getvalue()


def _speicherprobe(seiten: int) -> bytes:
    pdf, puffer = _canvas()
    for nummer in range(1, seiten + 1):
        pdf.setFont(FETT, 18)
        pdf.drawString(22 * mm, HOEHE - 28 * mm, "SYNTHETISCHE SPEICHERPROBE - MUSTER")
        pdf.setFont(SCHRIFT, 12)
        pdf.drawString(22 * mm, HOEHE - 42 * mm, f"Seite {nummer:03d} von {seiten:03d}")
        pdf.drawString(22 * mm, HOEHE - 54 * mm, "Erfundene Testseite ohne Personen- oder Echtdaten.")
        _markierung(pdf)
        pdf.showPage()
    pdf.save()
    return puffer.getvalue()


def erzeuge(ziel: Path) -> dict:
    ziel = ziel.expanduser().resolve()
    _pruefe_ausgabe(ziel)
    erwartung = json.loads(ERWARTUNGSDATEI.read_text(encoding="utf-8"))
    ziel.mkdir(parents=True, exist_ok=True)
    (ziel / MARKER).write_text("Eigene Ausgaben von tools/probelauf; andere Dateien bleiben unangetastet.\n",
                               encoding="utf-8")
    (ziel / erwartung["stapel"]["datei"]).write_bytes(_druckstapel(erwartung))
    (ziel / erwartung["speicherprobe"]["datei"]).write_bytes(_speicherprobe(erwartung["speicherprobe"]["seiten"]))
    (ziel / "erwartung.json").write_text(json.dumps(erwartung, ensure_ascii=False, indent=2) + "\n",
                                         encoding="utf-8")
    return erwartung


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Erzeugt einen synthetischen 20-Blatt-Probestapel und eine 100-Seiten-Speicherprobe."
    )
    parser.add_argument("--out", type=Path, default=STANDARD_AUSGABE,
                        help="Ausgabeordner ausserhalb des Repositorys und der Golden-Wurzel.")
    args = parser.parse_args(argv)
    try:
        erwartung = erzeuge(args.out)
    except (OSError, ValueError, json.JSONDecodeError) as fehler:
        parser.exit(2, f"Generator abgebrochen: {fehler}\n")
    ausgabe = args.out.expanduser().resolve()
    print(f"Erzeugt: {ausgabe / erwartung['stapel']['datei']} ({erwartung['stapel']['blaetter']} Blatt, "
          f"{erwartung['stapel']['seitenGesamt']} Seiten)")
    print(f"Erzeugt: {ausgabe / erwartung['speicherprobe']['datei']} ({erwartung['speicherprobe']['seiten']} Seiten)")
    print(f"Erwartung: {ausgabe / 'erwartung.json'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

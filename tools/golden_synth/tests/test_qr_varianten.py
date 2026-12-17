"""QR-Varianten im optionalen Prüfsatz: Payloads aus den erzeugten PDFs lesen und vergleichen."""

import re
from datetime import date

import cv2
import pypdfium2 as pdfium
import pytest

from tools.golden_synth import __main__ as cli
from tools.golden_synth import erwartung, generator, pruefziffern as pz


@pytest.fixture(scope="module")
def qr_varianten():
    return {b.nr: b for b in generator.belege(generator.STANDARD_SEED, qr_varianten=True) if b.nr > 50}


@pytest.mark.parametrize("varianten", [False, True])
def test_qr_schalter_ergaenzt_belege_ohne_die_ersten_50_zu_aendern(varianten):
    seed = generator.STANDARD_SEED
    standard = generator.belege(seed, varianten=varianten)
    mit_qr = generator.belege(seed, varianten=varianten, qr_varianten=True)
    assert len(standard) == 50
    assert len(mit_qr) == 60
    assert [erwartung.eintrag(b, seed) for b in mit_qr[:50]] == [
        erwartung.eintrag(b, seed) for b in standard
    ]
    assert all(b.teil == "abstimmen" for b in mit_qr[50:])


@pytest.mark.parametrize("schalter,varianten,qr_varianten", [
    ([], False, False),
    (["--varianten"], True, False),
    (["--qr-varianten"], False, True),
    (["--varianten", "--qr-varianten"], True, True),
])
def test_cli_gibt_unabhaengige_schalter_weiter(monkeypatch, tmp_path, schalter, varianten, qr_varianten):
    aufrufe = []
    monkeypatch.setattr(cli, "erzeuge", lambda seed, ziel, **optionen: aufrufe.append(optionen) or [])
    monkeypatch.setattr(cli, "bericht", lambda liste, ziel: "")
    cli.main(["--out", str(tmp_path), *schalter])
    assert aufrufe == [{"varianten": varianten, "qr_varianten": qr_varianten}]


def _payloads_lesen(pdf: bytes) -> list[list[str]]:
    dokument = pdfium.PdfDocument(pdf)
    ergebnisse = []
    for seite in dokument:
        gefunden = False
        for dpi in (200, 300, 400, 150):
            bild = seite.render(scale=dpi / 72).to_numpy()[:, :, :3]
            unten = cv2.cvtColor(
                bild[int(bild.shape[0] * 0.6):], cv2.COLOR_RGB2BGR
            )
            for detektor in (cv2.QRCodeDetector(), cv2.QRCodeDetectorAruco()):
                text = detektor.detectAndDecode(unten)[0]
                if text:
                    felder = [feld.rstrip("\r") for feld in text.split("\n")]
                    if felder not in ergebnisse:
                        ergebnisse.append(felder)
                    gefunden = True
                    break
            if gefunden:
                break
    dokument.close()
    return ergebnisse


def _adresse_felder(adresse: dict | None) -> list[str]:
    if adresse is None:
        return [""] * 7
    if adresse["adresstyp"] == "K":
        return ["K", adresse["name"], f"{adresse['strasse']} {adresse['hausnr']}",
                f"{adresse['plz']} {adresse['ort']}", "", "", adresse["land"]]
    return ["S", adresse["name"], adresse["strasse"], adresse["hausnr"], adresse["plz"], adresse["ort"],
            adresse["land"]]


def _erwartete_felder(qr: dict) -> list[str]:
    felder = [
        "SPC", "0200", "1", qr["konto"],
        *_adresse_felder(qr.get("zahlungsempfaenger_adresse")),
        *([""] * 7),
        qr["betrag"] or "", qr["waehrung"],
        *_adresse_felder(qr.get("zahlungspflichtiger_adresse")),
        qr["referenztyp"], qr["referenz"] or "", qr.get("mitteilung", ""), "EPD",
    ]
    if qr.get("rechnungsinformationen"):
        felder.append(qr["rechnungsinformationen"])
    return felder


def _beleg(qr_varianten, randfall: str):
    treffer = [b for b in qr_varianten.values() if randfall in b.randfaelle]
    assert len(treffer) == 1
    return treffer[0]


def test_qr_varianten_werden_ausgelesen_und_feldweise_abgeglichen(qr_varianten):
    for beleg in qr_varianten.values():
        daten = erwartung.eintrag(beleg, generator.STANDARD_SEED)
        soll = [daten["qr"], *daten.get("qr_weitere", [])]
        ist = _payloads_lesen(beleg.erzeuge_pdf())
        assert len(ist) == len(soll), beleg.nr
        for code, erwartet in zip(ist, soll):
            assert code == _erwartete_felder(erwartet), beleg.nr
            iid = int(erwartet["konto"][4:9])
            if erwartet["referenztyp"] == "QRR":
                assert 30000 <= iid <= 31999
            else:
                assert 96000 <= iid <= 96999


def test_s1_mit_belegnummer_datum_uid_und_kondition(qr_varianten):
    beleg = _beleg(qr_varianten, "qr_s1")
    qr = erwartung.eintrag(beleg, generator.STANDARD_SEED)["qr"]
    assert beleg.qr is not None and beleg.qr.empfaenger.uid is not None
    uid = "".join(z for z in beleg.qr.empfaenger.uid if z.isdigit())
    assert qr["rechnungsinformationen"].startswith("//S1/10/")
    assert "/11/" in qr["rechnungsinformationen"]
    assert f"/30/{uid}" in qr["rechnungsinformationen"]
    assert "/40/0:30" in qr["rechnungsinformationen"]
    assert beleg.datum == date(2026, 10, 17)


def test_s1_maskiert_schrägstrich_und_backslash(qr_varianten):
    qr = erwartung.eintrag(_beleg(qr_varianten, "qr_s1_maskierung"), generator.STANDARD_SEED)["qr"]
    assert r"/10/2026\/052\\A" in qr["rechnungsinformationen"]
    code = _payloads_lesen(_beleg(qr_varianten, "qr_s1_maskierung").erzeuge_pdf())[0]
    assert code[31] == qr["rechnungsinformationen"]


def test_s1_ohne_kondition_zu_null_prozent(qr_varianten):
    qr = erwartung.eintrag(_beleg(qr_varianten, "qr_s1_ohne_kondition_0"), generator.STANDARD_SEED)["qr"]
    konditionen = qr["rechnungsinformationen"].split("/40/", 1)[1]
    assert konditionen == "2:10;1:30"
    assert not re.search(r"(?:^|;)0:", konditionen)


def test_zwei_unterschiedliche_codes_auf_einem_beleg(qr_varianten):
    beleg = _beleg(qr_varianten, "qr_zwei_codes")
    codes = _payloads_lesen(beleg.erzeuge_pdf())
    assert len(codes) == 2
    assert codes[0] != codes[1]


def test_adresstyp_k_ist_im_code_und_sollwert(qr_varianten):
    qr = erwartung.eintrag(_beleg(qr_varianten, "qr_adresstyp_k"), generator.STANDARD_SEED)["qr"]
    code = _payloads_lesen(_beleg(qr_varianten, "qr_adresstyp_k").erzeuge_pdf())[0]
    assert code[4] == qr["zahlungsempfaenger_adresstyp"] == "K"


def test_ungueltige_pruefziffer_der_qr_referenz(qr_varianten):
    qr = erwartung.eintrag(
        _beleg(qr_varianten, "qr_referenz_pruefziffer_ungueltig"), generator.STANDARD_SEED
    )["qr"]
    code = _payloads_lesen(
        _beleg(qr_varianten, "qr_referenz_pruefziffer_ungueltig").erzeuge_pdf()
    )[0]
    assert code[28] == qr["referenz"]
    assert qr["referenz_pruefziffer_gueltig"] is False
    assert not pz.qr_referenz_gueltig(code[28])


def test_qr_betrag_null_ist_explizit(qr_varianten):
    qr = erwartung.eintrag(_beleg(qr_varianten, "qr_betrag_0"), generator.STANDARD_SEED)["qr"]
    code = _payloads_lesen(_beleg(qr_varianten, "qr_betrag_0").erzeuge_pdf())[0]
    assert code[18] == qr["betrag"] == "0.00"


def test_eigene_rechnung_traegt_zahlungspflichtigen(qr_varianten):
    beleg = _beleg(qr_varianten, "qr_zahlungspflichtiger")
    qr = erwartung.eintrag(beleg, generator.STANDARD_SEED)["qr"]
    code = _payloads_lesen(beleg.erzeuge_pdf())[0]
    assert beleg.art == "AUSGANGSRECHNUNG"
    assert code[21] == qr["zahlungspflichtiger_adresse"]["name"] == beleg.partner


def test_monatsrechnungen_teilen_qr_identifikatoren_aber_nicht_datum(qr_varianten):
    erste = next(b for b in qr_varianten.values() if b.nr == 59)
    zweite = next(b for b in qr_varianten.values() if b.nr == 60)
    qr1 = erwartung.eintrag(erste, generator.STANDARD_SEED)["qr"]
    qr2 = erwartung.eintrag(zweite, generator.STANDARD_SEED)["qr"]
    assert erste.datum != zweite.datum
    assert (qr1["konto"], qr1["referenz"], qr1["betrag"]) == (qr2["konto"], qr2["referenz"], qr2["betrag"])

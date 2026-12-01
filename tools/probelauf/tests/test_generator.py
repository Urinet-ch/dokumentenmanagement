import json
import re
from io import BytesIO

import pytest
from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas

from tools.probelauf import generator


def test_erzeugt_druckstapel_speicherprobe_und_erwartung(tmp_path):
    ziel = tmp_path / "probelauf"
    erwartung = generator.erzeuge(ziel)

    stapel = (ziel / "probestapel.pdf").read_bytes()
    speicherprobe = (ziel / "speicherprobe-100-seiten.pdf").read_bytes()
    assert stapel.startswith(b"%PDF-")
    assert speicherprobe.startswith(b"%PDF-")
    assert len(re.findall(rb"/Type\s*/Page\b", stapel)) == erwartung["stapel"]["seitenGesamt"] == 40
    assert len(re.findall(rb"/Type\s*/Page\b", speicherprobe)) == erwartung["speicherprobe"]["seiten"] == 100
    assert b"/MediaBox [ 0 0 595.2756 841.8898 ]" in stapel
    assert (ziel / "erwartung.json").read_text(encoding="utf-8") == (
        json.dumps(erwartung, ensure_ascii=False, indent=2) + "\n"
    )
    assert (ziel / generator.MARKER).is_file()
    assert len(erwartung["dokumente"]) == 7


def test_generierung_ist_wiederholbar_und_erhaelt_fremde_dateien(tmp_path):
    ziel = tmp_path / "probelauf"
    generator.erzeuge(ziel)
    zuerst = {name: (ziel / name).read_bytes() for name in ("probestapel.pdf", "speicherprobe-100-seiten.pdf",
                                                              "erwartung.json")}
    fremd = ziel / "notiz.txt"
    fremd.write_text("bleibt erhalten", encoding="utf-8")

    generator.erzeuge(ziel)

    assert {name: (ziel / name).read_bytes() for name in zuerst} == zuerst
    assert fremd.read_text(encoding="utf-8") == "bleibt erhalten"


def test_ausgabe_im_repository_und_golden_bereich_wird_abgelehnt(tmp_path, monkeypatch):
    monkeypatch.setattr(generator, "REPO", tmp_path / "repo")
    (tmp_path / "repo").mkdir()
    monkeypatch.setenv("ARCHIV_GOLDEN_DIR", str(tmp_path / "golden"))

    with pytest.raises(ValueError, match="Repository"):
        generator.erzeuge(tmp_path / "repo" / "ausgabe")
    with pytest.raises(ValueError, match="Golden-Wurzel"):
        generator.erzeuge(tmp_path / "golden" / "synthetisch")


def test_fremder_nichtleerer_ausgabeordner_bleibt_unveraendert(tmp_path):
    ziel = tmp_path / "fremd"
    ziel.mkdir()
    wichtig = ziel / "wichtig.txt"
    wichtig.write_text("nicht ersetzen", encoding="utf-8")

    with pytest.raises(ValueError, match=generator.MARKER):
        generator.erzeuge(ziel)

    assert wichtig.read_text(encoding="utf-8") == "nicht ersetzen"
    assert not (ziel / generator.MARKER).exists()


def test_erwartung_enthaelt_die_fuenf_duplex_trennblaetter_und_faelle():
    erwartung = json.loads(generator.ERWARTUNGSDATEI.read_text(encoding="utf-8"))

    assert len(erwartung["stapel"]["trennblaetter"]) == 5
    assert sum(eintrag["art"] is not None for eintrag in erwartung["stapel"]["trennblaetter"]) == 2
    assert len(erwartung["stapel"]["ordnerDeckblaetter"]) == 1
    assert erwartung["knappLeereSeiten"] == [8]
    assert erwartung["leereSeiten"] == [2, 4, 8, 10, 14, 18, 20, 24, 28, 30, 34, 36, 38, 40]
    assert erwartung["seitenbilanz"] == {
        "gescannt": 40,
        "uebernommen": 14,
        "verworfen": 26,
        "knappLeer": 1,
        "inhalt": 14,
        "trenn": 10,
        "ordner": 2,
        "leer": 14,
    }
    dubletten = [d for d in erwartung["dokumente"] if d["dublettengruppe"]]
    assert [d["kennung"] for d in dubletten] == ["D02", "D04"]


def test_erwartungsdatei_erfuellt_das_json_schema():
    from jsonschema import validate

    schema = json.loads(generator.ERWARTUNGSDATEI.with_name("erwartung.schema.json").read_text(encoding="utf-8"))
    validate(json.loads(generator.ERWARTUNGSDATEI.read_text(encoding="utf-8")), schema)


@pytest.mark.parametrize(
    ("titel", "kodiert"),
    [
        ("Versicherungen 2026", "Versicherungen%202026"),
        ("Bürokosten «Ä» 2026", "B%C3%BCrokosten%20%C2%AB%C3%84%C2%BB%202026"),
        ("Öl & Gas; A=B+C 100%", "%C3%96l%20%26%20Gas%3B%20A%3DB%2BC%20100%25"),
        ("Ordner 👩\u200D💻", "Ordner%20%F0%9F%91%A9%E2%80%8D%F0%9F%92%BB"),
        ("Muster ~ A/B", "Muster%20%7E%20A%2FB"),
    ],
)
def test_url_kodierung_stimmt_mit_java_urlencoder_ueberein(titel, kodiert):
    assert generator._url_kodieren(titel) == kodiert


def test_ordnerblatt_erzeugt_erwarteten_qr_inhalt():
    assert generator._ordner_qr_inhalt("Musterordner 2026") == (
        "URINET-ORDNER;v=1;titel=Musterordner%202026"
    )


def test_ordnerblatt_uebergibt_erwarteten_qr_inhalt(monkeypatch):
    inhalte = []
    qr_png = generator._qr_png

    def erfassen(inhalt):
        inhalte.append(inhalt)
        return qr_png(inhalt)

    monkeypatch.setattr(generator, "_qr_png", erfassen)
    pdf = canvas.Canvas(BytesIO(), pagesize=A4)

    generator._ordnerblattseite(pdf, "Musterordner 2026")

    assert inhalte == ["URINET-ORDNER;v=1;titel=Musterordner%202026"]

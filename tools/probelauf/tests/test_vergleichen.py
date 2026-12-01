import copy
import json
from pathlib import Path

import pytest

from tools.probelauf import vergleichen

ORDNER = Path(__file__).parent
ERWARTUNG = json.loads((ORDNER.parent / "erwartung.json").read_text(encoding="utf-8"))
PROTOKOLL = json.loads((ORDNER / "fixtures" / "stapelprotokoll-ok.json").read_text(encoding="utf-8"))


def test_synthetisches_stapelprotokoll_erfuellt_das_gate():
    assert vergleichen.vergleichen(ERWARTUNG, PROTOKOLL) == []


@pytest.mark.parametrize(
    ("aenderung", "erwartete_abweichung"),
    [
        (lambda p: p["stapel"].update(inhalt=13), "Stapel.inhalt"),
        (lambda p: p["dokumente"][1]["seiten"].append(10), "Dokument D02 seiten"),
        (lambda p: p["dokumente"][1].update(
            hinweis=p["dokumente"][1]["hinweis"].replace('"QUITTUNG"', "null")
        ), "Dokument D02 artVorbelegt"),
        (lambda p: p["stapel"]["meldungen"].clear(), "Knapp-leere Seiten"),
    ],
)
def test_abweichungen_verhindern_das_gate(aenderung, erwartete_abweichung):
    protokoll = copy.deepcopy(PROTOKOLL)
    aenderung(protokoll)

    abweichungen = vergleichen.vergleichen(ERWARTUNG, protokoll)

    assert any(erwartete_abweichung in abweichung for abweichung in abweichungen)


def test_ungueltige_erwartungsbilanz_wird_nicht_als_gate_gewertet():
    erwartung = copy.deepcopy(ERWARTUNG)
    erwartung["seitenbilanz"]["verworfen"] -= 1

    with pytest.raises(ValueError, match="übernommen"):
        vergleichen.vergleichen(erwartung, PROTOKOLL)


def test_unvollstaendiges_stapelprotokoll_wird_als_abweichung_gemeldet():
    abweichungen = vergleichen.vergleichen(ERWARTUNG, {"stapel": {}, "dokumente": []})

    assert any("Stapel.profil" in abweichung for abweichung in abweichungen)
    assert any("Dokumente: erwartet 10, erhalten 0" in abweichung for abweichung in abweichungen)

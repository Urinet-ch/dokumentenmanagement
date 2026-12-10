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
        (lambda p: p["stapel"]["meldungen"].clear(), "Pflichtseiten fehlen"),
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

    assert any("Stapel.meldungen" in abweichung for abweichung in abweichungen)
    assert any("Stapel.profil" in abweichung for abweichung in abweichungen)
    assert any("Dokumente: erwartet 7, erhalten 0" in abweichung for abweichung in abweichungen)


def test_erwartungsdatensatz_enthaelt_pflichtseite_acht():
    assert 8 in ERWARTUNG["knappLeereSeiten"]


def _api_protokoll():
    dokumente = []
    seiten_zuordnung = {}
    for index, dokument in enumerate(ERWARTUNG["dokumente"], start=1):
        identitaet = f"dokument-{index}"
        dokumente.append({
            "id": identitaet,
            "von": dokument["seitenbereich"]["von"],
            "bis": dokument["seitenbereich"]["bis"],
        })
        for position, nummer in enumerate(dokument["seiten"], start=1):
            seiten_zuordnung[nummer] = (identitaet, position)

    trennseiten = {
        nummer
        for eintrag in ERWARTUNG["stapel"]["trennblaetter"]
        for nummer in eintrag["seiten"]
    }
    ordnerseiten = {
        nummer
        for eintrag in ERWARTUNG["stapel"]["ordnerDeckblaetter"]
        for nummer in eintrag["seiten"]
    }
    knapp = set(ERWARTUNG["knappLeereSeiten"])
    seiten = []
    for nummer in range(1, ERWARTUNG["stapel"]["seitenGesamt"] + 1):
        art = (
            "TRENN" if nummer in trennseiten else
            "ORDNER" if nummer in ordnerseiten else
            "LEER" if nummer in ERWARTUNG["leereSeiten"] else
            "INHALT"
        )
        dokument_id, seite_im_dokument = seiten_zuordnung.get(nummer, (None, None))
        seiten.append({
            "nummer": nummer,
            "typ": art,
            "knappLeer": nummer in knapp,
            "dokumentId": dokument_id,
            "seiteImDokument": seite_im_dokument,
        })
    return {
        "stapel": {
            "profil": "STAPEL",
            "status": "GETRENNT",
            "seiten": 40,
            "inhalt": 14,
            "trenn": 10,
            "ordner": 2,
            "leer": 14,
            "dokumente": 7,
            "bilanzOk": True,
        },
        "seiten": seiten,
        "dokumente": dokumente,
        "meldungen": [{"code": "SEITE_KNAPP_LEER", "seite": 8}],
    }


def test_stapelprotokoll_aus_der_web_api_erfuellt_das_gate():
    assert vergleichen.vergleichen(ERWARTUNG, _api_protokoll()) == []


def test_zusaetzliche_knapp_leere_erwartete_leerseite_wird_bemerkung():
    protokoll = _api_protokoll()
    protokoll["seiten"][27]["knappLeer"] = True
    protokoll["meldungen"].append({"code": "SEITE_KNAPP_LEER", "seite": 28})

    probleme, bemerkungen = vergleichen._vergleichen(ERWARTUNG, protokoll)

    assert probleme == []
    assert any("Zusätzliche knapp-leere Seiten [28]" in bemerkung for bemerkung in bemerkungen)


def test_seite_8_ist_pflicht_und_andere_knapp_leere_inhalte_sind_unzulaessig():
    protokoll = _api_protokoll()
    protokoll["seiten"][7]["knappLeer"] = False
    protokoll["meldungen"].clear()
    probleme = vergleichen.vergleichen(ERWARTUNG, protokoll)

    assert any("Pflichtseiten fehlen" in problem for problem in probleme)

    protokoll = _api_protokoll()
    protokoll["seiten"][6]["knappLeer"] = True
    protokoll["meldungen"].append({"code": "SEITE_KNAPP_LEER", "seite": 7})
    probleme = vergleichen.vergleichen(ERWARTUNG, protokoll)

    assert any("ausserhalb der erwarteten Leerseiten" in problem for problem in probleme)

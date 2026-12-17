"""Schalter ``--varianten``: je Seed andere Partner und Beträge, sonst gleich schwer. Nur die Seeds 1 und 2."""

import json
from collections import Counter
from pathlib import Path

import jsonschema
import pytest

from tools.golden_synth import erwartung, generator, pruefziffern as pz
from tools.golden_synth.modell import KATEGORIEN

SCHEMA = json.loads((Path(__file__).parents[1] / "erwartet.schema.json").read_text(encoding="utf-8"))
PFLICHT_RANDFAELLE = {
    "datum_ddmmyyyy", "datum_dmyy", "datum_ausgeschrieben", "datum_iso", "datum_franzoesisch", "mehrere_betraege",
    "rundung_5rp", "tausender_apostroph", "tausender_leerzeichen", "nummer_wie_eigene", "gleiche_nummer_1001",
    "ohne_belegnummer", "ohne_datum", "sprache_fr", "sprache_it", "mwst_8_1", "mwst_2_6", "mwst_3_8", "mwst_gemischt",
    "faelligkeit_datum", "faelligkeit_innert_30_tagen",
}


@pytest.fixture(scope="module")
def eins():
    return generator.belege(1, varianten=True)


@pytest.fixture(scope="module")
def zwei():
    return generator.belege(2, varianten=True)


def test_je_seed_reproduzierbar(eins):
    wieder = generator.belege(1, varianten=True)
    assert erwartung.als_json(eins, 1, True) == erwartung.als_json(wieder, 1, True)


def test_ohne_schalter_unveraendert():
    ohne = erwartung.als_json(generator.belege(1), 1)
    assert ohne == erwartung.als_json(generator.belege(1, varianten=False), 1)
    assert "varianten" not in json.loads(ohne)


def test_zwei_seeds_unterscheiden_sich_in_partner_und_betrag(eins, zwei):
    partner = sum(a.partner != b.partner for a, b in zip(eins[:50], zwei[:50]))
    mit_betrag = [(a, b) for a, b in zip(eins[:50], zwei[:50]) if a.betrag is not None]
    betrag = sum(a.betrag != b.betrag for a, b in mit_betrag)
    assert partner >= 45
    assert betrag >= 0.9 * len(mit_betrag)


def test_unterscheidet_sich_von_standardausgabe(eins):
    standard = generator.belege(1)
    assert sum(a.partner != b.partner for a, b in zip(eins, standard)) >= 45


def test_schema_verteilung_und_randfaelle(eins, zwei):
    for seed, liste in ((1, eins), (2, zwei)):
        daten = json.loads(erwartung.als_json(liste, seed, True))
        jsonschema.validate(daten, SCHEMA)
        assert daten["varianten"] is True
        assert len(liste) == 60
        for k in KATEGORIEN:
            teile = Counter(b.teil for b in liste[:50] if b.kategorie == k)
            assert teile == {"abstimmen": 6, "zurueckgehalten": 4}, k
        assert PFLICHT_RANDFAELLE <= {r for b in liste for r in b.randfaelle}


def test_arten_und_randfaelle_wie_standard(eins):
    standard = generator.belege(1)
    assert [(b.nr, b.art, b.kategorie, sorted(set(b.randfaelle))) for b in eins[:50]] == \
           [(b.nr, b.art, b.kategorie, sorted(set(b.randfaelle))) for b in standard]


def test_tausenderbetraege_bleiben_ueber_1000(eins, zwei):
    """Wo der Standardbeleg ab 1000 liegt, liegt auch die Variante dort; der Randfall kann sonst andere Beträge meinen."""
    standard = generator.belege(1)
    betroffen = [b.nr for b in standard if b.betrag is not None and b.betrag >= 1000
                 and any(r.startswith("tausender_") for r in b.randfaelle)]
    assert len(betroffen) >= 10
    for liste in (eins, zwei):
        for b in liste:
            if b.nr in betroffen:
                assert b.betrag >= 1000, b.nr


def test_qr_und_firmenkennungen_gueltig(eins, zwei):
    for liste in (eins, zwei):
        for b in liste:
            if b.qr:
                assert pz.iban_gueltig(b.qr.konto)
                assert pz.iban_gueltig(b.qr.empfaenger.iban)
                if b.qr.referenz:
                    assert pz.qr_referenz_gueltig(b.qr.referenz) == (b.nr != 56)
                if b.qr.empfaenger.uid:
                    assert pz.uid_gueltig(b.qr.empfaenger.uid)
                if b.art != "AUSGANGSRECHNUNG":
                    assert b.qr.empfaenger.name == b.partner, b.nr


def test_mandant_bleibt_unveraendert(eins):
    assert erwartung.mandant(1)["name"] == "UriNet Aschwanden"
    assert any(b.art == "AUSGANGSRECHNUNG" for b in eins)

import json
import unittest
from pathlib import Path

from tools.probelauf import vergleichen


class ProbelaufVergleichenTest(unittest.TestCase):
    def setUp(self):
        ordner = Path(__file__).parent
        self.erwartung = json.loads((ordner.parent / "erwartung.json").read_text(encoding="utf-8"))
        self.protokoll = json.loads(
            (ordner / "fixtures" / "stapelprotokoll-ok.json").read_text(encoding="utf-8")
        )
        self.api_protokoll = self._api_protokoll()

    def _api_protokoll(self):
        dokumente = []
        seiten_zuordnung = {}
        for index, dokument in enumerate(self.erwartung["dokumente"], start=1):
            identitaet = f"dokument-{index}"
            dokumente.append({
                "id": identitaet,
                "von": dokument["seitenbereich"]["von"],
                "bis": dokument["seitenbereich"]["bis"],
                "seiten": dokument["seiten"],
                "hinweis": json.dumps({
                    "artVorbelegt": dokument["artVorbelegt"],
                    "ordner": dokument["ordnerHinweis"],
                    "ohneTrennblatt": dokument["ohneTrennblatt"],
                    "seiten": dokument["seitenbereich"],
                }),
            })
            for position, nummer in enumerate(dokument["seiten"], start=1):
                seiten_zuordnung[nummer] = (identitaet, position)

        trennseiten = {
            nummer
            for eintrag in self.erwartung["stapel"]["trennblaetter"]
            for nummer in eintrag["seiten"]
        }
        ordnerseiten = {
            nummer
            for eintrag in self.erwartung["stapel"]["ordnerDeckblaetter"]
            for nummer in eintrag["seiten"]
        }
        knapp = set(self.erwartung["knappLeereSeiten"])
        seiten = []
        for nummer in range(1, self.erwartung["stapel"]["seitenGesamt"] + 1):
            typ = (
                "TRENN" if nummer in trennseiten else
                "ORDNER" if nummer in ordnerseiten else
                "LEER" if nummer in self.erwartung["leereSeiten"] else
                "INHALT"
            )
            dokument_id, position = seiten_zuordnung.get(nummer, (None, None))
            seiten.append({
                "nummer": nummer,
                "typ": typ,
                "knappLeer": nummer in knapp,
                "dokumentId": dokument_id,
                "seiteImDokument": position,
            })
        protokoll = dict(self.protokoll)
        protokoll["dokumente"] = dokumente
        protokoll["seiten"] = seiten
        protokoll["meldungen"] = [{"code": "SEITE_KNAPP_LEER", "seite": 8}]
        return protokoll

    def test_falsches_profil_verhindert_das_gate(self):
        self.protokoll["stapel"]["profil"] = "EINZEL"

        self.assertTrue(any(
            "Stapel.profil" in problem
            for problem in vergleichen.vergleichen(self.erwartung, self.protokoll)
        ))

    def test_ungueltige_erwartungsversion_wird_abgelehnt(self):
        self.erwartung["version"] = 2

        with self.assertRaisesRegex(ValueError, "Version"):
            vergleichen.vergleichen(self.erwartung, self.protokoll)

    def test_boolesche_seitenzahl_ist_ungueltig(self):
        self.erwartung["seitenbilanz"]["gescannt"] = True

        with self.assertRaisesRegex(ValueError, "Ganzzahl"):
            vergleichen.vergleichen(self.erwartung, self.protokoll)

    def test_gueltiges_api_protokoll_mit_seite_eins_erfuellt_gate(self):
        self.assertEqual([], vergleichen.vergleichen(self.erwartung, self.api_protokoll))

    def test_zusaetzliches_stapeldokument_verhindert_das_gate(self):
        zusaetzlich = dict(self.api_protokoll["dokumente"][0])
        zusaetzlich.update(id="zusaetzlich", von=41, bis=41, seiten=[])
        self.api_protokoll["dokumente"].append(zusaetzlich)

        self.assertTrue(any(
            "Dokumente: erwartet" in problem
            for problem in vergleichen.vergleichen(self.erwartung, self.api_protokoll)
        ))

    def test_fehlende_knapp_leere_pflichtseite_verhindert_das_gate(self):
        self.api_protokoll["meldungen"] = []
        self.api_protokoll["seiten"][7]["knappLeer"] = False

        self.assertTrue(any(
            "Knapp-leere Pflichtseiten fehlen" in problem
            for problem in vergleichen.vergleichen(self.erwartung, self.api_protokoll)
        ))

    def test_fehlt_seitenprotokoll_sind_alle_seiten_abweichend(self):
        self.api_protokoll["seiten"] = self.api_protokoll["seiten"][:-1]

        self.assertTrue(any(
            "jede gescannte Seite genau einmal" in problem
            for problem in vergleichen.vergleichen(self.erwartung, self.api_protokoll)
        ))


if __name__ == "__main__":
    unittest.main()

import unittest
from collections import Counter
from types import SimpleNamespace

from tools.golden_synth.erwartung import teile_zu
from tools.golden_synth.modell import KATEGORIEN


class TeileZuTest(unittest.TestCase):
    def test_je_kategorie_bleiben_vier_belege_zurueckgehalten(self):
        belege = [
            SimpleNamespace(
                nr=index,
                kategorie=kategorie,
                randfaelle=["gemeinsam"] if index % 2 == 0 else [],
                teil=None,
            )
            for kategorie_index, kategorie in enumerate(KATEGORIEN)
            for index in range(kategorie_index * 10, (kategorie_index + 1) * 10)
        ]

        teile_zu(belege, seed=17)

        for kategorie in KATEGORIEN:
            with self.subTest(kategorie=kategorie):
                self.assertEqual(
                    Counter(beleg.teil for beleg in belege if beleg.kategorie == kategorie),
                    {"abstimmen": 6, "zurueckgehalten": 4},
                )


if __name__ == "__main__":
    unittest.main()

import tempfile
import unittest
from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
from unittest.mock import patch

from tools.pruefe_regressionstest_zuordnung import (
    extrahiere_referenzen,
    fehlende_referenzen,
    main,
)


class RegressionstestZuordnungTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.schreiben(
            "docs/sicherheit/regressionstests-2026-12.md",
            "# Regressionstests zu nachgeprüften Befunden\n"
            "| Test | Methode |\n"
            "| --- | --- |\n"
            "| SR-X | `BeispielTest#vorhanden`, `#fehlt`; `WeitererTest#vorhanden` |\n"
            "| SR-Y | `features/beispiel.feature` («Beispielszenario») |\n",
        )
        self.schreiben(
            "backend/src/test/java/test/BeispielTest.java",
            "class BeispielTest {\n"
            "    void vorhanden() {}\n"
            "}\n",
        )
        self.schreiben(
            "backend/src/test/java/test/WeitererTest.java",
            "class WeitererTest {\n"
            "    void vorhanden() {}\n"
            "}\n",
        )

    def tearDown(self):
        self.temp.cleanup()

    def schreiben(self, pfad, text):
        datei = self.root / pfad
        datei.parent.mkdir(parents=True, exist_ok=True)
        datei.write_text(text, encoding="utf-8")

    def test_extrahiert_klassenmethoden_und_uebernimmt_klasse_fuer_abkuerzung(self):
        referenzen = extrahiere_referenzen(
            "`BeispielTest#eins`, `#zwei`; `WeitererTest#drei` und "
            "`features/test.feature`"
        )

        self.assertEqual(
            [("BeispielTest", "eins"), ("BeispielTest", "zwei"), ("WeitererTest", "drei")],
            referenzen,
        )

    def test_meldet_fehlende_methoden_mit_klasse(self):
        self.assertEqual(
            ["BeispielTest#fehlt"],
            fehlende_referenzen(self.root),
        )

    def test_cli_meldet_fehlende_methoden_mit_exitcode_eins(self):
        ausgabe = StringIO()
        with patch(
            "tools.pruefe_regressionstest_zuordnung.fehlende_referenzen",
            return_value=["BeispielTest#fehlt"],
        ), redirect_stdout(ausgabe):
            exitcode = main()

        self.assertEqual(1, exitcode)
        self.assertIn("BeispielTest#fehlt", ausgabe.getvalue())


if __name__ == "__main__":
    unittest.main()

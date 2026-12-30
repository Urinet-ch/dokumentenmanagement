import contextlib
import hashlib
import io
import json
import tempfile
import unittest
from pathlib import Path

from tools.golden_synth import vergleichen


class VergleichenTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.ordner = self.root / "modell1"
        self.ordner2 = self.root / "modell2"
        for ordner in (self.ordner, self.ordner2):
            (ordner / "belege").mkdir(parents=True)
            (ordner / ".golden-synth").touch()
            (ordner / "belege/01_synthetisch.pdf").write_bytes(b"synthetisch")
            erwartung = {
                "version": 1,
                "belege": [
                    {"datei": "belege/01_synthetisch.pdf", "teil": "abstimmen", "art": "QUITTUNG",
                     "datum": "2026-01-01", "partner": "Müller & Co AG", "betrag": "12.50",
                     "waehrung": "CHF", "belegnummer": None, "richtung": "AUSGABE", "faelligkeit": None},
                    {"datei": "belege/02_nicht_lesen.pdf", "teil": "zurueckgehalten"},
                ],
            }
            (ordner / "erwartet.json").write_text(json.dumps(erwartung), encoding="utf-8")

    def vorschlag(self, ordner, felder, checksumme=None):
        digest = hashlib.sha256(b"synthetisch").hexdigest()
        obj = {"format": "urinet-vorschlag-v1", "sha256": checksumme or digest, "modell": "geheim",
               "felder": felder}
        pfad = ordner / "belege/01_synthetisch.pdf.vorschlag.json"
        pfad.write_text(json.dumps(obj), encoding="utf-8")
        return pfad

    def ausgabe(self, *args):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = vergleichen.main([str(arg) for arg in args])
        return code, out.getvalue(), err.getvalue()

    def test_vergleich_und_schwelle_einschliesslich_grenzwert(self):
        self.vorschlag(self.ordner, {
            "art": {"wert": "FALSCH", "sicherheit": 0.8},
            "datum": {"wert": "2026-01-01"},
            "partnerName": {"wert": "Mueller und Co", "sicherheit": 0.95},
            "betrag": {"wert": 12.504, "sicherheit": 0.7},
            "belegnummer": {"wert": None},
            "richtung": {"wert": "EINNAHME", "sicherheit": 0.79},
            "faelligkeit": {"wert": "2026-01-01", "sicherheit": 0.9},
        })
        code, ausgabe, _ = self.ausgabe(self.ordner)
        self.assertEqual(code, 0)
        self.assertIn("art 0 1 0 1", ausgabe)
        self.assertIn("partnerName 1 0 0 0", ausgabe)
        self.assertIn("betrag 1 0 0 0", ausgabe)
        self.assertIn("belegnummer 1 0 1 0", ausgabe)
        self.assertIn("waehrung 0 1 1 0", ausgabe)
        self.assertIn("richtung 0 1 0 0", ausgabe)
        self.assertIn("faelligkeit 0 1 0 1", ausgabe)
        self.assertNotIn("synthetisch", ausgabe)
        self.assertNotIn("geheim", ausgabe)
        self.assertNotIn("QUITTUNG", ausgabe)
        _, ausgabe, _ = self.ausgabe(self.ordner, "--schwelle", "0.9")
        self.assertIn("art 0 1 0 0", ausgabe)

    def test_zwei_modelle_und_status(self):
        self.vorschlag(self.ordner, {"art": {"wert": "QUITTUNG"}})
        self.vorschlag(self.ordner2, {}, checksumme="0" * 64)
        code, ausgabe, _ = self.ausgabe(self.ordner, self.ordner2)
        self.assertEqual(code, 0)
        self.assertIn("gültig 1 | 0", ausgabe)
        self.assertIn("fehlend 0 | 0", ausgabe)
        self.assertIn("ungültig 0 | 1", ausgabe)
        (self.ordner2 / "belege/01_synthetisch.pdf.vorschlag.json").unlink()
        _, ausgabe, _ = self.ausgabe(self.ordner2)
        self.assertIn("fehlend 1", ausgabe)

    def test_fehlende_sicherheit_zaehlt_ab_null_und_leer_kann_falsch_sein(self):
        self.vorschlag(self.ordner, {"art": {"wert": None}})
        _, ausgabe, _ = self.ausgabe(self.ordner, "--schwelle", "0")
        self.assertIn("art 0 1 1 1", ausgabe)
        self.assertIn("belegnummer 1 0 1 0", ausgabe)

    def test_ungueltige_dateien_werden_nicht_ausgewertet(self):
        pfad = self.vorschlag(self.ordner, {})
        gueltig = pfad.read_text()
        for inhalt in (b"\xff", b"{", b" " * 65537,
                       gueltig.replace('"felder": {}', '"felder": {"art":{"wert":5}}').encode(),
                       gueltig.replace('"felder": {}', '"felder": {"art":{"sicherheit":"0.8"}}').encode(),
                       gueltig.replace('"felder": {}', '"felder": {"unbekannt":{}}').encode(),
                       gueltig.replace('"modell":', '"modell":"doppelt","modell":').encode()):
            with self.subTest(laenge=len(inhalt)):
                pfad.write_bytes(inhalt)
                code, ausgabe, _ = self.ausgabe(self.ordner)
                self.assertEqual(code, 0)
                self.assertIn("ungültig 1", ausgabe)
                self.assertIn("art 0 0 0 0", ausgabe)

    def test_unterschiedliche_datensaetze_werden_abgelehnt(self):
        (self.ordner2 / "belege/01_synthetisch.pdf").write_bytes(b"anders")
        code, ausgabe, fehler = self.ausgabe(self.ordner, self.ordner2)
        self.assertEqual(code, 2)
        self.assertEqual(ausgabe, "")
        self.assertNotIn(str(self.root), fehler)

    def test_fehlerhafte_eingaben_geben_keine_pfade_aus(self):
        for args in ((self.root / "geheimer-pfad",), (self.ordner, "--schwelle", "123")):
            with self.subTest(args=args):
                code, ausgabe, fehler = self.ausgabe(*args)
                self.assertEqual(code, 2)
                self.assertNotIn("geheim", ausgabe + fehler)
        err = io.StringIO()
        with contextlib.redirect_stderr(err), self.assertRaises(SystemExit):
            vergleichen.main([str(self.ordner), "--schwelle", "geheimer-wert"])
        self.assertNotIn("geheim", err.getvalue())

    def test_mehr_als_zwei_datensaetze_werden_abgelehnt(self):
        code, ausgabe, fehler = self.ausgabe(self.ordner, self.ordner2, self.ordner)

        self.assertEqual(code, 2)
        self.assertEqual("", ausgabe)
        self.assertIn("Eingabe ungültig", fehler)


if __name__ == "__main__":
    unittest.main()

import os
import pathlib
import subprocess
import tempfile
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "tools/restore_uebung.sh"


class RestoreUebungTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = pathlib.Path(self.temp.name)
        self.sammlung = self.root / "sammlung"
        self.sammlung.mkdir()
        self.arbeit = self.root / "arbeit"
        name = "a" * 64
        subprocess.run(
            ["openssl", "genpkey", "-algorithm", "Ed25519", "-out", str(self.sammlung / name)],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        (self.sammlung / "index").write_text(f"schluessel\t-\t-\t{name}\n", encoding="utf-8")

    def aufruf(self, *args, env=None):
        return subprocess.run(
            ["bash", str(SCRIPT), *map(str, args)], text=True,
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=env,
        )

    def test_vorbereiten_und_aufraeumen(self):
        env = os.environ.copy()
        env["COMPOSE_FILE"] = "nicht-vorhanden"
        env["QUARKUS_S3_ENDPOINT_OVERRIDE"] = "ungueltig"
        ergebnis = self.aufruf("vorbereiten", self.arbeit, self.sammlung, "A", env=env)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertTrue((self.arbeit / ".restore-uebung").is_file())
        self.assertEqual(self.aufruf("vorbereiten", self.arbeit, self.sammlung, "A").returncode, 1)
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())
        self.assertTrue((self.sammlung / "index").is_file())

    def test_vorbereiten_uebernimmt_synthetische_test_ca(self):
        test_ca = self.sammlung.parent / "tsa-test-ca.pem"
        test_ca.write_text("synthetische Test-CA\n", encoding="utf-8")
        ergebnis = self.aufruf("vorbereiten", self.arbeit, self.sammlung, "A")
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertEqual((self.arbeit / "secrets/tsa_test_ca").read_text(encoding="utf-8"),
                         test_ca.read_text(encoding="utf-8"))
        self.assertTrue((self.arbeit / ".restore-test-tsa").is_file())
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)

    def test_ungueltiger_index_hinterlaesst_keine_arbeitsdateien(self):
        (self.sammlung / "index").write_text("ungueltig\n", encoding="utf-8")
        ergebnis = self.aufruf("vorbereiten", self.arbeit, self.sammlung, "A")
        self.assertEqual(ergebnis.returncode, 1)
        self.assertFalse(self.arbeit.exists())

    def test_aufraeumen_verweigert_fremdes_verzeichnis(self):
        self.arbeit.mkdir()
        fremd = self.arbeit / "fremd"
        fremd.write_text("unberuehrt", encoding="utf-8")
        self.assertEqual(self.aufruf("aufraeumen", self.arbeit).returncode, 1)
        self.assertEqual(fremd.read_text(encoding="utf-8"), "unberuehrt")

    def test_einspielen_verweigert_ungueltigen_mandanten_vor_dem_start(self):
        index = self.sammlung / "index"
        index.write_text(index.read_text(encoding="utf-8") + "inventar\t../fremd\t-\t" + "b" * 64 + "\n",
                         encoding="utf-8")
        ergebnis = self.aufruf("vorbereiten", self.arbeit, self.sammlung, "A")
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        try:
            ergebnis = self.aufruf("einspielen", self.arbeit)
            self.assertEqual(ergebnis.returncode, 1)
            self.assertFalse((self.arbeit / ".gestartet").exists())
        finally:
            ergebnis = self.aufruf("aufraeumen", self.arbeit)
            self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)

    def test_pruefen_verweigert_nicht_eingespielte_sicherung(self):
        ergebnis = self.aufruf("vorbereiten", self.arbeit, self.sammlung, "A")
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        try:
            ergebnis = self.aufruf("pruefen", self.arbeit)
            self.assertEqual(ergebnis.returncode, 1)
            self.assertIn("NICHT BESTANDEN", ergebnis.stderr)
        finally:
            ergebnis = self.aufruf("aufraeumen", self.arbeit)
            self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)


if __name__ == "__main__":
    unittest.main()

import importlib.util
import pathlib
import tempfile
import unittest

_SPEC = importlib.util.spec_from_file_location(
    "backend_test_shard", pathlib.Path(__file__).with_name("backend-test-shard.py"))
modul = importlib.util.module_from_spec(_SPEC)
_SPEC.loader.exec_module(modul)


class BackendTestShardTest(unittest.TestCase):
    def test_surefire_quellen_vollstaendig_und_disjunkt(self):
        with tempfile.TemporaryDirectory() as tmp:
            quellen = pathlib.Path(tmp)
            for name in ("TestEins.java", "ZweiTest.java", "DreiTests.java", "VierTestCase.java",
                         "Hilfsklasse.java"):
                (quellen / name).touch()
            eins = set(modul.klassen(quellen, 1))
            zwei = set(modul.klassen(quellen, 2))
            self.assertFalse(eins & zwei)
            self.assertEqual(eins | zwei, {"**/TestEins.java", "**/ZweiTest.java", "**/DreiTests.java",
                                          "**/VierTestCase.java"})
            self.assertEqual(list(modul.klassen(quellen, 1)), list(modul.klassen(quellen, 1)))

    def test_ungueltiger_shard_wird_abgelehnt(self):
        with self.assertRaises(ValueError):
            list(modul.klassen(pathlib.Path("."), 0))

    def test_fehlende_quellen_und_leerer_shard_werden_abgelehnt(self):
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(SystemExit):
                modul.main(["skript", str(pathlib.Path(tmp) / "fehlt"), "1"])
            with self.assertRaises(SystemExit):
                modul.main(["skript", tmp, "1"])


if __name__ == "__main__":
    unittest.main()

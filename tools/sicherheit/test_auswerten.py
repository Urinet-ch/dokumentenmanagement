"""Tests für auswerten.py (Spec 13, Req 4.1 bis 4.5). Nur synthetische Daten."""

import contextlib
import io
import json
import os
import sys
import tempfile
import unittest
from datetime import datetime, timezone
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import auswerten  # noqa: E402


def osv(*gruppen):
    return {"results": [{"source": {"path": "/x/lock"}, "packages": [
        {"package": {"name": "beispiel", "version": "1.0.0"}, "groups": [
            {"ids": [f"GHSA-test-{i}"], "max_severity": s} for i, s in enumerate(gruppen)]}]}]}


class Temp:
    def __init__(self):
        self.dir = tempfile.TemporaryDirectory()

    def datei(self, name, inhalt):
        pfad = Path(self.dir.name) / name
        pfad.write_text(inhalt if isinstance(inhalt, str) else json.dumps(inhalt), encoding="utf-8")
        return str(pfad)


class StufeTest(unittest.TestCase):
    def test_grenzen(self):
        self.assertEqual(auswerten.stufe("9.0"), "kritisch")
        self.assertEqual(auswerten.stufe("7.0"), "hoch")
        self.assertEqual(auswerten.stufe("6.9"), "mittel")
        self.assertEqual(auswerten.stufe("3.7"), "tief")
        self.assertEqual(auswerten.stufe(""), "ohne Bewertung")
        self.assertEqual(auswerten.stufe(None), "ohne Bewertung")


class AbhaengigkeitenTest(unittest.TestCase):
    def setUp(self):
        self.t = Temp()

    def test_mittel_und_tief_bleiben_gruen(self):
        zahlen, rot, _ = auswerten.abhaengigkeiten([self.t.datei("a.json", osv("6.3", "3.7", ""))])
        self.assertFalse(rot)
        self.assertEqual((zahlen["mittel"], zahlen["tief"], zahlen["ohne Bewertung"]), (1, 1, 1))

    def test_hoch_ist_rot(self):
        _, rot, _ = auswerten.abhaengigkeiten([self.t.datei("a.json", osv("7.5"))])
        self.assertTrue(rot)

    def test_mehrere_dateien_und_leeres_ergebnis(self):
        zahlen, rot, _ = auswerten.abhaengigkeiten(
            [self.t.datei("a.json", osv("9.8")), self.t.datei("b.json", {"results": []})])
        self.assertTrue(rot)
        self.assertEqual(zahlen["kritisch"], 1)


class SemgrepTest(unittest.TestCase):
    def setUp(self):
        self.t = Temp()

    def daten(self, *treffer, errors=()):
        return self.t.datei("s.json", {"results": [
            {"check_id": c, "path": "p", "start": {"line": 1}, "extra": {"severity": g, "metadata": m}}
            for c, g, m in treffer], "errors": list(errors)})

    def test_eigene_error_regel_ist_rot(self):
        zahlen, rot, _ = auswerten.semgrep(self.daten(("tools.sicherheit.semgrep.archiv-shell-aufruf", "ERROR", {})))
        self.assertTrue(rot)
        self.assertEqual(zahlen["eigene Regeln ERROR"], 1)

    def test_regelwerk_zaehlt_nur_sicherheit_und_bleibt_gruen(self):
        zahlen, rot, _ = auswerten.semgrep(self.daten(
            ("java.lang.security.x", "ERROR", {"category": "security"}),
            ("java.lang.correctness.eqeq", "ERROR", {"category": "correctness"})))
        self.assertFalse(rot)
        self.assertEqual(zahlen["Regelwerk ERROR"], 1)

    def test_ladefehler_ist_rot(self):
        _, rot, _ = auswerten.semgrep(self.daten(errors=[{"type": "Rule parse error"}]))
        self.assertTrue(rot)


class SpotbugsTest(unittest.TestCase):
    def setUp(self):
        self.t = Temp()

    def xml(self, *raenge):
        bugs = "".join(f'<BugInstance type="T" rank="{r}" priority="2"><Class classname="a.B"/></BugInstance>'
                       for r in raenge)
        return self.t.datei("s.xml", f"<BugCollection>{bugs}</BugCollection>")

    def test_rang_fuenf_bleibt_gruen(self):
        zahlen, rot, _ = auswerten.spotbugs([self.xml(5, 12, 20)])
        self.assertFalse(rot)
        self.assertEqual((zahlen["Rang 5–9"], zahlen["Rang 10–14"], zahlen["Rang 15–20"]), (1, 1, 1))

    def test_rang_vier_ist_rot(self):
        _, rot, _ = auswerten.spotbugs([self.xml(4)])
        self.assertTrue(rot)


class AusnahmenTest(unittest.TestCase):
    def setUp(self):
        self.t = Temp()

    def test_vollstaendige_und_abgelaufene_ausnahme(self):
        datei = self.t.datei("o.toml", '[[IgnoredVulns]]\nid = "GHSA-test"\nignoreUntil = 2026-01-31T00:00:00Z\n'
                                       'reason = "Synthetischer Grund"\n')
        zahlen, rot, _ = auswerten.ausnahmen(datei, heute=datetime(2026, 12, 7, tzinfo=timezone.utc))
        self.assertFalse(rot)
        self.assertEqual(zahlen["abgelaufen"], 1)

    def test_ausnahme_ohne_ablaufdatum_ist_rot(self):
        datei = self.t.datei("o.toml", '[[IgnoredVulns]]\nid = "GHSA-test"\nreason = "Grund"\n')
        _, rot, _ = auswerten.ausnahmen(datei)
        self.assertTrue(rot)

    def test_ablage_im_repo_ist_gueltig(self):
        _, rot, _ = auswerten.ausnahmen(str(Path(__file__).resolve().parent / "osv-scanner.toml"))
        self.assertFalse(rot)


class AusgabeTest(unittest.TestCase):
    def test_ausgabe_nennt_keine_einzelheiten(self):
        t = Temp()
        ausgabe = io.StringIO()
        with mock.patch.dict(os.environ, {"GITHUB_STEP_SUMMARY": ""}), contextlib.redirect_stdout(ausgabe):
            code = auswerten.main(["abhaengigkeiten", t.datei("a.json", osv("7.5"))])
        self.assertEqual(code, 1)
        self.assertNotIn("beispiel", ausgabe.getvalue())
        self.assertNotIn("GHSA-test", ausgabe.getvalue())

    def test_details_in_actions_gesperrt(self):
        t = Temp()
        with mock.patch.dict(os.environ, {"GITHUB_ACTIONS": "true", "GITHUB_STEP_SUMMARY": ""}), \
                contextlib.redirect_stdout(io.StringIO()), self.assertRaises(SystemExit):
            auswerten.main(["abhaengigkeiten", t.datei("a.json", osv("1.0")), "--details"])


if __name__ == "__main__":
    unittest.main()

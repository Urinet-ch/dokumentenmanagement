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
    """Temporärer Ordner, den der Test am Ende aufräumt."""

    def __init__(self, test):
        self.dir = tempfile.TemporaryDirectory()
        test.addCleanup(self.dir.cleanup)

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
        self.t = Temp(self)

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

    def test_fehlende_quelle_oder_leeres_ergebnis_ist_rot(self):
        datei = self.t.datei("a.json", osv("5.0"))
        self.assertFalse(auswerten.abhaengigkeiten([datei], quellen=1)[1])
        self.assertTrue(auswerten.abhaengigkeiten([datei], quellen=2)[1])
        for leer in ({}, {"results": []}, {"results": [{"source": {"path": "x"}, "packages": []}]}):
            with self.subTest(leer):
                self.assertTrue(auswerten.abhaengigkeiten([self.t.datei("leer.json", leer)])[1])

    def test_kritischer_wert_in_zweiter_quelle_ist_rot(self):
        dateien = [self.t.datei("a.json", osv("3.0")), self.t.datei("b.json", osv("9.0"))]
        zahlen, rot, _ = auswerten.abhaengigkeiten(dateien, quellen=2)
        self.assertTrue(rot)
        self.assertEqual((zahlen["Quellen mit Paketen"], zahlen["kritisch"]), (2, 1))

    def test_fehlende_erwartete_quelle_ist_auch_ohne_meldung_rot(self):
        dateien = [self.t.datei("a.json", osv()), self.t.datei("b.json", {"results": []})]
        zahlen, rot, _ = auswerten.abhaengigkeiten(dateien, quellen=2)
        self.assertTrue(rot)
        self.assertEqual(zahlen["Quellen mit Paketen"], 1)


def image(*luecken, oekosystem="Debian:13", quelle="/x/image.tar"):
    """Synthetisches Image-Ergebnis; je Lücke (CVSS, {Ökosystem der Korrektur: korrigierte Version oder None})."""
    gruppen, liste = [], []
    for i, (cvss, korrekturen) in enumerate(luecken):
        kennung = f"DEBIAN-CVE-test-{i}"
        gruppen.append({"ids": [kennung], "max_severity": cvss})
        liste.append({"id": kennung, "affected": [
            {"package": {"ecosystem": oe, "name": "beispiel"},
             "ranges": [{"type": "ECOSYSTEM", "events": [{"introduced": "0"}] + ([{"fixed": v}] if v else [])}]}
            for oe, v in korrekturen.items()]})
    return {"results": [{"source": {"path": quelle}, "packages": [
        {"package": {"name": "beispiel", "version": "1.0-1", "ecosystem": oekosystem},
         "groups": gruppen, "vulnerabilities": liste}]}]}


class ImagesTest(unittest.TestCase):
    def setUp(self):
        self.t = Temp(self)

    def test_hoch_ohne_korrektur_bleibt_gruen(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(("9.8", {"Debian:13": None})))])
        self.assertFalse(rot)
        self.assertEqual(zahlen["kritisch"], 1)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur"], 1)

    def test_anzahl_ohne_korrektur_je_image(self):
        zahlen, rot, _ = auswerten.images([
            self.t.datei("image-db.json", image(("9.8", {"Debian:13": None}), ("7.0", {"Debian:13": None}))),
            self.t.datei("image-kc.json", image(("5.0", {"Debian:13": None})))])
        self.assertFalse(rot)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur, Image db"], 2)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur, Image kc"], 0)

    def test_hoch_mit_korrektur_ist_rot(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(("7.5", {"Debian:13": "1.0-2"})))])
        self.assertTrue(rot)
        self.assertEqual(zahlen["hoch/kritisch mit Korrektur"], 1)

    def test_korrektur_einer_anderen_debian_version_zaehlt_nicht(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(
            ("8.1", {"Debian:12": "0.9-1+deb12u1", "Debian:13": None, "Debian:14": "1.1-1"})))])
        self.assertFalse(rot)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur"], 1)

    def test_nur_andere_versionen_der_distribution_heisst_ohne_korrektur(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(
            ("7.0", {"Ubuntu:26.04:LTS": "2.0-1", "Ubuntu:Pro:24.04:LTS": "1.0-1+esm1"}), oekosystem="Ubuntu:24.04"))])
        self.assertFalse(rot)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur"], 1)

    def test_ohne_eintrag_der_distribution_gilt_als_korrigierbar(self):
        _, rot, _ = auswerten.images([self.t.datei("i.json", image(("7.0", {"GIT": None})))])
        self.assertTrue(rot)

    def test_ubuntu_lts_im_datensatz_passt_zum_installierten_paket(self):
        _, rot, _ = auswerten.images([self.t.datei("i.json", image(
            ("8.8", {"Ubuntu:24.04:LTS": "1.0-1ubuntu0.1"}), oekosystem="Ubuntu:24.04"))])
        self.assertTrue(rot)
        _, rot, _ = auswerten.images([self.t.datei("i.json", image(
            ("8.8", {"Ubuntu:24.04:LTS": None}), oekosystem="Ubuntu:24.04"))])
        self.assertFalse(rot)

    def test_python_paket_des_betriebssystems_zaehlt_getrennt(self):
        daten = image(("9.1", {"PyPI": "2.0"}), oekosystem="PyPI",
                      quelle="/usr/lib/python3/dist-packages/beispiel-1.0.dist-info/METADATA")
        daten["results"] += image(oekosystem="Ubuntu:24.04")["results"]
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", daten)])
        self.assertFalse(rot)
        self.assertEqual(zahlen["hoch/kritisch in Sprachpaketen des Betriebssystems"], 1)

    def test_python_paket_ausserhalb_des_betriebssystems_ist_rot(self):
        daten = image(("9.1", {"PyPI": "2.0"}), oekosystem="PyPI", quelle="/opt/app/lib/beispiel-1.0.dist-info/METADATA")
        daten["results"] += image(oekosystem="Ubuntu:24.04")["results"]
        self.assertTrue(auswerten.images([self.t.datei("i.json", daten)])[1])

    def test_mittel_mit_korrektur_bleibt_gruen(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(("5.0", {"Debian:13": "1.0-2"})))])
        self.assertFalse(rot)
        self.assertEqual(zahlen["mittel"], 1)

    def test_ohne_bewertung_mit_korrektur_je_image_bleibt_gruen(self):
        zahlen, rot, _ = auswerten.images([
            self.t.datei("image-db.json", image(("", {"Debian:13": "1.0-2"}), ("", {"Debian:13": None}))),
            self.t.datei("image-kc.json", image(("5.0", {"Debian:13": "1.0-2"})))])
        self.assertFalse(rot)
        self.assertEqual(zahlen["ohne Bewertung mit Korrektur, Image db"], 1)
        self.assertEqual(zahlen["ohne Bewertung mit Korrektur, Image kc"], 0)

    def test_image_ohne_gelesene_systempakete_ist_rot(self):
        gut = self.t.datei("image-db.json", image(("5.0", {"Debian:13": None})))
        self.assertFalse(auswerten.images([gut])[1])
        for leer in ({"results": []}, image(("5.0", {"Go": None}), oekosystem="Go")):
            with self.subTest(leer):
                zahlen, rot, _ = auswerten.images([gut, self.t.datei("image-kc.json", leer)])
                self.assertTrue(rot)
                self.assertEqual(zahlen["Images ohne gelesene Systempakete"], 1)

    def test_ausgabe_nennt_keine_einzelheiten(self):
        ausgabe = io.StringIO()
        with mock.patch.dict(os.environ, {"GITHUB_STEP_SUMMARY": ""}), contextlib.redirect_stdout(ausgabe):
            code = auswerten.main(["images", self.t.datei("i.json", image(("7.5", {"Debian:13": "1.0-2"})))])
        self.assertEqual(code, 1)
        for geheim in ("beispiel", "DEBIAN-CVE-test", "1.0-2", "Debian:13"):
            self.assertNotIn(geheim, ausgabe.getvalue())


class SemgrepTest(unittest.TestCase):
    def setUp(self):
        self.t = Temp(self)

    def daten(self, *treffer, errors=(), gelesen=("p",)):
        return self.t.datei("s.json", {"results": [
            {"check_id": c, "path": "p", "start": {"line": 1}, "extra": {"severity": g, "metadata": m}}
            for c, g, m in treffer], "errors": list(errors), "paths": {"scanned": list(gelesen)}})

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

    def test_ohne_gelesene_dateien_ist_rot(self):
        self.assertFalse(auswerten.semgrep(self.daten())[1])
        self.assertTrue(auswerten.semgrep(self.daten(gelesen=()))[1])


class SpotbugsTest(unittest.TestCase):
    def setUp(self):
        self.t = Temp(self)

    def xml(self, *raenge, plugin="com.h3xstream.findsecbugs", aktiv="true", klassen=1):
        bugs = "".join(f'<BugInstance type="T" rank="{r}" priority="2"><Class classname="a.B"/></BugInstance>'
                       for r in raenge)
        return self.t.datei("s.xml", f'<BugCollection><Project><Plugin id="{plugin}" enabled="{aktiv}"/></Project>'
                                       f'{bugs}<FindBugsSummary total_classes="{klassen}"/></BugCollection>')

    def test_rang_fuenf_bleibt_gruen(self):
        zahlen, rot, _ = auswerten.spotbugs([self.xml(5, 12, 20)])
        self.assertFalse(rot)
        self.assertEqual((zahlen["Rang 5–9"], zahlen["Rang 10–14"], zahlen["Rang 15–20"]), (1, 1, 1))

    def test_rang_vier_ist_rot(self):
        _, rot, _ = auswerten.spotbugs([self.xml(4)])
        self.assertTrue(rot)

    def test_ohne_findsecbugs_oder_ohne_klassen_ist_rot(self):
        self.assertFalse(auswerten.spotbugs([self.xml()])[1])
        for felder in ({"plugin": "anderes"}, {"aktiv": "false"}, {"klassen": 0}):
            with self.subTest(felder):
                self.assertTrue(auswerten.spotbugs([self.xml(**felder)])[1])


class AusnahmenTest(unittest.TestCase):
    def setUp(self):
        self.t = Temp(self)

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

    def ausnahme(self, bis="2027-03-01T00:00:00Z", davor="", zusatz=""):
        datei = self.t.datei("o.toml", f'{davor}\n[[IgnoredVulns]]\nid = "GHSA-test"\nignoreUntil = {bis}\n'
                                       f'reason = "Grund"\n{zusatz}\n')
        return auswerten.ausnahmen(datei, heute=datetime(2026, 12, 19, tzinfo=timezone.utc))[1]

    def test_andere_schluessel_sind_rot(self):
        self.assertFalse(self.ausnahme())
        for davor in ('[[PackageOverrides]]\nname = "beispiel"\nignore = true', 'ignoredvulns = []', 'GoVersionOverride = "1"'):
            with self.subTest(davor):
                self.assertTrue(self.ausnahme(davor=davor))
        self.assertTrue(self.ausnahme(zusatz='IgnoreUntil = 2099-01-01'))

    def test_ablaufdatum_hoechstens_90_tage_voraus(self):
        self.assertFalse(self.ausnahme("2027-03-19T00:00:00Z"))
        self.assertTrue(self.ausnahme("2027-03-19T00:00:01Z"))
        self.assertTrue(self.ausnahme("2027-04-01"))

    def test_ablaufdatum_muss_ein_datum_sein(self):
        self.assertFalse(self.ausnahme("2027-03-01"))
        for bis in ('"2027-03-01"', "20270301", "true", "07:30:00"):
            with self.subTest(bis):
                self.assertTrue(self.ausnahme(bis))

    def test_ablage_im_repo_ist_gueltig(self):
        _, rot, _ = auswerten.ausnahmen(str(Path(__file__).resolve().parent / "osv-scanner.toml"))
        self.assertFalse(rot)


class AusgabeTest(unittest.TestCase):
    def test_ausgabe_nennt_keine_einzelheiten(self):
        t = Temp(self)
        ausgabe = io.StringIO()
        with mock.patch.dict(os.environ, {"GITHUB_STEP_SUMMARY": ""}), contextlib.redirect_stdout(ausgabe):
            code = auswerten.main(["abhaengigkeiten", t.datei("a.json", osv("7.5"))])
        self.assertEqual(code, 1)
        self.assertNotIn("beispiel", ausgabe.getvalue())
        self.assertNotIn("GHSA-test", ausgabe.getvalue())

    def test_details_in_actions_gesperrt(self):
        t = Temp(self)
        with mock.patch.dict(os.environ, {"GITHUB_ACTIONS": "true", "GITHUB_STEP_SUMMARY": ""}), \
                contextlib.redirect_stdout(io.StringIO()), self.assertRaises(SystemExit):
            auswerten.main(["abhaengigkeiten", t.datei("a.json", osv("1.0")), "--details"])


if __name__ == "__main__":
    unittest.main()

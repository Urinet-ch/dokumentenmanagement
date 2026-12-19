"""Tests für auswerten.py (Spec 13, Req 4.1 bis 4.5). Nur synthetische Daten."""

import contextlib
import io
import json
import os
import sys
import tempfile
import unittest
from datetime import date, datetime, timezone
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
        self.t = Temp()

    def test_hoch_ohne_korrektur_und_ohne_ausnahme_ist_rot(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(("9.8", {"Debian:13": None})))])
        self.assertTrue(rot)
        self.assertEqual(zahlen["kritisch"], 1)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur, nicht angenommen"], 1)

    def test_hoch_mit_korrektur_ist_rot(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(("7.5", {"Debian:13": "1.0-2"})))])
        self.assertTrue(rot)
        self.assertEqual(zahlen["hoch/kritisch mit Korrektur"], 1)

    def test_korrektur_einer_anderen_debian_version_zaehlt_nicht(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(
            ("8.1", {"Debian:12": "0.9-1+deb12u1", "Debian:13": None, "Debian:14": "1.1-1"})))])
        self.assertTrue(rot)
        self.assertEqual(zahlen["hoch/kritisch mit Korrektur"], 0)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur, nicht angenommen"], 1)

    def test_nur_andere_versionen_der_distribution_heisst_ohne_korrektur(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(
            ("7.0", {"Ubuntu:26.04:LTS": "2.0-1", "Ubuntu:Pro:24.04:LTS": "1.0-1+esm1"}), oekosystem="Ubuntu:24.04"))])
        self.assertTrue(rot)
        self.assertEqual(zahlen["hoch/kritisch mit Korrektur"], 0)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur, nicht angenommen"], 1)

    def test_ohne_eintrag_der_distribution_gilt_als_korrigierbar(self):
        _, rot, _ = auswerten.images([self.t.datei("i.json", image(("7.0", {"GIT": None})))])
        self.assertTrue(rot)

    def test_ubuntu_lts_im_datensatz_passt_zum_installierten_paket(self):
        for version, erwartet in (("1.0-1ubuntu0.1", 1), (None, 0)):
            zahlen, _, _ = auswerten.images([self.t.datei("i.json", image(
                ("8.8", {"Ubuntu:24.04:LTS": version}), oekosystem="Ubuntu:24.04"))])
            self.assertEqual(zahlen["hoch/kritisch mit Korrektur"], erwartet)

    def test_python_paket_des_betriebssystems_zaehlt_getrennt(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(
            ("9.1", {"PyPI": "2.0"}), oekosystem="PyPI",
            quelle="/usr/lib/python3/dist-packages/beispiel-1.0.dist-info/METADATA"))])
        self.assertFalse(rot)
        self.assertEqual(zahlen["hoch/kritisch in Sprachpaketen des Betriebssystems"], 1)

    def test_python_paket_ausserhalb_des_betriebssystems_ist_rot(self):
        _, rot, _ = auswerten.images([self.t.datei("i.json", image(
            ("9.1", {"PyPI": "2.0"}), oekosystem="PyPI", quelle="/opt/app/lib/beispiel-1.0.dist-info/METADATA"))])
        self.assertTrue(rot)

    def test_mittel_mit_korrektur_bleibt_gruen(self):
        zahlen, rot, _ = auswerten.images([self.t.datei("i.json", image(("5.0", {"Debian:13": "1.0-2"})))])
        self.assertFalse(rot)
        self.assertEqual(zahlen["mittel"], 1)

    def test_ausgabe_nennt_keine_einzelheiten(self):
        ausgabe = io.StringIO()
        with mock.patch.dict(os.environ, {"GITHUB_STEP_SUMMARY": ""}), contextlib.redirect_stdout(ausgabe):
            code = auswerten.main(["images", self.t.datei("i.json", image(("7.5", {"Debian:13": "1.0-2"})))])
        self.assertEqual(code, 1)
        for geheim in ("beispiel", "DEBIAN-CVE-test", "1.0-2", "Debian:13"):
            self.assertNotIn(geheim, ausgabe.getvalue())


def ausnahme(**felder):
    e = {"image": "db", "paket": "beispiel", "id": "DEBIAN-CVE-test-0", "bis": "2027-03-31", "grund": "Grund"} | felder
    return "{ " + ", ".join(f"{k} = {v}" if k == "bis" else f'{k} = "{v}"' for k, v in e.items()) + " }"


class AusnahmenImagesTest(unittest.TestCase):
    """Eine Ausnahme deckt genau ein Image, ein Paket und eine Kennung; alles Übrige bleibt rot."""

    def setUp(self):
        self.t = Temp()

    def toml(self, *eintraege):
        return self.t.datei("a.toml", "ausnahmen = [\n" + "".join(f"  {e},\n" for e in eintraege) + "]\n")

    def lauf(self, *eintraege, daten=None, name="image-db.json", heute=date(2026, 12, 19)):
        datei = self.t.datei(name, daten or image(("9.8", {"Debian:13": None})))
        return auswerten.images([datei], self.toml(*eintraege), heute)

    def test_passende_ausnahme_ist_gruen(self):
        zahlen, rot, _ = self.lauf(ausnahme())
        self.assertFalse(rot)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur, befristet angenommen"], 1)
        self.assertEqual(zahlen["Ausnahmen ohne Treffer (entfernen)"], 0)

    def test_anderes_image_paket_oder_andere_kennung_ist_rot(self):
        for felder in ({"image": "kc"}, {"paket": "anderes"}, {"id": "DEBIAN-CVE-test-01"}):
            with self.subTest(felder):
                self.assertTrue(self.lauf(ausnahme(**felder))[1])
        self.assertTrue(self.lauf(ausnahme(), name="image-unbekannt.json")[1])

    def test_neue_meldung_neben_einer_angenommenen_ist_rot(self):
        zahlen, rot, _ = self.lauf(ausnahme(), daten=image(("9.8", {"Debian:13": None}), ("7.0", {"Debian:13": None})))
        self.assertTrue(rot)
        self.assertEqual(zahlen["hoch/kritisch ohne Korrektur, nicht angenommen"], 1)

    def test_neue_kennung_in_derselben_gruppe_ist_rot(self):
        daten = image(("9.8", {"Debian:13": None}))
        daten["results"][0]["packages"][0]["groups"][0]["ids"].append("DEBIAN-CVE-test-9")
        self.assertTrue(self.lauf(ausnahme(), daten=daten)[1])
        self.assertFalse(self.lauf(ausnahme(), ausnahme(id="DEBIAN-CVE-test-9"), daten=daten)[1])

    def test_ausnahme_gilt_nicht_mehr_wenn_es_eine_korrektur_gibt(self):
        self.assertTrue(self.lauf(ausnahme(), daten=image(("9.8", {"Debian:13": "1.0-2"})))[1])

    def test_ablaufdatum_gilt_bis_und_mit_dem_letzten_tag(self):
        self.assertFalse(self.lauf(ausnahme(), heute=date(2027, 3, 31))[1])
        self.assertTrue(self.lauf(ausnahme(), heute=date(2027, 4, 1))[1])

    def test_ausnahme_ohne_treffer_wird_gezaehlt(self):
        zahlen, _, _ = self.lauf(ausnahme(), ausnahme(id="DEBIAN-CVE-test-5"), ausnahme(image="kc"))
        self.assertEqual(zahlen["Ausnahmen ohne Treffer (entfernen)"], 1)

    def test_weite_unvollstaendige_oder_doppelte_eintraege_sind_ungueltig(self):
        for eintraege in ([ausnahme(id="*")], [ausnahme(id="DEBIAN-CVE-*")], [ausnahme(paket="*")], [ausnahme(paket="")],
                          [ausnahme(image="*")], [ausnahme(grund=" ")], [ausnahme(bis='"2027-03-31"')],
                          [ausnahme(), ausnahme()], [ausnahme().replace(", bis = 2027-03-31", "")],
                          [ausnahme(zusatz="x")]):
            with self.subTest(eintraege), self.assertRaises(ValueError):
                self.lauf(*eintraege)

    def test_ablage_im_repo_ist_gueltig_und_befristet(self):
        eintraege = auswerten.lade_ausnahmen_images(auswerten.AUSNAHMEN_IMAGES)
        self.assertTrue(all(bis <= date(2027, 3, 31) for bis in eintraege.values()))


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

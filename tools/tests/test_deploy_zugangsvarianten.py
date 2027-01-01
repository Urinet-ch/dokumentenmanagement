"""Spec 16, 53.7: Zugangsvarianten, Bundle-Compose und öffentliche Prüfung des Deploy-Workflows."""

import json
import os
import shutil
import subprocess
import tempfile
import textwrap
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = (ROOT / ".github/workflows/infomaniak-deploy.yml").read_text(encoding="utf-8")
DEPLOY = ROOT / "deploy/infomaniak"


def skript(name: str) -> str:
    schritt = WORKFLOW.split(f"      - name: {name}\n", 1)[1].split("\n      - ", 1)[0]
    return textwrap.dedent(schritt.split("        run: |\n", 1)[1]) + "\n"


class ZugangsvariantenTest(unittest.TestCase):
    def lauf(self, **werte):
        with tempfile.TemporaryDirectory() as temp:
            ausgabe = Path(temp) / "output"
            ausgabe.touch()
            env = {"PATH": os.environ["PATH"], "GITHUB_OUTPUT": str(ausgabe), **werte}
            ergebnis = subprocess.run(["bash", "-e", "-c", skript("Zugangsvarianten (Spec 16, 10.1 und 7.2)")],
                                      env=env, text=True, capture_output=True)
            return ergebnis, ausgabe.read_text()

    def test_ohne_variablen_bleibt_die_standardvariante(self):
        ergebnis, ausgabe = self.lauf()
        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertEqual("landsperre=ein\nanmeldung_nur_tailnet=aus\nnur_tailnet_notaus=aus\n", ausgabe)
        self.assertNotIn("::warning::", ergebnis.stdout)

    def test_notfallvariante_warnt(self):
        ergebnis, ausgabe = self.lauf(ARCHIV_LANDSPERRE="aus", ARCHIV_ANMELDUNG_NUR_TAILNET="ein")
        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertEqual("landsperre=aus\nanmeldung_nur_tailnet=ein\nnur_tailnet_notaus=aus\n", ausgabe)
        self.assertIn("::warning::Notfallvariante ARCHIV_LANDSPERRE=aus", ergebnis.stdout)
        self.assertIn("::notice::Anmelde-Host nur über den Tailnet-Weg", ergebnis.stdout)

    def test_notaus_wird_uebergeben_und_warnt(self):
        ergebnis, ausgabe = self.lauf(ARCHIV_NUR_TAILNET_NOTAUS="ein")
        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertEqual("landsperre=ein\nanmeldung_nur_tailnet=aus\nnur_tailnet_notaus=ein\n", ausgabe)
        self.assertIn("::warning::Notfallvariante ARCHIV_NUR_TAILNET_NOTAUS=ein", ergebnis.stdout)
        _, ausgabe = self.lauf(ARCHIV_NUR_TAILNET_NOTAUS="aus")
        self.assertIn("nur_tailnet_notaus=aus\n", ausgabe)

    def test_ungueltige_werte_brechen_ab_ohne_wert_zu_nennen(self):
        for name in ("ARCHIV_LANDSPERRE", "ARCHIV_ANMELDUNG_NUR_TAILNET", "ARCHIV_NUR_TAILNET_NOTAUS"):
            for wert in ("AUS", "nein", "aus\nX=1", "$(id)", " ein"):
                with self.subTest(name=name, wert=wert):
                    ergebnis, ausgabe = self.lauf(**{name: wert})
                    self.assertEqual(1, ergebnis.returncode)
                    self.assertEqual("", ausgabe)
                    self.assertIn(f"::error::{name} darf nur ein oder aus sein", ergebnis.stdout)
                    self.assertNotIn("X=1", ergebnis.stdout)
                    self.assertNotIn("$(id)", ergebnis.stdout)
                    self.assertNotIn("uid=", ergebnis.stdout)

    def test_werte_nur_ueber_env(self):
        zeilen = [z for z in WORKFLOW.splitlines() if "vars.ARCHIV_LANDSPERRE" in z
                  or "vars.ARCHIV_ANMELDUNG_NUR_TAILNET" in z
                  or "vars.ARCHIV_NUR_TAILNET_NOTAUS" in z or "secrets.ARCHIV_TAILNET_BEREICHE" in z]
        self.assertTrue(zeilen)
        for zeile in zeilen:
            self.assertRegex(zeile, r"^ +[A-Z_]+: \$\{\{ (vars|secrets)\.[A-Z_]+ \}\}$")
        self.assertNotIn("vars.ARCHIV_TAILNET_BEREICHE", WORKFLOW)


class BundleComposeTest(unittest.TestCase):
    """Der Ausschnitt «Bundle schnüren» bis zur .env: Overrides nur mit Variante, Werte nur in der .env."""

    def befehle(self):
        text = skript("Bundle schnüren")
        start = text.index("compose_dateien=(")
        ende = text.index("# Eine Datei je Secret")
        env_start = text.index("# deploy-app.sh der VPS liest ARCHIV_LANDSPERRE")
        env_ende = text.index("# Die Datenbank sieht")
        return "umask 077\nmkdir -p bundle\n" + text[start:ende] + text[env_start:env_ende]

    def lauf(self, ordner: Path, **werte):
        env = {"PATH": os.environ["PATH"], **werte}
        return subprocess.run(["bash", "-e", "-c", self.befehle()], cwd=ordner, env=env, text=True,
                              capture_output=True)

    def ordner(self, temp: str) -> Path:
        ordner = Path(temp)
        shutil.copytree(DEPLOY, ordner / "deploy/infomaniak")
        shutil.copytree(ROOT / "tools", ordner / "tools", ignore=shutil.ignore_patterns("__pycache__", "tests"))
        return ordner

    def test_standardvariante_kopiert_compose_unveraendert(self):
        with tempfile.TemporaryDirectory() as temp:
            ordner = self.ordner(temp)
            ergebnis = self.lauf(ordner, ZUGANG_LANDSPERRE="ein", ZUGANG_ANMELDUNG_NUR_TAILNET="aus")
            self.assertEqual(0, ergebnis.returncode, ergebnis.stderr)
            self.assertEqual((DEPLOY / "compose.yml").read_text(), (ordner / "bundle/compose.yml").read_text())
            self.assertFalse((ordner / "bundle/.env").exists())

    def test_notaus_steht_nur_im_notfall_in_der_env(self):
        for wert, erwartet in (("ein", "ARCHIV_NUR_TAILNET_NOTAUS=ein\n"), ("aus", None), ("", None)):
            with self.subTest(wert=wert), tempfile.TemporaryDirectory() as temp:
                ordner = self.ordner(temp)
                ergebnis = self.lauf(ordner, ZUGANG_LANDSPERRE="ein", ZUGANG_ANMELDUNG_NUR_TAILNET="aus",
                                     ZUGANG_NUR_TAILNET_NOTAUS=wert)
                self.assertEqual(0, ergebnis.returncode, ergebnis.stderr)
                self.assertEqual((DEPLOY / "compose.yml").read_text(), (ordner / "bundle/compose.yml").read_text())
                env = ordner / "bundle/.env"
                self.assertEqual(erwartet, env.read_text() if env.exists() else None)

    def test_ungueltige_tailnet_bereiche_brechen_ab(self):
        for wert in ("", "8.8.8.0/24", "100.64.0.0/10\nARCHIV_LANDSPERRE=aus", "${FREMD}"):
            with self.subTest(wert=wert), tempfile.TemporaryDirectory() as temp:
                ordner = self.ordner(temp)
                ergebnis = self.lauf(ordner, ZUGANG_LANDSPERRE="ein", ZUGANG_ANMELDUNG_NUR_TAILNET="ein",
                                     ARCHIV_TAILNET_BEREICHE=wert)
                self.assertNotEqual(0, ergebnis.returncode)
                self.assertFalse((ordner / "bundle/.env").exists())

    @unittest.skipUnless(shutil.which("docker"), "braucht Docker Compose")
    def test_varianten_entsprechen_den_overrides(self):
        dummy = {"ARCHIV_SFTP_ALLOWED_CIDRS": "192.0.2.0/24", "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE": "192.0.2.0/28",
                 "ARCHIV_WERKZEUGE_IMAGE": "archiv:werkzeuge-current", "ARCHIV_BASIS_URL": "https://beispiel.invalid",
                 "ARCHIV_TAILNET_BEREICHE": "100.64.0.0/10"}
        for landsperre, anmeldung, overrides, env_zeilen in (
                ("aus", "aus", ["compose.land-sperre-aus.yml"], ["ARCHIV_LANDSPERRE=aus"]),
                ("ein", "ein", ["compose.anmeldung-nur-tailnet.yml"], ["ARCHIV_TAILNET_BEREICHE=100.64.0.0/10"]),
                ("aus", "ein", ["compose.land-sperre-aus.yml", "compose.anmeldung-nur-tailnet.yml"],
                 ["ARCHIV_LANDSPERRE=aus", "ARCHIV_TAILNET_BEREICHE=100.64.0.0/10"])):
            with self.subTest(landsperre=landsperre, anmeldung=anmeldung), tempfile.TemporaryDirectory() as temp:
                ordner = self.ordner(temp)
                ergebnis = self.lauf(ordner, ZUGANG_LANDSPERRE=landsperre, ZUGANG_ANMELDUNG_NUR_TAILNET=anmeldung,
                                     ARCHIV_TAILNET_BEREICHE="100.64.0.0/10")
                self.assertEqual(0, ergebnis.returncode, ergebnis.stderr)
                self.assertEqual(env_zeilen, (ordner / "bundle/.env").read_text().splitlines())
                bundle = (ordner / "bundle/compose.yml").read_text()
                self.assertNotIn("100.64.0.0/10", bundle)

                def config(*dateien):
                    argumente = [a for d in dateien for a in ("-f", str(d))]
                    return json.loads(subprocess.run(
                        ["docker", "compose", "-p", "archiv", *argumente, "config", "--format", "json"],
                        env={**os.environ, **dummy}, check=True, text=True, capture_output=True).stdout)

                erwartet = config(DEPLOY / "compose.yml", *(DEPLOY / o for o in overrides))
                ist = config(ordner / "bundle/compose.yml")
                # Pfade löst Compose relativ zur Datei auf; verglichen werden Dienste und ihre Labels
                for dienst in erwartet["services"]:
                    self.assertEqual(erwartet["services"][dienst].get("labels"),
                                     ist["services"][dienst].get("labels"), dienst)
                self.assertEqual(sorted(erwartet["services"]), sorted(ist["services"]))


class OeffentlichePruefungTest(unittest.TestCase):
    ANTWORTEN_SCHWEIZ = {
        "/q/health/live": "200", "/.well-known/openid-configuration": "200", "/api/v1/api-tokens": "401",
        "/q/health/ready": "404", "/q/openapi": "404", "/admin/": "404",
    }

    def lauf(self, antworten, curl_fehler_bis=None, **werte):
        with tempfile.TemporaryDirectory() as temp:
            bin_ = Path(temp)
            (bin_ / "antworten.json").write_text(json.dumps(antworten))
            (bin_ / "curl-fehler.json").write_text(json.dumps(curl_fehler_bis or {}))
            (bin_ / "curl").write_text(textwrap.dedent(f"""\
                #!/usr/bin/env python3
                import json, sys
                from pathlib import Path
                from urllib.parse import urlsplit
                pfad = urlsplit(sys.argv[-1]).path
                antworten = json.loads(Path({str(bin_ / "antworten.json")!r}).read_text())
                fehler_bis = json.loads(Path({str(bin_ / "curl-fehler.json")!r}).read_text())
                zaehler_datei = Path({str(bin_ / "curl-aufrufe.json")!r})
                zaehler = json.loads(zaehler_datei.read_text()) if zaehler_datei.exists() else {{}}
                zaehler[pfad] = zaehler.get(pfad, 0) + 1
                zaehler_datei.write_text(json.dumps(zaehler))
                if zaehler[pfad] <= fehler_bis.get(pfad, 0):
                    print("000", end="")
                    sys.exit(7)
                if "/realms/master/" in pfad:
                    print(antworten.get("master", "404"), end="")
                else:
                    print(next((c for p, c in antworten.items() if pfad.endswith(p)), "000"), end="")
                """))
            (bin_ / "sleep").write_text("#!/bin/sh\nexit 0\n")
            for datei in ("curl", "sleep"):
                (bin_ / datei).chmod(0o755)
            env = {"PATH": f"{bin_}:{os.environ['PATH']}", "HOST_ARCHIV": "archiv.beispiel.invalid",
                   "HOST_AUTH": "auth.beispiel.invalid", "ZUGANG_LANDSPERRE": "ein",
                   "ZUGANG_ANMELDUNG_NUR_TAILNET": "aus", **werte}
            return subprocess.run(["bash", "-e", "-c", skript("Öffentliche Prüfung")], env=env, text=True,
                                  capture_output=True)

    def gesperrt(self):
        return {**{p: "403" for p in self.ANTWORTEN_SCHWEIZ}, "/q/health/live": "200", "master": "403"}

    def test_runner_im_ausland_403_ist_nur_hinweis(self):
        ergebnis = self.lauf(self.gesperrt())
        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertIn("::notice::5 öffentliche Prüfungen mit 403 beantwortet", ergebnis.stdout)
        self.assertNotIn("::error::", ergebnis.stdout)

    def test_runner_in_der_schweiz_prueft_wie_bisher(self):
        ergebnis = self.lauf(self.ANTWORTEN_SCHWEIZ)
        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertIn("::notice::Kein Archiv-Pfad lieferte dem Runner 403", ergebnis.stdout)

    def test_curl_fehler_wird_wiederholt_und_spaetere_antwort_akzeptiert(self):
        ergebnis = self.lauf(self.ANTWORTEN_SCHWEIZ, {"/q/health/live": 1})
        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertEqual(1, ergebnis.stderr.count("Abruf ohne Antwort (curl 7,"))
        self.assertIn("Prüfung erfolgreich: 401", ergebnis.stdout)
        self.assertNotIn("archiv.beispiel.invalid", ergebnis.stdout + ergebnis.stderr)
        self.assertNotIn("auth.beispiel.invalid", ergebnis.stdout + ergebnis.stderr)

    def test_erschoepfte_curl_versuche_melden_exit_code_ohne_adresse(self):
        ergebnis = self.lauf(self.ANTWORTEN_SCHWEIZ, {"/api/v1/api-tokens": 3})
        self.assertEqual(1, ergebnis.returncode)
        self.assertEqual(3, ergebnis.stderr.count("Abruf ohne Antwort (curl 7,"))
        self.assertIn("::error::Prüfung: 000, erwartet 401", ergebnis.stdout)
        self.assertNotIn("archiv.beispiel.invalid", ergebnis.stdout + ergebnis.stderr)
        self.assertNotIn("auth.beispiel.invalid", ergebnis.stdout + ergebnis.stderr)

    def test_oeffentlicher_interner_pfad_bleibt_fehler(self):
        ergebnis = self.lauf({**self.gesperrt(), "/q/openapi": "200"})
        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("::error::Prüfung: 200, erwartet 404", ergebnis.stdout)

    def test_liveness_bleibt_pflicht(self):
        ergebnis = self.lauf({**self.gesperrt(), "/q/health/live": "403"})
        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("::error::Öffentliche Prüfung liefert nach 5 Minuten nicht 200", ergebnis.stdout)

    def test_ohne_landsperre_ist_403_ein_fehler(self):
        ergebnis = self.lauf(self.gesperrt(), ZUGANG_LANDSPERRE="aus")
        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("::error::Öffentliche Prüfung liefert nach 5 Minuten nicht 200", ergebnis.stdout)
        ergebnis = self.lauf(self.ANTWORTEN_SCHWEIZ, ZUGANG_LANDSPERRE="aus")
        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertNotIn("::notice::", ergebnis.stdout)

    def test_anmeldung_nur_tailnet_erlaubt_403_am_anmelde_host(self):
        antworten = {**self.ANTWORTEN_SCHWEIZ, "/.well-known/openid-configuration": "403", "/admin/": "403",
                     "master": "403"}
        ergebnis = self.lauf(antworten, ZUGANG_LANDSPERRE="aus", ZUGANG_ANMELDUNG_NUR_TAILNET="ein")
        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        ergebnis = self.lauf({**antworten, "/api/v1/api-tokens": "403"}, ZUGANG_LANDSPERRE="aus",
                             ZUGANG_ANMELDUNG_NUR_TAILNET="ein")
        self.assertEqual(1, ergebnis.returncode)


if __name__ == "__main__":
    unittest.main()

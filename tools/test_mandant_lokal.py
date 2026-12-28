"""Tests für die Argumentbildung von tools/mandant-lokal.py."""

import importlib.util
import os
import shlex
import subprocess
import unittest
from contextlib import redirect_stderr
from io import StringIO
from pathlib import Path


PFAD = Path(__file__).with_name("mandant-lokal.py")
SPEZ = importlib.util.spec_from_file_location("mandant_lokal", PFAD)
assert SPEZ is not None and SPEZ.loader is not None
mandant_lokal = importlib.util.module_from_spec(SPEZ)
SPEZ.loader.exec_module(mandant_lokal)


class MandantLokalTest(unittest.TestCase):
    def test_jdk_und_quarkus_quotierung_erhaelt_alle_argumentwerte(self):
        erwartet = ["Zürich mit Platz", "O'Brian", 'Zitat "eins"', r"Pfad\Teil"]
        argumente = ["mandant", "anlegen", "probe", "--name", *erwartet]
        umgebung = os.environ.copy()
        umgebung["JDK_JAVA_OPTIONS"] = mandant_lokal.jdk_java_options(argumente)
        ergebnis = subprocess.run(
            ["jshell"],
            input='System.out.println("ARGUMENT-PROPERTY:" + System.getProperty("quarkus.args"));\n/exit\n',
            env=umgebung,
            text=True,
            capture_output=True,
            check=True,
        )
        zeile = next(
            zeile for zeile in ergebnis.stdout.splitlines()
            if "ARGUMENT-PROPERTY:" in zeile
        )
        self.assertEqual(argumente, shlex.split(zeile.split("ARGUMENT-PROPERTY:", 1)[1]))

    def test_bildet_anlegen_argumente_mit_namen_mit_leerzeichen_und_umlaut(self):
        aufruf = mandant_lokal.parser_erstellen().parse_args([
            "anlegen", "probe", "Zürich mit Platz",
            "--datenbank-konfiguration", "datenbank",
        ])

        self.assertEqual(
            ["mandant", "anlegen", "probe", "--name", "Zürich mit Platz"],
            mandant_lokal.quarkus_argumente(aufruf),
        )

    def test_bildet_einspielen_argumente_mit_person_und_bestaetigung(self):
        export = Path("konfiguration.json")
        aufruf = mandant_lokal.parser_erstellen().parse_args([
            "einspielen", "probe", str(export),
            "--wer", "Fabian Beispiel", "--bestaetigt", "archiv.ki.freigabe,archiv.art",
            "--datenbank-konfiguration", "datenbank",
        ])

        self.assertEqual(
            [
                "mandant", "konfiguration", "einspielen", "probe", str(export.resolve()),
                "--wer", "Fabian Beispiel", "--grund", "Prompt-Vorbereitung",
                "--bestaetigt", "archiv.ki.freigabe,archiv.art",
            ],
            mandant_lokal.quarkus_argumente(aufruf),
        )

    def test_einspielen_verlangt_ein_benanntes_wer(self):
        with redirect_stderr(StringIO()), self.assertRaises(SystemExit):
            mandant_lokal.parser_erstellen().parse_args([
                "einspielen", "probe", "konfiguration.json",
                "--datenbank-konfiguration", "datenbank",
            ])


if __name__ == "__main__":
    unittest.main()

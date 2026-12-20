"""Attrappentests für die lesende Docker-Zustandsprüfung."""

import io
import re
import subprocess
import unittest
from fractions import Fraction
from pathlib import Path
from unittest.mock import patch

from tools import ueberwachung_pruefen as wp


def antworten(aenderung=None):
    aktuell = {}

    def run(args, **kwargs):
        if args[1] == "ps":
            dienst = args[-1].split("=")[-1]
            aktuell["dienst"] = dienst
            ausgabe = "" if dienst == "migration" else "a" * 64
        else:
            dienst = aktuell["dienst"]
            mib, cpu = wp.DIENSTE[dienst]
            ausgabe = f"archiv {dienst} running healthy false {mib * 1024 * 1024} {int(cpu * 1000000000)} 0 0"
        if aenderung:
            ausgabe = aenderung(args, aktuell["dienst"], ausgabe)
        return subprocess.CompletedProcess(args, 0, ausgabe, "")
    return run


class UeberwachungPruefenTest(unittest.TestCase):
    def ausfuehren(self, mock):
        with patch("sys.argv", ["ueberwachung_pruefen.py"]), \
             patch.object(wp.subprocess, "run", side_effect=mock), \
             patch("sys.stdout", new_callable=io.StringIO) as out, \
             patch("sys.stderr", new_callable=io.StringIO) as err:
            code = wp.main()
            return code, out.getvalue(), err.getvalue()

    def test_fuenf_gesunde_dienste_und_nur_lesende_aufrufe(self):
        with patch("sys.argv", ["ueberwachung_pruefen.py"]), \
             patch.object(wp.subprocess, "run", side_effect=antworten()) as lauf, \
             patch("sys.stdout", new_callable=io.StringIO) as out:
            self.assertEqual(0, wp.main())
        self.assertEqual(5, out.getvalue().count(": OK"))
        self.assertTrue(all(call.args[0][1] in ("ps", "inspect") for call in lauf.call_args_list))
        migration = lauf.call_args_list[-1].args[0]
        self.assertEqual("ps", migration[1])
        self.assertIn("label=com.docker.compose.project=archiv", migration)
        self.assertIn("label=com.docker.compose.service=migration", migration)
        self.assertNotIn("-a", migration)
        self.assertNotIn("-aq", migration)

    def test_unerwartete_argumente_sind_fehler(self):
        with patch("sys.argv", ["ueberwachung_pruefen.py", "--help"]), \
             patch("sys.stderr", new_callable=io.StringIO):
            self.assertEqual(2, wp.main())

    def test_fehlender_oder_mehrfacher_container_ist_nicht_gruen(self):
        for ausgabe in ("", "a" * 64 + "\n" + "b" * 64):
            with self.subTest(ausgabe=ausgabe):
                mock = antworten(lambda args, dienst, text: ausgabe if args[1] == "ps" and dienst == "werkzeuge" else text)
                self.assertEqual(1, self.ausfuehren(mock)[0])

    def test_gesundheit_oom_und_limits(self):
        for alt, neu in (("healthy", "unhealthy"), ("healthy", "none"), ("running", "exited"),
                         ("false", "true"), ("1073741824", "1"), ("200000000", "0")):
            with self.subTest(neu=neu):
                mock = antworten(lambda args, dienst, text: text.replace(alt, neu)
                                 if args[1] == "inspect" and dienst == "api" else text)
                self.assertEqual(1, self.ausfuehren(mock)[0])

    def test_cpu_quota_und_ungueltige_antwort(self):
        mock = antworten(lambda args, dienst, text: text.replace("200000000 0 0", "0 100000 20000")
                         if args[1] == "inspect" and dienst == "api" else text)
        self.assertEqual(0, self.ausfuehren(mock)[0])
        mock = antworten(lambda args, dienst, text: "falsch" if args[1] == "inspect" else text)
        self.assertEqual(2, self.ausfuehren(mock)[0])

    def test_aktive_migration_ist_abweichung_ohne_container_id(self):
        for ids in ("a" * 64, "a" * 64 + "\n" + "b" * 64):
            with self.subTest(anzahl=len(ids.splitlines())):
                mock = antworten(lambda args, dienst, text: ids if dienst == "migration" else text)
                code, out, err = self.ausfuehren(mock)
                self.assertEqual(1, code)
                self.assertIn("migration: ABWEICHUNG", out)
                self.assertNotIn("a" * 64, out + err)

    def test_ungueltige_migrationsantwort_ist_unvollstaendige_pruefung(self):
        mock = antworten(lambda args, dienst, text: "ungueltig" if dienst == "migration" else text)
        code, out, err = self.ausfuehren(mock)
        self.assertEqual(2, code)
        self.assertNotIn("ungueltig", out + err)

    def test_fehlgeschlagene_migrationsabfrage_ist_unvollstaendig(self):
        run = antworten()

        def fehler(args, **kwargs):
            if args[-1] == "label=com.docker.compose.service=migration":
                return subprocess.CompletedProcess(args, 1, "", "details")
            return run(args, **kwargs)

        code, out, err = self.ausfuehren(fehler)
        self.assertEqual(2, code)
        self.assertNotIn("details", out + err)

    def test_docker_fehler_und_timeout_geben_keine_docker_details_aus(self):
        for fehler in (OSError("geheim"), subprocess.TimeoutExpired("docker", 30)):
            code, out, err = self.ausfuehren(fehler)
            self.assertEqual(2, code)
            self.assertNotIn("geheim", out + err)
        antwort = subprocess.CompletedProcess([], 1, "", "geheim")
        code, out, err = self.ausfuehren(lambda *args, **kwargs: antwort)
        self.assertEqual(2, code)
        self.assertNotIn("geheim", out + err)

    def test_sollwerte_stimmen_mit_compose_ueberein(self):
        compose = (Path(__file__).resolve().parents[1] / "deploy/infomaniak/compose.yml").read_text()
        for dienst, (mib, cpu) in wp.DIENSTE.items():
            with self.subTest(dienst=dienst):
                block = re.search(rf"(?ms)^  {dienst}:\n(.*?)(?=^  [a-z][a-z0-9_]*:|^networks:)", compose)
                self.assertIsNotNone(block)
                speicher = re.findall(r"(?m)^    mem_limit: (\d+)m\s*$", block.group(1))
                cpus = re.findall(r"(?m)^    cpus: ([0-9.]+)\s*$", block.group(1))
                self.assertEqual([str(mib)], speicher)
                self.assertEqual([cpu], [Fraction(wert) for wert in cpus])


if __name__ == "__main__":
    unittest.main()

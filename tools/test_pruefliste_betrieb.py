"""Synthetische Tests des lesenden Hilfswerkzeugs für die Prüfliste Betrieb."""

import io
import re
import subprocess
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

from tools import pruefliste_betrieb as pb

CHECKLISTE = Path(__file__).resolve().parents[1] / "docs/sicherheit/pruefliste-betrieb.md"


class PrueflisteBetriebTest(unittest.TestCase):
    def ausfuehren(self, antworten):
        with patch("sys.argv", ["pruefliste_betrieb.py"]), \
             patch.object(pb.subprocess, "run", side_effect=antworten) as aufrufe, \
             patch("sys.stdout", new_callable=io.StringIO) as ausgabe, \
             patch("sys.stderr", new_callable=io.StringIO) as fehler:
            code = pb.main()
            return code, ausgabe.getvalue(), fehler.getvalue(), aufrufe.call_args_list

    def test_jeder_checklistenpunkt_hat_eine_eindeutige_zuordnung(self):
        text = CHECKLISTE.read_text(encoding="utf-8")
        for kennung in (*pb.MANUELLE_PUNKTE, *(p[0] for p in pb.PRUEFUNGEN)):
            with self.subTest(kennung=kennung):
                self.assertEqual(1, text.count(f"| {kennung} |"))

        self.assertEqual(len(pb.MANUELLE_PUNKTE), len(set(pb.MANUELLE_PUNKTE)))
        for kennung in pb.MANUELLE_PUNKTE:
            titelkennung = f"Prüfschritt {kennung}" if kennung[0] in "ASE" else kennung
            with self.subTest(pruefschritt=kennung):
                self.assertIn(f"**{titelkennung}", text)
        checkbox_ids = re.findall(
            r"^- \[[ x]\] \*\*(?:Prüfschritt )?([A-Z0-9-]+)(?: \([^)]*\))?:\*\*",
            text,
            flags=re.MULTILINE,
        )
        self.assertEqual(set(pb.MANUELLE_PUNKTE), set(checkbox_ids))

    def test_ausgabe_zeigt_nur_status_und_neutrale_begruendung(self):
        sensibler_text = "secret host.invalid 203.0.113.8 Mailinhalt"
        codes = iter((0, 0))
        def fake_run(*args, **kwargs):
            return subprocess.CompletedProcess(args[0], next(codes), sensibler_text, sensibler_text)

        code, ausgabe, fehler, aufrufe = self.ausfuehren(fake_run)

        self.assertEqual(0, code)
        self.assertEqual("", fehler)
        self.assertIn("A05-SERVER OK", ausgabe)
        self.assertIn("P-B11-07-GITHUB OK", ausgabe)
        self.assertIn("A01 VON HAND", ausgabe)
        self.assertIn("B13-P9 VON HAND", ausgabe)
        for geheim in ("secret", "host.invalid", "203.0.113.8", "Mailinhalt"):
            self.assertNotIn(geheim, ausgabe + fehler)
        self.assertEqual(2, len(aufrufe))
        self.assertTrue(all(aufruf.kwargs["capture_output"] for aufruf in aufrufe))
        self.assertTrue(all(aufruf.kwargs["timeout"] == 120 for aufruf in aufrufe))
        self.assertTrue(all("compose" not in aufruf.args[0] for aufruf in aufrufe))

    def test_abweichungen_und_unvollstaendige_hilfspruefung_sind_nicht_gruen(self):
        codes = iter((1, 2))
        code, ausgabe, _, _ = self.ausfuehren(
            lambda *args, **kwargs: subprocess.CompletedProcess(args[0], next(codes), "private", "")
        )

        self.assertEqual(1, code)
        self.assertIn("A05-SERVER ABWEICHUNG", ausgabe)
        self.assertIn("P-B11-07-GITHUB ABWEICHUNG", ausgabe)
        self.assertNotIn("private", ausgabe)

    def test_ausfuehrungsfehler_werden_neutral_ausgegeben(self):
        code, ausgabe, _, _ = self.ausfuehren(OSError("secret host.invalid"))

        self.assertEqual(1, code)
        self.assertIn("A05-SERVER ABWEICHUNG", ausgabe)
        self.assertIn("P-B11-07-GITHUB ABWEICHUNG", ausgabe)
        self.assertNotIn("secret", ausgabe)
        self.assertNotIn("host.invalid", ausgabe)

    def test_argumente_werden_abgelehnt_ohne_hilfsprogramme_zu_starten(self):
        with patch("sys.argv", ["pruefliste_betrieb.py", "--help"]), \
             patch.object(pb.subprocess, "run") as aufruf, \
             patch("sys.stderr", new_callable=io.StringIO) as fehler:
            self.assertEqual(2, pb.main())
        aufruf.assert_not_called()
        self.assertIn("ohne Argumente", fehler.getvalue())


if __name__ == "__main__":
    unittest.main()

import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
from pathlib import Path
from unittest.mock import patch

from tools.pruefe_betriebsverweise import DOKUMENTE, main, pruefe_verweise


class BetriebsverweiseTest(unittest.TestCase):
    def test_betriebsdokumente_sind_erfasst(self):
        neu = (
            "docs/sicherheit/pruefliste-betrieb.md", "docs/betrieb/zap-baseline-staging.md",
            "docs/betrieb/go-no-go-18-12.md", "docs/betrieb/hypercare-erste-woche.md",
            "docs/betrieb/notfall.md",
        )
        for dokument in DOKUMENTE:
            self.schreiben(dokument, "`tools/fehlt.py`\n" if dokument in neu else "# Anleitung\n")
        befunde = pruefe_verweise(self.root)
        self.assertEqual(set(neu), {datei for datei, _, _, _ in befunde})

    def test_hypercare_verweise_und_skriptoptionen_werden_geprueft(self):
        dokument = "docs/betrieb/hypercare-erste-woche.md"
        self.assertIn(dokument, DOKUMENTE)
        self.schreiben("tools/rauchtest_go.py", 'parser.add_argument("--echt")\n')
        self.schreiben(dokument, "[Fehlt](fehlend.md)\npython3 tools/rauchtest_go.py --erfunden\n")
        befunde = pruefe_verweise(self.root, (dokument,))
        self.assertEqual(
            [(1, "fehlend.md"), (2, "tools/rauchtest_go.py --erfunden")],
            [(zeile, ziel) for _, zeile, ziel, _ in befunde],
        )

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.dokumente = ("docs/betrieb/anleitung.md",)

    def tearDown(self):
        self.temp.cleanup()

    def schreiben(self, pfad, text):
        datei = self.root / pfad
        datei.parent.mkdir(parents=True, exist_ok=True)
        datei.write_text(text, encoding="utf-8")

    def pruefen(self, text):
        self.schreiben(self.dokumente[0], text)
        return pruefe_verweise(self.root, self.dokumente)

    def test_pfade_module_optionen_und_anker(self):
        self.schreiben("tools/wechsel/start.py", 'parser.add_argument("--ziel")\n')
        self.schreiben(".github/workflows/ci.yml", "name: CI\n")
        self.schreiben("docs/ziel.md", "# Prüfung: Äpfel & Birnen\n# Prüfung: Äpfel & Birnen\n")
        befunde = self.pruefen(
            "`tools/wechsel/start.py` `.github/workflows/ci.yml`\n"
            "[Ziel](../ziel.md#prüfung-äpfel--birnen-1)\n"
            "python3 -m tools.wechsel.start \\\n  --ziel <pfad>\n"
            "`deploy/<umgebung>/compose.yml`\n"
        )
        self.assertEqual([], befunde)

    def test_fehlende_pfade_optionen_und_anker_mit_zeile(self):
        self.schreiben("tools/start.py", 'parser.add_argument("--ziel-lang", "--kein--ziel")\n')
        self.schreiben("docs/ziel.md", "# Vorhanden\n```\n# Versteckt\n```\n")
        befunde = self.pruefen(
            "`deploy/fehlt.yml` `.github/workflows/fehlt.yml`\n"
            "[Ziel](../ziel.md#versteckt)\n"
            "python3 tools/start.py \\\n  --ziel\n"
            "bash tools/fehlt.sh\n"
        )
        self.assertEqual(
            [(1, ".github/workflows/fehlt.yml"), (1, "deploy/fehlt.yml"),
             (2, "../ziel.md#versteckt"), (3, "tools/start.py --ziel"),
             (5, "tools/fehlt.sh")],
            [(zeile, ziel) for _, zeile, ziel, _ in befunde],
        )

    def test_externe_skriptpfade_nur_mit_begruendeter_ausnahme(self):
        befunde = self.pruefen(
            "bash /usr/local/sbin/probe-secrets\n"
            "bash /anderes/fehlt.sh\n"
        )
        self.assertEqual(1, len(befunde))
        self.assertIn("ausserhalb", befunde[0][3])

    def test_links_und_direkte_aufrufe_werden_geprueft(self):
        self.schreiben("tools/start.sh", 'echo "--echt"\n')
        self.schreiben("docs/ziel.md", "# Titel\n")
        self.schreiben("docs/betrieb/docs/lokal.md", "# Lokal\n")
        befunde = self.pruefen(
            "[Vorhanden](/docs/ziel.md#titel) [Lokal](docs/lokal.md#lokal) [Fehlt](../fehlt.md)\n"
            "tools/start.sh --echt --erfunden\n"
            "python3 tools\n"
        )
        self.assertEqual(
            [(1, "../fehlt.md"), (2, "tools/start.sh --erfunden"), (3, "tools")],
            [(zeile, ziel) for _, zeile, ziel, _ in befunde],
        )
        self.assertIn("keine Datei", befunde[-1][3])

    def test_anker_ohne_dateipfad_und_ueberschriftenkollisionen(self):
        self.schreiben("docs/ziel.md", "# Ziel\n")
        self.assertEqual([], self.pruefen(
            "# Titel\n# Titel-1\n# Titel\n"
            "[Lokal](#titel-2)\n\n"
            "Ein [Link](../ziel.md) &amp; Text\n"
            "=================================\n"
            "[Setext](#ein-link--text)\n"
        ))

    def test_fehlendes_dokument_ist_fehler(self):
        with self.assertRaises(FileNotFoundError):
            pruefe_verweise(self.root, self.dokumente)

    def test_cli_meldet_befunde_und_lesefehler(self):
        ausgabe = StringIO()
        with patch("tools.pruefe_betriebsverweise.pruefe_verweise",
                   return_value=[("docs/a.md", 3, "tools/fehlt.py", "fehlt")]), redirect_stdout(ausgabe):
            self.assertEqual(1, main())
        self.assertIn("docs/a.md:3: tools/fehlt.py", ausgabe.getvalue())

        fehler = StringIO()
        with patch("tools.pruefe_betriebsverweise.pruefe_verweise",
                   side_effect=OSError("nicht lesbar")), redirect_stderr(fehler):
            self.assertEqual(2, main())
        self.assertIn("nicht lesbar", fehler.getvalue())


if __name__ == "__main__":
    unittest.main()

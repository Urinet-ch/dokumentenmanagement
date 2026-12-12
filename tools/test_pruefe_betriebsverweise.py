import tempfile
import unittest
from pathlib import Path

from tools.pruefe_betriebsverweise import pruefe_verweise


class BetriebsverweiseTest(unittest.TestCase):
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
        self.schreiben("tools/start.py", 'parser.add_argument("--ziel-lang")\n')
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


if __name__ == "__main__":
    unittest.main()

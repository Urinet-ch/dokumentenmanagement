"""Tests für die Prüfung der Anforderungs- und Aufgabenverweise."""

import tempfile
import unittest
from pathlib import Path

from tools.pruefe_anforderungsverweise import pruefe_verweise


class AnforderungsverweiseBestandTest(unittest.TestCase):
    def test_verweise_im_repo(self):
        befunde = pruefe_verweise()
        self.assertEqual([], befunde, "\n".join(befunde))


class AnforderungsverweiseTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self._spec("01-kern", {1: 2, 16: 1}, ["5.5"])
        self._spec("02-chat", {3: 1}, ["7.1", "7.2b"])

    def _spec(self, name, anforderungen, aufgaben):
        ordner = self.root / ".kiro/specs" / name
        ordner.mkdir(parents=True)
        zeilen = []
        for anforderung, anzahl in anforderungen.items():
            zeilen.append(f"### Requirement {anforderung}: Probe")
            zeilen += [f"{nummer}. Das Archiv SOLL proben." for nummer in range(1, anzahl + 1)]
        (ordner / "requirements.md").write_text("\n".join(zeilen), encoding="utf-8")
        (ordner / "tasks.md").write_text(
            "\n".join(f"- [x] {aufgabe} Probe" for aufgabe in aufgaben), encoding="utf-8")

    def _befunde(self, name, text):
        datei = self.root / "backend" / name
        datei.parent.mkdir(exist_ok=True)
        datei.write_text(text, encoding="utf-8")
        return pruefe_verweise(self.root)

    def test_vorhandene_verweise_ohne_befund(self):
        self.assertEqual([], self._befunde(
            "Probe.java", "// Spec 01, Req 1.2; Req 16.1; Spec 02, Aufgabe 7.1; Aufgabe 5.5\n"))

    def test_buchstabe_bezeichnet_teil_einer_vorhandenen_aufgabe(self):
        self.assertEqual([], self._befunde(
            "Probe.java", "// Spec 02, Aufgabe 7.1a; Aufgabe 5.5b; Spec 02, Aufgabe 7.2b\n"))

    def test_buchstabe_macht_fehlende_aufgabe_nicht_gueltig(self):
        # Nummern eingesetzt, damit die Prüfung des Repos diese Beispiele nicht selbst als Verweise liest
        fehlt, andere_spec = "9.9a", "5.5b"
        self.assertEqual(
            [f"backend/Probe.java:1: Aufgabe {fehlt} existiert in keiner Spec",
             f"backend/Probe.java:2: Aufgabe {andere_spec} existiert nicht in Spec 02"],
            self._befunde("Probe.java", f"// Aufgabe {fehlt}\n// Spec 02, Aufgabe {andere_spec}\n"))

    def test_fehlende_und_falsch_zugeordnete_anforderung(self):
        self.assertEqual(
            ["backend/Probe.java:1: Req 1.3 existiert in keiner Spec",
             "backend/Probe.java:2: Req 16.1 existiert nicht in Spec 02"],
            self._befunde("Probe.java", "// Req 1.3\n// Spec 02, Req 16.1\n"))

    def test_feature_tags_gelten_fuer_die_spec_der_datei(self):
        self.assertEqual(
            ["backend/probe.feature:3: Req 1.1 existiert nicht in Spec 02"],
            self._befunde("probe.feature", "@spec-02\n@req-3.1\n@req-1.1\n"))
        self.assertEqual(
            ["backend/probe.feature:1: @req-3.1 braucht genau ein @spec-NN"],
            self._befunde("probe.feature", "@req-3.1\n"))

    def test_java_zeichenketten_sind_keine_verweise(self):
        self.assertEqual([], self._befunde(
            "Probe.java", 'String a = "@req-9.9";\nString b = """\n    @req-9.8\n    """;\n'))

    def test_repo_unter_generiertem_ordner_wird_trotzdem_geprueft(self):
        self.root = self.root / "dist" / "repo"
        self._spec("01-kern", {1: 1}, [])
        self.assertEqual(
            ["backend/Probe.java:1: Req 1.2 existiert in keiner Spec"],
            self._befunde("Probe.java", "// Req 1.2\n"))

    def test_generierte_ordner_im_repo_werden_weiterhin_ausgelassen(self):
        datei = self.root / "backend" / "dist" / "Probe.java"
        datei.parent.mkdir(parents=True)
        datei.write_text("// Req 9.9\n", encoding="utf-8")
        self.assertEqual([], pruefe_verweise(self.root))


if __name__ == "__main__":
    unittest.main()

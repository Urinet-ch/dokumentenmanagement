"""Prüft den Logauszug von .github/workflows/ci-fehler.yml mit einem Stub für gh (keine Netzzugriffe)."""
import os
import re
import subprocess
import tempfile
import textwrap
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = (ROOT / ".github/workflows/ci-fehler.yml").read_text(encoding="utf-8")
STUB = """#!/usr/bin/env bash
case "$*" in
  *--log-failed*) cat "$LOG"; exit "${LOG_EXIT:-0}" ;;
  *workflowName*) echo CI ;;
  *"--json url"*) echo https://example.invalid/lauf ;;
esac
"""


class CiFehlerTest(unittest.TestCase):
    def bericht(self, log, log_exit=0):
        with tempfile.TemporaryDirectory() as temp:
            ordner = Path(temp)
            (ordner / "gh").write_text(STUB, encoding="utf-8")
            (ordner / "gh").chmod(0o700)
            (ordner / "log.txt").write_text(log, encoding="utf-8")
            skript = textwrap.dedent(WORKFLOW.split("        run: |\n", 1)[1])
            env = dict(os.environ, PATH=f"{ordner}:{os.environ['PATH']}", LOG=str(ordner / "log.txt"), RUN_ID="1",
                       LOG_EXIT=str(log_exit))
            subprocess.run(["bash", "-e", "-c", skript], cwd=ordner, env=env, check=True, capture_output=True)
            return (ordner / "body.md").read_text(encoding="utf-8").splitlines()

    def test_logauszug_bleibt_ein_einziger_codeblock(self):
        zeilen = ["erste", "```", "````text", "  ```", "Text mit `Code`", "~~~", "letzte"]
        bericht = self.bericht("".join(f"job\tschritt\t{zeile}\n" for zeile in zeilen))
        zaeune = [i for i, zeile in enumerate(bericht) if "`" in zeile]
        self.assertEqual([2, len(bericht) - 1], zaeune)
        self.assertEqual(["```", "```"], [bericht[i] for i in zaeune])
        self.assertEqual(["erste", "'''", "''''text", "  '''", "Text mit 'Code'", "~~~", "letzte"], bericht[3:-1])

    def test_ohne_logs_steht_ein_hinweis_im_codeblock(self):
        self.assertEqual(["```", "(keine Logs)", "```"], self.bericht("", log_exit=1)[2:])

    def test_auszug_bleibt_auf_60_zeilen_und_300_zeichen_begrenzt(self):
        bericht = self.bericht("".join(f"job\tschritt\t{i} {'x' * 400}\n" for i in range(100)))
        self.assertEqual(60, len(bericht[3:-1]))
        self.assertTrue(all(len(zeile) == 300 for zeile in bericht[3:-1]))

    def test_nur_eigene_laeufe_von_main(self):
        bedingung = re.search(r"    if: >-\n(.*?)    runs-on:", WORKFLOW, re.DOTALL).group(1)
        self.assertIn("github.event.workflow_run.head_repository.full_name == github.repository", bedingung)
        self.assertIn("""fromJSON('["push", "schedule", "workflow_dispatch"]')""", bedingung)


if __name__ == "__main__":
    unittest.main()

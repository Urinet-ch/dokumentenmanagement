"""Tests für .github/scripts/pruefe-speicherbudget.py (Req 16.24).

Aufruf: python3 -m unittest tools/test_pruefe_speicherbudget.py
"""

from __future__ import annotations

import json
import subprocess
import sys
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / ".github" / "scripts" / "pruefe-speicherbudget.py"


class SpeicherbudgetTest(unittest.TestCase):

    def pruefen(self, dienste: dict) -> subprocess.CompletedProcess:
        return subprocess.run(
            [sys.executable, str(SCRIPT), "1024", "2.0"],
            input=json.dumps({"services": dienste}),
            text=True,
            capture_output=True,
            check=False,
        )

    def test_probe_ueber_mem_limit_ist_rot(self):
        ergebnis = self.pruefen({
            "api": {"mem_limit": 1025 * 1024 * 1024, "cpus": 1.0},
            "sftp": {"mem_limit": 96 * 1024 * 1024, "cpus": 0.1},
        })

        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("Zielhosts", ergebnis.stdout)

    def test_probe_ueber_cpu_budget_ist_rot(self):
        ergebnis = self.pruefen({
            "api": {"mem_limit": 1024 * 1024 * 1024, "cpus": 2.1},
            "sftp": {"mem_limit": 96 * 1024 * 1024, "cpus": 0.1},
        })

        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("Zielhosts", ergebnis.stdout)

    def test_sftp_e11_limits_liegen_im_budget(self):
        ergebnis = subprocess.run(
            [sys.executable, str(SCRIPT), "2144", "1.6"],
            input=json.dumps({
                "services": {
                    "api": {"mem_limit": 1024 * 1024 * 1024, "cpus": 0.6},
                    "db": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.3},
                    "kc": {"mem_limit": 768 * 1024 * 1024, "cpus": 0.6},
                    "sftp": {"mem_limit": 96 * 1024 * 1024, "cpus": 0.1},
                },
            }),
            text=True,
            capture_output=True,
            check=False,
        )

        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertIn("sftp: 96 MiB, 0.1 CPU", ergebnis.stdout)
        self.assertIn("2144 MiB (Budget 2144), 1.6 CPU (Budget 1.6)", ergebnis.stdout)

    def test_sftp_abweichende_e11_limits_sind_rot(self):
        ergebnis = subprocess.run(
            [sys.executable, str(SCRIPT), "2144", "1.6"],
            input=json.dumps({"services": {
                "sftp": {"mem_limit": 95 * 1024 * 1024, "cpus": 0.1},
            }}),
            text=True,
            capture_output=True,
            check=False,
        )

        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("Dienst sftp muss nach E11 genau 96 MiB und 0.1 CPU erhalten.", ergebnis.stdout)

    def test_restore_probe_ohne_sftp_bleibt_zulaessig(self):
        ergebnis = self.pruefen({
            "api": {"mem_limit": 300 * 1024 * 1024, "cpus": 0.5},
            "db": {"mem_limit": 128 * 1024 * 1024, "cpus": 0.5},
            "kc": {"mem_limit": 340 * 1024 * 1024, "cpus": 0.5},
            "worker": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.5},
        })

        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertIn("1024 MiB (Budget 1024), 2.0 CPU (Budget 2.0)", ergebnis.stdout)


if __name__ == "__main__":
    unittest.main()

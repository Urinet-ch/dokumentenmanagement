"""Tests für .github/scripts/pruefe-speicherbudget.py (Req 16.24).

Aufruf: python3 -m unittest tools/test_pruefe_speicherbudget.py
"""

from __future__ import annotations

import json
import subprocess
import sys
import unittest
from pathlib import Path

from tools.test_ueberwachung_pruefen import UeberwachungPruefenTest  # noqa: F401 – auch Sollwerte gegen Compose prüfen

SCRIPT = Path(__file__).resolve().parents[1] / ".github" / "scripts" / "pruefe-speicherbudget.py"


class SpeicherbudgetTest(unittest.TestCase):

    def pruefen(self, dienste: dict, name: str | None = None,
                budget_mib: int = 1024, budget_cpus: float = 2.0) -> subprocess.CompletedProcess:
        compose = {"services": dienste}
        if name is not None:
            compose["name"] = name
        return subprocess.run(
            [sys.executable, str(SCRIPT), str(budget_mib), str(budget_cpus)],
            input=json.dumps(compose),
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

    def test_werkzeugdienst_1g_haelt_budgetgenau_ein_und_wachstum_ist_rot(self):
        dienste = {
            "api": {
                "mem_limit": 1024 * 1024 * 1024, "cpus": 0.2,
                "depends_on": {"migration": {"condition": "service_completed_successfully"}},
            },
            "migration": {"mem_limit": 1024 * 1024 * 1024, "cpus": 0.2},
            "werkzeuge": {"mem_limit": 1024 * 1024 * 1024, "cpus": 0.5},
            "db": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.3},
            "kc": {"mem_limit": 640 * 1024 * 1024, "cpus": 0.6},
            "sftp": {"mem_limit": 96 * 1024 * 1024, "cpus": 0.1},
        }
        ergebnis = self.pruefen(dienste, budget_mib=3040, budget_cpus=1.7)
        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertIn("Deklarierte Summe (nicht gleichzeitig): 4064 MiB, 1.9 CPU", ergebnis.stdout)
        self.assertIn("3040 MiB (Budget 3040), 1.7 CPU (Budget 1.7)", ergebnis.stdout)
        self.assertEqual(1, self.pruefen(dienste, budget_mib=3039, budget_cpus=1.7).returncode)
        self.assertEqual(1, self.pruefen(dienste, budget_mib=3040, budget_cpus=1.6).returncode)
        dienste["werkzeuge"]["cpus"] = 0.51
        self.assertEqual(1, self.pruefen(dienste, budget_mib=3040, budget_cpus=1.7).returncode)
        dienste["werkzeuge"]["cpus"] = 0.5
        dienste["werkzeuge"]["mem_limit"] += 1024 * 1024
        self.assertEqual(1, self.pruefen(dienste, budget_mib=3040, budget_cpus=1.7).returncode)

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

    def test_api_und_migration_berechnen_spitzenwert_aus_geordneter_startphase(self):
        ergebnis = self.pruefen({
            "api": {
                "mem_limit": 1024 * 1024 * 1024, "cpus": 0.6,
                "depends_on": {"migration": {"condition": "service_completed_successfully"}},
            },
            "migration": {"mem_limit": 1024 * 1024 * 1024, "cpus": 0.6},
            "db": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.3},
            "kc": {"mem_limit": 768 * 1024 * 1024, "cpus": 0.6},
            "sftp": {"mem_limit": 96 * 1024 * 1024, "cpus": 0.1},
        }, budget_mib=2144, budget_cpus=1.6)

        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertIn("Deklarierte Summe (nicht gleichzeitig): 3168 MiB, 2.2 CPU", ergebnis.stdout)
        self.assertIn("Geordnete Startphase: höchstens 2144 MiB, 1.6 CPU", ergebnis.stdout)
        self.assertIn("Budgetierter Spitzenwert: 2144 MiB (Budget 2144), 1.6 CPU (Budget 1.6)", ergebnis.stdout)

    def test_api_ohne_erfolgreiche_migrationsabhaengigkeit_nutzt_rohsumme_und_ist_rot(self):
        ergebnis = self.pruefen({
            "api": {"mem_limit": 1024 * 1024 * 1024, "cpus": 0.6},
            "migration": {"mem_limit": 1024 * 1024 * 1024, "cpus": 0.6},
            "db": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.3},
            "kc": {"mem_limit": 768 * 1024 * 1024, "cpus": 0.6},
            "sftp": {"mem_limit": 96 * 1024 * 1024, "cpus": 0.1},
        }, budget_mib=2144, budget_cpus=1.6)

        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("API muss auf den erfolgreichen Abschluss der Migration warten.", ergebnis.stdout)
        self.assertIn("3168 MiB (Budget 2144)", ergebnis.stdout)

    def test_restore_probe_ohne_sftp_bleibt_zulaessig(self):
        ergebnis = self.pruefen({
            "api": {"mem_limit": 300 * 1024 * 1024, "cpus": 0.5},
            "db": {"mem_limit": 128 * 1024 * 1024, "cpus": 0.5},
            "kc": {"mem_limit": 340 * 1024 * 1024, "cpus": 0.5},
            "worker": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.5},
        })

        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertIn("1024 MiB (Budget 1024), 2.0 CPU (Budget 2.0)", ergebnis.stdout)

    def test_restore_probe_prueft_maximale_gleichzeitige_phase_statt_deklarierte_summe(self):
        dienste = {
            "api": {"mem_limit": 320 * 1024 * 1024, "cpus": 0.05},
            "db": {"mem_limit": 128 * 1024 * 1024, "cpus": 0.05},
            "kc": {"mem_limit": 384 * 1024 * 1024, "cpus": 0.05},
            "realm-import": {"mem_limit": 384 * 1024 * 1024, "cpus": 0.15},
            "restore": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.05},
            "restore-auth": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.05},
            "restore-vorbereitung": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.05},
            "restore-db": {"mem_limit": 128 * 1024 * 1024, "cpus": 0.1},
        }

        ergebnis = self.pruefen(dienste, "archiv-probe", 1792, 2.0)

        self.assertEqual(0, ergebnis.returncode, ergebnis.stdout)
        self.assertIn("Deklarierte Summe (nicht gleichzeitig): 2112 MiB, 0.55 CPU", ergebnis.stdout)
        self.assertIn("Probe-Maximum gleichzeitig: 1088 MiB, 0.20 CPU", ergebnis.stdout)

    def test_restore_probe_ueberschreitung_der_phasenlimits_ist_rot(self):
        dienste = {
            "api": {"mem_limit": 384 * 1024 * 1024, "cpus": 0.2},
            "db": {"mem_limit": 128 * 1024 * 1024, "cpus": 0.1},
            "kc": {"mem_limit": 384 * 1024 * 1024, "cpus": 0.2},
            "realm-import": {"mem_limit": 384 * 1024 * 1024, "cpus": 0.2},
            "restore": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.3},
            "restore-auth": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.1},
            "restore-vorbereitung": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.05},
            "restore-db": {"mem_limit": 128 * 1024 * 1024, "cpus": 0.1},
        }

        ergebnis = self.pruefen(dienste, "archiv-probe", 1792, 2.0)

        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("überschreiten den Anteil der Produktions-api", ergebnis.stdout)

    def test_restore_probe_ungepruefter_zusatzdienst_ist_rot(self):
        dienste = {
            "api": {"mem_limit": 320 * 1024 * 1024, "cpus": 0.1},
            "db": {"mem_limit": 128 * 1024 * 1024, "cpus": 0.1},
            "kc": {"mem_limit": 384 * 1024 * 1024, "cpus": 0.2},
            "realm-import": {"mem_limit": 384 * 1024 * 1024, "cpus": 0.2},
            "restore": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.2},
            "restore-auth": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.1},
            "restore-vorbereitung": {"mem_limit": 256 * 1024 * 1024, "cpus": 0.05},
            "restore-db": {"mem_limit": 128 * 1024 * 1024, "cpus": 0.1},
            "weiterer-dienst": {"mem_limit": 1, "cpus": 0.01},
        }

        ergebnis = self.pruefen(dienste, "archiv-probe", 1792, 2.0)

        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("entsprechen nicht den geprüften Budgetphasen", ergebnis.stdout)


if __name__ == "__main__":
    unittest.main()

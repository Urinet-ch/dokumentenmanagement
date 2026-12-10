import os
import subprocess
import sys
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
PROBE = ROOT / "tools/deploy_compose_probe.py"


class DeployComposeProbeTest(unittest.TestCase):
    def test_skript_ist_aufrufbar(self):
        result = subprocess.run(
            [sys.executable, str(PROBE), "--help"],
            cwd=ROOT,
            check=False,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            timeout=10,
        )
        self.assertEqual(0, result.returncode, result.stdout)
        self.assertIn("Wegwerf-Daten", result.stdout)

    @unittest.skipUnless(
        os.environ.get("ARCHIV_DEPLOY_COMPOSE_PROBE") == "1",
        "Explizite Docker-Deploy-Probe; im CI-Schritt ARCHIV_DEPLOY_COMPOSE_PROBE=1 setzen.",
    )
    def test_deploy_compose_mit_vorversions_upgrade(self):
        subprocess.run([sys.executable, str(PROBE)], cwd=ROOT, check=True, timeout=9000)


if __name__ == "__main__":
    unittest.main()

import os
import re
import shutil
import subprocess
import tempfile
import textwrap
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = Path(".github/workflows/infomaniak-deploy.yml")
PATCH = ROOT / "docs/betrieb/deploy-log-maskierung-workflow.diff"


class DeployLogMaskierungTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        target = self.root / WORKFLOW
        target.parent.mkdir(parents=True)
        shutil.copy2(ROOT / WORKFLOW, target)
        subprocess.run(["git", "apply", str(PATCH)], cwd=self.root, check=True, capture_output=True)
        self.workflow = target.read_text(encoding="utf-8")
        match = re.search(
            r"      - name: Deploy-Log-Maskierung\n        env:\n.*?        run: \|\n(.*?)\n      - uses:",
            self.workflow,
            re.DOTALL,
        )
        self.assertIsNotNone(match)
        self.script = textwrap.dedent(match.group(1)) + "\n"

    def test_maskiert_operating_values_zeilenweise_ohne_api_aufruf(self):
        env = os.environ.copy()
        env.update({
            "HOST_ARCHIV": "archive.example.invalid",
            "HOST_AUTH": "auth.example.invalid",
            "INFOMANIAK_HOST": "deploy.example.invalid",
            "KNOWN_HOSTS": "alias.example.invalid ssh-rsa key%value\nsecond.example.invalid ssh-ed25519 key2",
            "ANDERE_APPS": "https://health.example.invalid/check https://health2.example.invalid/",
            "ARCHIV_ALARM_EMPFAENGER_URINET": "alerts@example.invalid",
            "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE": "192.0.2.0/24, 2001:db8::/32",
            "ARCHIV_SFTP_ALLOWED_CIDRS": "198.51.100.0/24",
            "SSH_KEY": "private-key-line-one\nprivate-key-line-two",
            "ARCHIV_DB_POSTGRES": "synthetic-secret",
            "SECRET_DATEINAMEN": "archiv_db_postgres\narchiv_db_owner_scram",
        })
        result = subprocess.run(
            ["bash", "-e", "-o", "pipefail"],
            input=self.script,
            cwd=self.root,
            env=env,
            text=True,
            capture_output=True,
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        for value in (
            "archive.example.invalid",
            "auth.example.invalid",
            "deploy.example.invalid",
            "alias.example.invalid",
            "key%25value",
            "second.example.invalid",
            "https://health.example.invalid/check",
            "https://health2.example.invalid/",
            "alerts@example.invalid",
            "192.0.2.0/24",
            "2001:db8::/32",
            "198.51.100.0/24",
            "private-key-line-one",
            "private-key-line-two",
            "synthetic-secret",
            "archiv_db_owner_scram",
        ):
            self.assertIn(f"::add-mask::{value}\n", result.stdout)
        self.assertTrue(all(line.startswith("::add-mask::") for line in result.stdout.splitlines()))
        self.assertNotIn("GITHUB_API_URL", self.script)
        self.assertNotIn("urllib", self.script)

    def test_maskierungsstep_steht_vor_ausgaben_und_bundle_listing_ist_gezaehlt(self):
        self.assertLess(
            self.workflow.index("- name: Deploy-Log-Maskierung"),
            self.workflow.index("- uses: actions/checkout"),
        )
        self.assertIn('echo "22 Secret-Dateien geschrieben"', self.workflow)
        self.assertNotIn("ls bundle bundle/secrets", self.workflow)
        self.assertNotIn("set -x", self.workflow)
        self.assertIn('echo "Prüfung erfolgreich."', self.workflow)
        self.assertNotIn('echo "ok: $url"', self.workflow)


if __name__ == "__main__":
    unittest.main()

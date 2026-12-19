import base64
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


class DeployLogMaskierungTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        target = self.root / WORKFLOW
        target.parent.mkdir(parents=True)
        shutil.copy2(ROOT / WORKFLOW, target)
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

    def test_workflow_uebergibt_scan_mapping_und_prueft_schluesselbenutzer(self):
        workflow = self.workflow
        self.assertIn("ARCHIV_SCAN_MANDANTEN: ${{ vars.ARCHIV_SCAN_MANDANTEN }}", workflow)
        self.assertNotIn("ARCHIV_ALARM_EMPFAENGER_FABIAN_ASCHWANDEN", workflow)
        self.assertIn('scan_mandanten="${ARCHIV_SCAN_MANDANTEN:-scan-urinet=urinet}"', workflow)
        self.assertIn('if ($1 in benutzer) schluessel[$1] = 1', workflow)

    def test_fehlende_und_leere_betriebswerte_brechen_mit_namen_ab(self):
        schritt = self.workflow.split("      - name: Betriebswerte vorhanden\n", 1)[1].split("\n\n", 1)[0]
        skript = textwrap.dedent(schritt.split("        run: |\n", 1)[1])
        namen = re.findall(r"^          ([A-Z_]+): \$\{\{ secrets\.\1 \}\}$", schritt, re.MULTILINE)
        self.assertEqual(6, len(namen))
        werte = {name: f"beispielwert {name.lower()}" for name in namen}

        def lauf(env):
            return subprocess.run(["bash", "-e", "-c", skript], env={"PATH": os.environ["PATH"], **env},
                                  text=True, capture_output=True)
        self.assertEqual(0, lauf(werte).returncode)
        for name in namen:
            for leer in ("", "   ", " \t\n "):
                with self.subTest(name=name, leer=leer):
                    ergebnis = lauf({**werte, name: leer})
                    self.assertEqual(1, ergebnis.returncode)
                    self.assertEqual(1, len(ergebnis.stdout.splitlines()))
                    self.assertIn(f"::error::{name} fehlt", ergebnis.stdout)
                    self.assertNotIn("beispielwert", ergebnis.stdout)

    def test_maskierungsstep_steht_vor_ausgaben_und_bundle_listing_ist_gezaehlt(self):
        deploy = self.workflow[self.workflow.index("\n  deploy:\n"):]
        self.assertLess(
            deploy.index("- name: Deploy-Log-Maskierung"),
            deploy.index("- uses: actions/checkout"),
        )
        anzahl = len(re.findall(r"^          schreibe [a-z0-9_]+ ", self.workflow, re.MULTILINE)) + 3
        self.assertIn(f'echo "{anzahl} Secret-Dateien geschrieben"', self.workflow)
        self.assertNotIn("ls bundle bundle/secrets", self.workflow)
        self.assertNotIn("set -x", self.workflow)
        self.assertIn('echo "Prüfung erfolgreich."', self.workflow)
        self.assertNotIn('echo "ok: $url"', self.workflow)

    def test_schluesselwechsel_workflow_maskiert_vorherigen_schluessel(self):
        workflow = self.workflow
        match = re.search(
            r"      - name: Deploy-Log-Maskierung\n        env:\n.*?        run: \|\n(.*?)\n      - uses:",
            workflow,
            re.DOTALL,
        )
        self.assertIsNotNone(match)
        env = os.environ.copy()
        env["ARCHIV_DATA_KEY_VORHER"] = "synthetic-previous-key"
        result = subprocess.run(
            ["bash", "-e", "-o", "pipefail"],
            input=textwrap.dedent(match.group(1)) + "\n",
            cwd=self.root,
            env=env,
            text=True,
            capture_output=True,
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("::add-mask::synthetic-previous-key\n", result.stdout)
        self.assertIn('schreibe archiv_data_key_vorher "$ARCHIV_DATA_KEY_VORHER"', workflow)

    def test_schluesselwechsel_workflow_prueft_schluesselversionen(self):
        workflow = self.workflow
        start = workflow.index("          pruefe_32() {")
        ende = workflow.index("          if [ -n \"$ARCHIV_MANIFEST_KEY\" ]", start)
        script = "fehlt=0\n" + textwrap.dedent(workflow[start:ende]) + "\nexit \"$fehlt\"\n"
        wert = base64.b64encode(bytes(32)).decode("ascii")
        for aktuell, vorher, gueltig in (
            (wert, "", True),
            ("2:" + wert, wert, True),
            ("2:" + wert, "1:" + wert, True),
            (wert, "1:" + wert, False),
            ("", wert, False),
            ("0:" + wert, "", False),
            ("2:" + wert, "2147483648:" + wert, False),
            ("2:ungueltig", "", False),
        ):
            with self.subTest(aktuell=aktuell[:3], vorher=vorher[:3]):
                env = os.environ.copy()
                env.update(ARCHIV_DATA_KEY=aktuell, ARCHIV_DATA_KEY_VORHER=vorher, NAMENSSPERRE_SALZ="")
                result = subprocess.run(
                    ["bash", "-e", "-o", "pipefail"], input=script, env=env, text=True, capture_output=True
                )
                self.assertEqual(result.returncode == 0, gueltig, result.stderr)


if __name__ == "__main__":
    unittest.main()

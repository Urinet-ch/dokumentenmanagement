import json
import os
import re
import shutil
import subprocess
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit


ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = Path(".github/workflows/infomaniak-deploy.yml")
PATCH = ROOT / "docs/betrieb/deploy-log-maskierung-workflow.diff"


class ApiHandler(BaseHTTPRequestHandler):
    variables = []

    def do_GET(self):
        page = int(parse_qs(urlsplit(self.path).query)["page"][0])
        body = json.dumps({"total_count": len(self.variables),
                           "variables": self.variables[(page - 1) * 30:page * 30]}).encode()
        self.send_response(200)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, format, *args):
        pass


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
        match = re.search(r"      - name: Deploy-Log-Maskierung\n.*?        run: \|\n(.*?)\n      - name:",
                          self.workflow, re.DOTALL)
        self.assertIsNotNone(match)
        self.script = "\n".join(line[10:] for line in match.group(1).splitlines()) + "\n"
        self.envfile = self.root / "env"
        self.envfile.touch()
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), ApiHandler)
        thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        thread.start()
        self.addCleanup(thread.join)
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)

    def run_maskierung(self):
        env = os.environ.copy()
        env.update({
            "GITHUB_API_URL": f"http://127.0.0.1:{self.server.server_port}",
            "GITHUB_REPOSITORY": "example/project",
            "GITHUB_ENV": str(self.envfile),
            "GH_TOKEN": "synthetic-token",
        })
        return subprocess.run(["bash", "-e"], input=self.script, cwd=self.root,
                              env=env, text=True, capture_output=True)

    def test_maskiert_variablen_und_komponenten_vor_freigabe_der_hosts(self):
        ApiHandler.variables = [
            *({"name": f"UNUSED_{index}", "value": "unused"} for index in range(30)),
            {"name": "INFOMANIAK_HOST", "value": "deploy.example.invalid"},
            {"name": "INFOMANIAK_KNOWN_HOSTS", "value": "alias.example.invalid key%value\nsecond line"},
            {"name": "INFOMANIAK_ANDERE_APPS_HEALTH", "value": "https://health.example.invalid/check"},
            {"name": "ARCHIV_SFTP_ALLOWED_CIDRS", "value": "192.0.2.0/24,2001:db8::/32"},
        ]
        result = self.run_maskierung()
        self.assertEqual(result.returncode, 0, result.stderr)
        for value in ("deploy.example.invalid", "alias.example.invalid", "key%25value",
                      "health.example.invalid", "192.0.2.0/24", "2001:db8::/32",
                      "archiv_db_postgres"):
            self.assertIn(f"::add-mask::{value}\n", result.stdout)
        self.assertTrue(all(line.startswith("::add-mask::") for line in result.stdout.splitlines()))
        env = self.envfile.read_text(encoding="utf-8")
        self.assertIn("HOST_ARCHIV=", env)
        self.assertIn("HOST_AUTH=", env)
        self.assertIn("      HOST_ARCHIV: ''\n      HOST_AUTH: ''", self.workflow)

    def test_fehlt_host_variable_bricht_maskierung_ab(self):
        ApiHandler.variables = []
        result = self.run_maskierung()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("::error::", result.stderr)
        self.assertEqual(self.envfile.read_text(encoding="utf-8"), "")


if __name__ == "__main__":
    unittest.main()

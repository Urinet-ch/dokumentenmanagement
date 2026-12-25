import os
import subprocess
import sys
import unittest
from pathlib import Path

from tools.pruefe_deploy_netze import gueltige_netzliste, gueltige_tailnet_bereiche


SCRIPT = Path(__file__).resolve().parents[1] / "pruefe_deploy_netze.py"


class DeployNetzeTest(unittest.TestCase):
    def test_gueltige_netzlisten(self):
        for wert in ("10.0.0.0/8", "192.0.2.4/32", "2001:db8::/32", "2001:db8::1/128",
                     "192.0.2.0/24,2001:db8::/32"):
            with self.subTest(wert=wert):
                self.assertTrue(gueltige_netzliste(wert))

    def test_unzulaessige_netzlisten(self):
        for wert in ("", "0.0.0.0/0", "::/0", "10.0.0.0/7", "2000::/31",
                     "192.0.2.1/24", "192.0.2.1", "192.0.2.0/33", "192.0.2.0/255.255.255.0",
                     "2001:db8::/129",
                     "192.0.2.0/24,", ",192.0.2.0/24", "192.0.2.0/24,,2001:db8::/32",
                     "192.0.2.0/24, ::/0", "not-a-network"):
            with self.subTest(wert=wert):
                self.assertFalse(gueltige_netzliste(wert))

    def test_cli_prueft_beide_variablen_ohne_werte_auszugeben(self):
        env = os.environ.copy()
        env["ARCHIV_SFTP_ALLOWED_CIDRS"] = "192.0.2.0/24"
        env["ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE"] = "::/0"
        result = subprocess.run([sys.executable, str(SCRIPT)], env=env, text=True, capture_output=True)
        self.assertEqual(result.returncode, 1)
        self.assertIn("ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE", result.stderr)
        self.assertNotIn("::/0", result.stderr)
        env["ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE"] = "2001:db8::/32"
        result = subprocess.run([sys.executable, str(SCRIPT)], env=env, text=True, capture_output=True)
        self.assertEqual(result.returncode, 0)
        self.assertEqual(result.stdout, "")
        self.assertEqual(result.stderr, "")


    def test_tailnet_bereiche_nur_ipv4_tailnet(self):
        for wert in ("100.64.0.0/10", "100.100.0.0/16", "100.64.0.0/10,100.101.2.0/24"):
            with self.subTest(wert=wert):
                self.assertTrue(gueltige_tailnet_bereiche(wert))
        for wert in ("", "198.18.0.0/7", "8.8.8.0/24", "100.64.0.0/10,2a00::/32", "100.64.0.1/10",
                     "100.64.0.0/10\nX=1", "${FREMD}", " 100.64.0.0/10", "0.0.0.0/0", "fd00::/48",
                     "100.64.0.0/10,fd00::/48", "10.0.0.0/8", "172.16.0.0/12", "127.0.0.0/8", "100.0.0.0/8"):
            with self.subTest(wert=wert):
                self.assertFalse(gueltige_tailnet_bereiche(wert))

    def test_cli_tailnet_prueft_nur_tailnet_bereiche_ohne_werte_auszugeben(self):
        env = {"PATH": os.environ["PATH"], "ARCHIV_TAILNET_BEREICHE": "8.8.8.0/24"}
        result = subprocess.run([sys.executable, str(SCRIPT), "--tailnet"], env=env, text=True, capture_output=True)
        self.assertEqual(result.returncode, 1)
        self.assertIn("ARCHIV_TAILNET_BEREICHE", result.stderr)
        self.assertNotIn("8.8.8.0", result.stderr)
        env["ARCHIV_TAILNET_BEREICHE"] = "100.64.0.0/10"
        result = subprocess.run([sys.executable, str(SCRIPT), "--tailnet"], env=env, text=True, capture_output=True)
        self.assertEqual((result.returncode, result.stdout, result.stderr), (0, "", ""))
        result = subprocess.run([sys.executable, str(SCRIPT), "--anders"], env=env, text=True, capture_output=True)
        self.assertEqual(result.returncode, 2)


if __name__ == "__main__":
    unittest.main()

"""Prüft die normalisierte Messvorlage mit Compose, ohne Containerstart."""

import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from decimal import Decimal
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]


@unittest.skipUnless(shutil.which("docker"), "Docker-CLI nicht installiert")
class ComposeTest(unittest.TestCase):
    def test_sftp_healthcheck_wie_produktion(self):
        healthchecks = []
        for vorlage in ("deploy/last/compose.yml", "deploy/infomaniak/compose.yml"):
            lauf = subprocess.run(
                ["docker", "compose", "-f", str(REPO / vorlage), "config", "--no-interpolate", "--format", "json"],
                capture_output=True, text=True, timeout=30, check=True,
            )
            healthchecks.append(json.loads(lauf.stdout)["services"]["sftp"]["healthcheck"])
        self.assertEqual(healthchecks[0], healthchecks[1])

    def test_isolation_limits_und_startschutz_mit_ki_aus(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        env = {**os.environ, "LAST_SECRETS": temp.name, "LAST_S3_ENDPOINT": "https://s3.example.invalid",
               "LAST_S3_REGION": "messregion",
               "LAST_API_IMAGE": "example.invalid/archiv:test",
               "LAST_WERKZEUGE_IMAGE": "example.invalid/werkzeuge:test",
               "LAST_SFTP_IMAGE": "sftp:test",
               "LAST_DB_IMAGE": "example.invalid/db:test", "LAST_KC_IMAGE": "example.invalid/kc:test",
               "LAST_BUCKET_PRAEFIX": "urinet-archiv-a-"}
        lauf = subprocess.run(["docker", "compose", "-f", str(REPO / "deploy/last/compose.yml"),
                               "config", "--format", "json"], env=env, capture_output=True, text=True,
                              timeout=30, check=True)
        config = json.loads(lauf.stdout)
        self.assertEqual(config["name"], "archiv-last")
        dienste = config["services"]
        self.assertEqual(set(dienste), {"api", "db", "kc", "werkzeuge", "sftp", "migration"})
        self.assertEqual([dienste[d]["image"] for d in ("api", "db", "kc", "werkzeuge")],
                         ["example.invalid/archiv:test", "example.invalid/db:test", "example.invalid/kc:test",
                          "example.invalid/werkzeuge:test"])
        self.assertEqual(dienste["sftp"]["image"], "sftp:test")
        self.assertEqual(dienste["migration"]["image"], dienste["api"]["image"])
        self.assertEqual(dienste["api"]["environment"]["QUARKUS_OIDC_AUTH_SERVER_URL"],
                         "http://last-kc:8080/realms/urinet-archiv")
        self.assertEqual(dienste["kc"]["environment"]["KC_HOSTNAME"], "http://last-kc:8080")
        self.assertEqual(dienste["kc"]["environment"]["KC_SERVER"], dienste["kc"]["environment"]["KC_HOSTNAME"])
        self.assertEqual(int(dienste["kc"]["mem_limit"]), 640 * 1024**2)
        self.assertEqual(dienste["db"]["pids_limit"], 64)
        self.assertEqual(dienste["db"]["stop_grace_period"], "1m0s")
        gleichzeitig = [s for name, s in dienste.items() if name != "migration"]
        self.assertEqual(sum(int(s["mem_limit"]) for s in gleichzeitig), 3040 * 1024**2)
        self.assertEqual(sum(Decimal(str(s["cpus"])) for s in gleichzeitig), Decimal("1.7"))
        budget = [sys.executable, str(REPO / ".github/scripts/pruefe-speicherbudget.py"), "3040", "1.7"]
        self.assertEqual(subprocess.run(budget, input=json.dumps(config), capture_output=True,
                                        text=True, check=False).returncode, 0)
        config["services"]["api"]["depends_on"]["migration"]["condition"] = "service_started"
        self.assertNotEqual(subprocess.run(budget, input=json.dumps(config), capture_output=True,
                                           text=True, check=False).returncode, 0)
        config["services"]["api"]["depends_on"]["migration"]["condition"] = "service_completed_successfully"
        self.assertTrue(config["networks"]["intern"]["internal"])
        for dienst in dienste.values():
            self.assertFalse(dienst.get("ports"))
            self.assertFalse(dienst.get("labels"))
            self.assertNotEqual(dienst["user"].split(":")[0], "0")
            self.assertTrue(dienst["read_only"])
            self.assertIn("ALL", dienst["cap_drop"])
            for eintrag in dienst.get("tmpfs", []):
                self.assertTrue(eintrag.startswith("/"), eintrag)
        for netz in config["networks"].values():
            self.assertFalse(netz.get("external", False))
        self.assertEqual(set(dienste["db"]["networks"]), {"intern"})
        self.assertEqual(set(dienste["kc"]["networks"]), {"intern"})
        self.assertEqual(set(dienste["werkzeuge"]["networks"]), {"werkzeuge"})
        self.assertEqual(set(dienste["sftp"]["networks"]), {"sftp"})
        self.assertTrue(config["networks"]["werkzeuge"]["internal"])
        self.assertTrue(config["networks"]["sftp"]["internal"])
        self.assertEqual(dienste["api"]["depends_on"]["werkzeuge"]["condition"], "service_healthy")
        self.assertEqual(dienste["api"]["depends_on"]["sftp"]["condition"], "service_healthy")
        self.assertEqual(dienste["api"]["depends_on"]["migration"]["condition"],
                         "service_completed_successfully")
        for name, mib, cpu in (("api", 1024, 0.2), ("migration", 1024, 0.2),
                               ("werkzeuge", 1024, 0.5), ("sftp", 96, 0.1)):
            self.assertEqual(int(dienste[name]["mem_limit"]), mib * 1024**2)
            self.assertEqual(float(dienste[name]["cpus"]), cpu)
        self.assertEqual(dienste["werkzeuge"]["pids_limit"], 64)
        for dienst, ziel in (("api", "/var/lib/archiv/arbeit/ocr"), ("werkzeuge", "/work")):
            self.assertTrue(any(v["source"] == "ocr_arbeit" and v["target"] == ziel
                                for v in dienste[dienst]["volumes"]))
        self.assertIn("archiv_api_token_pepper", {s["source"] for s in dienste["api"]["secrets"]})
        self.assertNotIn("archiv_db_owner", {s["source"] for s in dienste["api"]["secrets"]})
        self.assertIn("archiv_db_owner", {s["source"] for s in dienste["migration"]["secrets"]})
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_DB_MIGRATION_SEPARAT"], "true")
        for dienst in ("api", "sftp"):
            self.assertTrue(any(v["source"] == "eingang" and v["target"] == "/srv/eingang"
                                for v in dienste[dienst]["volumes"]))
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_KI_STUB"], "false")
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_OCR_STUB"], "false")
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_ABLAGE_STUB"], "false")
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_STUFE"], "A")
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_ABLAGE_BUCKET_PRAEFIX"] + "last",
                         "urinet-archiv-a-last")
        self.assertEqual(set(v["name"] for v in config["volumes"].values()),
                         {"archiv_last_daten", "archiv_last_arbeit", "archiv_last_ocr_arbeit",
                          "archiv_last_eingang"})
        for secret in config["secrets"].values():
            self.assertTrue(Path(secret["file"]).is_relative_to(temp.name))
        seed = json.loads((REPO / "backend/src/main/resources/seed/last/konfiguration.json")
                          .read_text(encoding="utf-8"))
        self.assertFalse(seed["kiTexte"]["kiFreigegeben"])
        self.assertTrue(all(not art["kiVorschlag"] for art in seed["arten"]))


if __name__ == "__main__":
    unittest.main()

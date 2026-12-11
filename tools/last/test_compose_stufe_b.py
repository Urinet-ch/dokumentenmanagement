"""Prüft die normalisierte Messvorlage mit Compose, ohne Containerstart."""

import json
import os
import shutil
import subprocess
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]


@unittest.skipUnless(shutil.which("docker"), "Docker-CLI nicht installiert")
class ComposeTest(unittest.TestCase):
    def test_isolation_limits_und_startschutz_mit_ki_aus(self):
        env = {**os.environ, "LAST_S3_ENDPOINT": "https://s3.example.invalid",
               "LAST_S3_REGION": "messregion",
               "LAST_BUCKET_PRAEFIX": "urinet-archiv-a-"}
        lauf = subprocess.run(["docker", "compose", "-f", str(REPO / "deploy/last/compose.yml"),
                               "config", "--format", "json"], env=env, capture_output=True, text=True,
                              timeout=30, check=True)
        config = json.loads(lauf.stdout)
        self.assertEqual(config["name"], "archiv-last")
        dienste = config["services"]
        self.assertEqual(set(dienste), {"api", "db", "kc", "werkzeuge"})
        self.assertEqual([dienste[d]["image"] for d in ("api", "db", "kc", "werkzeuge")],
                         ["archiv-last:current", "archiv-last:db-current", "archiv-last:kc-current",
                          "archiv-last:werkzeuge-current"])
        self.assertEqual(dienste["api"]["environment"]["QUARKUS_OIDC_AUTH_SERVER_URL"],
                         "http://kc:8080/realms/urinet-archiv")
        self.assertEqual(dienste["kc"]["environment"]["KC_HOSTNAME"], "http://kc:8080")
        self.assertLessEqual(sum(int(s["mem_limit"]) for s in dienste.values()), 2144 * 1024**2)
        self.assertLessEqual(sum(float(s["cpus"]) for s in dienste.values()), 1.6)
        self.assertTrue(config["networks"]["intern"]["internal"])
        for dienst in dienste.values():
            self.assertFalse(dienst.get("ports"))
            self.assertFalse(dienst.get("labels"))
            self.assertNotEqual(dienst["user"].split(":")[0], "0")
            self.assertTrue(dienst["read_only"])
            self.assertIn("ALL", dienst["cap_drop"])
        for netz in config["networks"].values():
            self.assertFalse(netz.get("external", False))
        self.assertEqual(set(dienste["db"]["networks"]), {"intern"})
        self.assertEqual(set(dienste["kc"]["networks"]), {"intern"})
        self.assertEqual(set(dienste["werkzeuge"]["networks"]), {"werkzeuge"})
        self.assertTrue(config["networks"]["werkzeuge"]["internal"])
        self.assertEqual(dienste["api"]["depends_on"]["werkzeuge"]["condition"], "service_healthy")
        for name, mib, cpu in (("api", 640, 0.2), ("werkzeuge", 384, 0.5)):
            self.assertEqual(int(dienste[name]["mem_limit"]), mib * 1024**2)
            self.assertEqual(float(dienste[name]["cpus"]), cpu)
        self.assertEqual(dienste["werkzeuge"]["pids_limit"], 64)
        for dienst, ziel in (("api", "/var/lib/archiv/arbeit/ocr"), ("werkzeuge", "/work")):
            self.assertTrue(any(v["source"] == "ocr_arbeit" and v["target"] == ziel
                                for v in dienste[dienst]["volumes"]))
        self.assertIn("archiv_api_token_pepper", {s["source"] for s in dienste["api"]["secrets"]})
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_KI_STUB"], "false")
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_OCR_STUB"], "false")
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_ABLAGE_STUB"], "false")
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_STUFE"], "A")
        self.assertEqual(dienste["api"]["environment"]["ARCHIV_ABLAGE_BUCKET_PRAEFIX"] + "last",
                         "urinet-archiv-a-last")
        self.assertEqual(set(v["name"] for v in config["volumes"].values()),
                         {"archiv-last_daten", "archiv-last_arbeit", "archiv-last_ocr_arbeit"})
        for secret in config["secrets"].values():
            self.assertEqual(Path(secret["file"]).parent, REPO / "deploy/last/secrets")
        seed = json.loads((REPO / "backend/src/main/resources/seed/last/konfiguration.json")
                          .read_text(encoding="utf-8"))
        self.assertFalse(seed["kiTexte"]["kiFreigegeben"])
        self.assertTrue(all(not art["kiVorschlag"] for art in seed["arten"]))


if __name__ == "__main__":
    unittest.main()

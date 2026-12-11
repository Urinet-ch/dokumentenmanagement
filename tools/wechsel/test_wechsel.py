import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from tools.wechsel import eingang, s3, volumen
from tools.wechsel.gemeinsam import Docker, WechselFehler


class FakeS3:
    def __init__(self):
        self.calls = []
        self.deleted = []

    def call(self, operation, *args):
        self.calls.append((operation, args))
        if operation == "list-object-versions":
            if self.deleted:
                return {"Versions": [], "DeleteMarkers": [], "IsTruncated": False}
            if "--key-marker" not in args:
                return {
                    "Versions": [{"Key": "synthetic/a", "VersionId": "v1"}],
                    "DeleteMarkers": [{"Key": "synthetic/a", "VersionId": "m1"}],
                    "IsTruncated": True,
                    "NextKeyMarker": "synthetic/b",
                    "NextVersionIdMarker": "v1",
                }
            return {
                "Versions": [{"Key": "synthetic/b", "VersionId": "v2"}],
                "DeleteMarkers": [],
                "IsTruncated": False,
            }
        if operation == "delete-objects":
            datei = next(arg[7:] for arg in args if arg.startswith("file://"))
            self.deleted.extend(json.loads(Path(datei).read_text())["Objects"])
            return {}
        return {}


class FakeDocker:
    def __init__(self, outputs=None):
        self.outputs = outputs or {}
        self.calls = []

    def run(self, args):
        self.calls.append(args)
        key = tuple(args)
        answer = self.outputs.get(key, "")
        if isinstance(answer, Exception):
            raise answer
        if callable(answer):
            return answer()
        return answer


class WechselWerkzeugeTest(unittest.TestCase):
    def test_loeschen_ist_trockenlauf_und_listet_versionen_und_marken(self):
        s3_client = FakeS3()
        self.assertEqual(3, s3.loesche_test_bucket(s3_client, "test-bucket"))
        self.assertEqual(["list-object-versions", "list-object-versions"],
                         [name for name, _ in s3_client.calls])
        self.assertEqual([], s3_client.deleted)

    def test_loeschen_entfernt_versionen_und_marken_ohne_bypass(self):
        s3_client = FakeS3()
        self.assertEqual(3, s3.loesche_test_bucket(s3_client, "test-bucket", loeschen=True))
        self.assertEqual(
            ["list-object-versions", "list-object-versions", "delete-objects",
             "list-object-versions", "delete-bucket"],
            [name for name, _ in s3_client.calls],
        )
        self.assertEqual(3, len(s3_client.deleted))
        self.assertTrue(all(set(obj) == {"Key", "VersionId"} for obj in s3_client.deleted))
        self.assertFalse(any(
            "bypassgovernanceretention" in arg.casefold()
            for _, args in s3_client.calls for arg in args
        ))

    def test_sperrfehler_stoppt_vor_bucket_loeschen(self):
        class LockedS3:
            def __init__(self):
                self.calls = []

            def call(self, operation, *args):
                self.calls.append(operation)
                if operation == "list-object-versions":
                    return {"Versions": [{"Key": "x", "VersionId": "locked"}], "IsTruncated": False}
                if operation == "delete-objects":
                    return {"Errors": [{"Code": "AccessDenied"}]}
                return {}

        client = LockedS3()
        with self.assertRaisesRegex(WechselFehler, "Governance-Bypass"):
            s3.loesche_test_bucket(client, "test-bucket", loeschen=True)
        self.assertNotIn("delete-bucket", client.calls)

    def test_test_bucket_muss_testpraefix_haben_und_aus_produktivliste_ausgeschlossen_sein(self):
        with self.assertRaises(WechselFehler):
            s3.pruefe_test_bucket("synthetic-production-bucket", [])
        with self.assertRaises(WechselFehler):
            s3.pruefe_test_bucket("urinet-archiv-a-demo", ["urinet-archiv-a"])

    def test_s3_credentials_kommen_ausschliesslich_aus_geschuetzter_datei(self):
        with tempfile.TemporaryDirectory() as temp:
            credentials = Path(temp) / "credentials"
            credentials.write_text(
                "[default]\naws_access_key_id = test-id\naws_secret_access_key = test-secret\n"
            )
            credentials.chmod(0o600)
            endpoint_file = Path(temp) / "endpoint"
            endpoint_file.write_text("http://127.0.0.1:9000\n")
            credentials_path = s3.lese_zugangsdaten(credentials)
            _, endpoint = s3.lese_endpoint(endpoint_file)
            client = s3.S3("aws-fake", endpoint, credentials_path, "us-east-1")
            fake = type("Result", (), {"returncode": 0, "stdout": "{}", "stderr": ""})()
            with patch.dict(os.environ, {
                "AWS_ACCESS_KEY_ID": "must-not-pass",
                "AWS_SECRET_ACCESS_KEY": "must-not-pass",
            }), patch("tools.wechsel.s3.subprocess.run", return_value=fake) as run:
                client.call("list-buckets")
            env = run.call_args.kwargs["env"]
            command = run.call_args.args[0]
            self.assertNotIn("AWS_ACCESS_KEY_ID", env)
            self.assertNotIn("AWS_SECRET_ACCESS_KEY", env)
            self.assertEqual(str(credentials_path), env["AWS_SHARED_CREDENTIALS_FILE"])
            self.assertNotIn("test-secret", command)

    def test_http_endpoint_nur_auf_loopback(self):
        with tempfile.TemporaryDirectory() as temp:
            endpoint_file = Path(temp) / "endpoint"
            endpoint_file.write_text("http://example.invalid")
            with self.assertRaisesRegex(WechselFehler, "HTTPS-URL"):
                s3.lese_endpoint(endpoint_file)

    def test_produktiv_policy_muss_deny_auf_bypass_enthalten(self):
        policy = s3.policy_fuer("synthetic-bucket")
        self.assertTrue(s3.policy_schuetzt_bypass(policy, "synthetic-bucket"))
        self.assertFalse(s3.policy_schuetzt_bypass({"Statement": []}, "synthetic-bucket"))

    def test_produktiv_pruefung_blockiert_unerwartete_default_retention(self):
        class FakeBucketS3:
            def call(self, operation, *args):
                if operation == "get-bucket-versioning":
                    return {"Status": "Enabled"}
                if operation == "get-object-lock-configuration":
                    return {"ObjectLockConfiguration": {
                        "ObjectLockEnabled": "Enabled",
                        "Rule": {"DefaultRetention": {}},
                    }}
                return {"Policy": json.dumps(s3.policy_fuer("synthetic-bucket"))}

        with self.assertRaisesRegex(WechselFehler, "Default-Retention"):
            s3.produktiv_pruefen(FakeBucketS3(), "synthetic-bucket")

    def test_produktiv_anlegen_ist_standardmaessig_trocken(self):
        class NoCall:
            region = "region-1"

            def call(self, *args):
                raise AssertionError("Trockenlauf darf keinen S3-Aufruf machen.")

        s3.produktiv_anlegen(NoCall(), "synthetic-bucket", anwenden=False)

    def test_produktiv_anlegen_aktiviert_object_lock_versionierung_und_policy_vor_pruefung(self):
        class FakeBucketS3:
            region = "test-region"

            def __init__(self):
                self.calls = []

            def call(self, operation, *args):
                self.calls.append((operation, args))
                if operation == "get-bucket-versioning":
                    return {"Status": "Enabled"}
                if operation == "get-object-lock-configuration":
                    return {"ObjectLockConfiguration": {"ObjectLockEnabled": "Enabled"}}
                if operation == "get-bucket-policy":
                    return {"Policy": json.dumps(s3.policy_fuer("synthetic-bucket"))}
                return {}

        client = FakeBucketS3()
        s3.produktiv_anlegen(
            client, "synthetic-bucket", anwenden=True, ziel_bestaetigen="synthetic-bucket",
        )
        self.assertEqual(
            ["create-bucket", "put-bucket-versioning", "put-bucket-policy",
             "get-bucket-versioning", "get-object-lock-configuration", "get-bucket-policy"],
            [operation for operation, _ in client.calls],
        )
        self.assertIn("--object-lock-enabled-for-bucket", client.calls[0][1])
        self.assertNotIn("put-object-lock-configuration", [op for op, _ in client.calls])

    def test_produktiv_anlegen_verlangt_exakte_zielbestaetigung(self):
        class NoCall:
            region = "us-east-1"

            def call(self, *args):
                raise AssertionError("Falsche Bestätigung darf keinen S3-Aufruf machen.")

        with self.assertRaisesRegex(WechselFehler, "exakt"):
            s3.produktiv_anlegen(NoCall(), "synthetic-bucket", True, ziel_bestaetigen="anderes-ziel")

    def test_eingang_trockenlauf_ruft_docker_nicht_auf(self):
        with tempfile.TemporaryDirectory() as temp:
            compose = Path(temp) / "compose.yml"
            compose.write_text("services: {}\n")
            docker = FakeDocker()
            eingang.eingang_steuern(docker, compose, "test-project", "stoppen")
            self.assertEqual([], docker.calls)

    def test_eingang_stoppt_nur_api_und_sftp_und_prueft_ergebnis(self):
        with tempfile.TemporaryDirectory() as temp:
            compose = Path(temp) / "compose.yml"
            compose.write_text("services: {}\n")
            docker = FakeDocker({
                ("compose", "--project-name", "test-project", "--file", str(compose.resolve()),
                 "ps", "--status", "running", "--services", "api", "sftp"): "",
            })
            eingang.eingang_steuern(docker, compose, "test-project", "stoppen", ausfuehren=True)
            self.assertEqual(["api", "sftp"], docker.calls[0][-2:])

    def test_eingang_startet_beide_dienste_und_prueft_ergebnis(self):
        with tempfile.TemporaryDirectory() as temp:
            compose = Path(temp) / "compose.yml"
            compose.write_text("services: {}\n")
            docker = FakeDocker({
                ("compose", "--project-name", "test-project", "--file", str(compose.resolve()),
                 "ps", "--status", "running", "--services", "api", "sftp"): "api\nsftp\n",
            })
            eingang.eingang_steuern(docker, compose, "test-project", "starten", ausfuehren=True)
            self.assertEqual(["start", "api", "sftp"], docker.calls[0][-3:])

    def test_docker_verweigert_ueberschriebenen_oder_fernen_kontext(self):
        with patch.dict(os.environ, {"DOCKER_CONTEXT": "remote"}):
            with self.assertRaisesRegex(WechselFehler, "unset"):
                Docker()
        with patch.dict(os.environ, {}, clear=True), patch(
            "tools.wechsel.gemeinsam.subprocess.run",
            side_effect=[
                type("Result", (), {"returncode": 0, "stdout": "remote\n", "stderr": ""})(),
                type("Result", (), {"returncode": 0, "stdout": '"ssh://host"\n', "stderr": ""})(),
            ],
        ):
            with self.assertRaisesRegex(WechselFehler, "lokaler Docker-Endpunkt"):
                Docker()

    def test_neue_volumen_muessen_unbenutzt_und_getrennt_sein(self):
        with tempfile.TemporaryDirectory() as temp:
            a, b = Path(temp) / "a.yml", Path(temp) / "b.yml"
            a.touch()
            b.touch()
            def config(datei):
                prefix = "a" if datei == str(a.resolve()) else "b"
                return json.dumps({"volumes": {
                    alias: {"name": f"{prefix}_{alias}"} for alias in volumen.ALIASE
                }})
            docker = FakeDocker()
            def run(args):
                docker.calls.append(args)
                if args[-3:] == ["config", "--format", "json"]:
                    return config(args[args.index("--file") + 1])
                if args[:2] == ["volume", "ls"]:
                    return ""
                return ""
            docker.run = run
            volumen.pruefe_neue_volumen(docker, a, b, "test-project")

    def test_neue_volumen_die_bereits_existieren_blockieren(self):
        with tempfile.TemporaryDirectory() as temp:
            a, b = Path(temp) / "a.yml", Path(temp) / "b.yml"
            a.touch()
            b.touch()
            def run(args):
                if args[-3:] == ["config", "--format", "json"]:
                    prefix = "a" if args[args.index("--file") + 1] == str(a.resolve()) else "b"
                    return json.dumps({"volumes": {
                        alias: {"name": f"{prefix}_{alias}"} for alias in volumen.ALIASE
                    }})
                return "b_daten\n"
            docker = FakeDocker()
            docker.run = run
            with self.assertRaisesRegex(WechselFehler, "existiert bereits"):
                volumen.pruefe_neue_volumen(docker, a, b, "test-project")

    def test_alte_volumen_bleiben_im_trockenlauf_und_fremde_labels_blockieren(self):
        with tempfile.TemporaryDirectory() as temp:
            a, b = Path(temp) / "a.yml", Path(temp) / "b.yml"
            a.touch()
            b.touch()
            alte = {alias: f"a_{alias}" for alias in volumen.ALIASE}
            neue = {alias: f"b_{alias}" for alias in volumen.ALIASE}
            vorhanden = set(alte.values()) | set(neue.values())
            calls = []

            def run(args):
                calls.append(args)
                if args[-3:] == ["config", "--format", "json"]:
                    namen = alte if args[args.index("--file") + 1] == str(a.resolve()) else neue
                    return json.dumps({"volumes": {key: {"name": value} for key, value in namen.items()}})
                if args[:2] == ["volume", "ls"]:
                    return "\n".join(sorted(vorhanden))
                if args[:2] == ["volume", "rm"]:
                    vorhanden.discard(args[2])
                    return args[2]
                if args[:2] == ["volume", "inspect"]:
                    name = args[2]
                    alias = name.removeprefix("a_")
                    return json.dumps([{"Labels": {
                        volumen.PROJEKT_LABEL: "test-project",
                        volumen.VOLUMEN_LABEL: alias,
                    }}])
                if args[:2] == ["ps", "-aq"]:
                    return ""
                return ""

            docker = FakeDocker()
            docker.run = run
            volumen.entferne_alte_volumen(docker, a, b, "test-project")
            self.assertFalse(any(args[:2] == ["volume", "rm"] for args in calls))

            with self.assertRaisesRegex(WechselFehler, "gehört nicht eindeutig"):
                def falsches_label(args):
                    if args[:2] == ["volume", "inspect"]:
                        return json.dumps([{"Labels": {volumen.PROJEKT_LABEL: "foreign"}}])
                    return run(args)
                docker.run = falsches_label
                volumen.entferne_alte_volumen(docker, a, b, "test-project", loeschen=True)
            self.assertFalse(any(args[:2] == ["volume", "rm"] for args in calls))

            docker.run = run
            volumen.entferne_alte_volumen(docker, a, b, "test-project", loeschen=True)
            self.assertFalse(set(alte.values()) & vorhanden)


if __name__ == "__main__":
    unittest.main()

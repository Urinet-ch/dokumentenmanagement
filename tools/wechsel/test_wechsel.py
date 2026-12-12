import contextlib
import io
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
        if operation == "list-multipart-uploads":
            return {"Uploads": [], "IsTruncated": False}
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


class EingangsDocker(FakeDocker):
    def __init__(self, containers=("api", "sftp")):
        super().__init__()
        self.services = {"api", "sftp"}
        self.containers = set(containers)
        self.running = set(containers)

    def run(self, args):
        self.calls.append(args)
        if args[-3:] == ["config", "--format", "json"]:
            return json.dumps({"services": {name: {} for name in self.services}})
        if args[-2:] == ["--all", "--services"]:
            return "\n".join(sorted(self.containers))
        if args[-3:] == ["--status", "running", "--services"]:
            return "\n".join(sorted(self.running))
        if args[-3:] == ["stop", "api", "sftp"]:
            self.running.difference_update(("api", "sftp"))
        if args[-3:] == ["start", "api", "sftp"]:
            self.running.update(("api", "sftp"))
        return ""


def compose_volumenmodell(stufe):
    suffix = "" if stufe == "A" else "_b"
    return {
        "services": {"api": {"environment": {"ARCHIV_STUFE": stufe}}},
        "volumes": {
            "daten": {"name": f"archiv_daten{suffix}"},
            "arbeit": {"name": f"archiv_arbeit{suffix}"},
            "ocr_arbeit": {"name": f"archiv_ocr_arbeit{suffix}"},
            "eingang": {"name": "archiv_eingang"},
        },
    }


class WechselWerkzeugeTest(unittest.TestCase):
    def test_loeschen_ist_trockenlauf_und_listet_versionen_und_marken(self):
        s3_client = FakeS3()
        self.assertEqual(3, s3.loesche_test_bucket(s3_client, "test-bucket"))
        self.assertEqual([        "list-object-versions", "list-object-versions", "list-multipart-uploads"],
                         [name for name, _ in s3_client.calls])
        self.assertEqual([], s3_client.deleted)

    def test_loeschen_entfernt_versionen_und_marken_ohne_bypass(self):
        s3_client = FakeS3()
        self.assertEqual(3, s3.loesche_test_bucket(s3_client, "test-bucket", loeschen=True))
        self.assertEqual(
            ["list-object-versions", "list-object-versions", "list-multipart-uploads",
             "list-multipart-uploads", "delete-objects", "list-object-versions", "delete-bucket"],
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
                if operation == "list-multipart-uploads":
                    return {"Uploads": [], "IsTruncated": False}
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
        schutz = [
            ("bucket", "urinet-archiv-urinet"),
            ("prefix", "urinet-archiv-p-"),
        ]
        s3.pruefe_test_bucket("urinet-archiv-a-demo", schutz)
        with self.assertRaises(WechselFehler):
            s3.pruefe_test_bucket("urinet-archiv-p-demo", schutz)
        with self.assertRaises(WechselFehler):
            s3.pruefe_test_bucket("urinet-archiv-urinet", schutz)

    def test_schutzliste_verlangt_exakten_produktivbucket_und_probe_praefix(self):
        with tempfile.TemporaryDirectory() as temp:
            pfad = Path(temp) / "schutz"
            pfad.write_text("bucket:urinet-archiv-urinet\nprefix:urinet-archiv-p-\n")
            self.assertEqual(
                [("bucket", "urinet-archiv-urinet"), ("prefix", "urinet-archiv-p-")],
                s3.lese_schutzregeln(pfad),
            )
            pfad.write_text("prefix:urinet-archiv-z-\n")
            with self.assertRaisesRegex(WechselFehler, "muss bucket:"):
                s3.lese_schutzregeln(pfad)
            for prefix in ("urinet-archiv-", "urinet-archiv-a-"):
                with self.subTest(prefix=prefix):
                    pfad.write_text(
                        f"bucket:urinet-archiv-urinet\nprefix:urinet-archiv-p-\n"
                        f"prefix:{prefix}\n"
                    )
                    with self.assertRaisesRegex(WechselFehler, "keine Stufe-A-Test-Buckets"):
                        s3.lese_schutzregeln(pfad)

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

    def test_sr_b4_z1_policy(self):
        policy = s3.policy_fuer("synthetic-bucket")
        statement = policy["Statement"][0]
        self.assertTrue(s3.policy_schuetzt_bypass(policy, "synthetic-bucket"))
        for condition in (
            {},
            {"Bool": {"aws:SecureTransport": "true"}},
            {"StringEquals": {"aws:PrincipalArn": "synthetic"}},
            {"UnknownOperator": {"synthetic": "synthetic"}},
        ):
            with self.subTest(condition=condition):
                regel = {**statement, "Condition": condition}
                self.assertFalse(s3.policy_schuetzt_bypass({"Statement": [regel]}, "synthetic-bucket"))
        for feld, wert in (
            ("NotPrincipal", "*"),
            ("NotAction", "s3:GetObject"),
            ("Unbekannt", True),
            ("Principal", {"AWS": "*", "Service": "synthetic"}),
            ("Action", ["s3:BypassGovernanceRetention", {}]),
            ("Resource", ["arn:aws:s3:::synthetic-bucket/*", {}]),
            ("Resource", "arn:aws:s3:::synthetic-bucket/teil/*"),
        ):
            with self.subTest(feld=feld, wert=wert):
                regel = {**statement, feld: wert}
                self.assertFalse(s3.policy_schuetzt_bypass({"Statement": [regel]}, "synthetic-bucket"))
        ohne_resource = {key: value for key, value in statement.items() if key != "Resource"}
        self.assertFalse(s3.policy_schuetzt_bypass({"Statement": [ohne_resource]}, "synthetic-bucket"))
        self.assertFalse(s3.policy_schuetzt_bypass({**policy, "Unbekannt": True}, "synthetic-bucket"))
        self.assertTrue(s3.policy_schuetzt_bypass(
            {"Statement": [{**statement, "Principal": {"AWS": "*"},
                            "Action": ["S3:BypassGovernanceRetention"],
                            "Resource": [statement["Resource"]]}]}, "synthetic-bucket"))

    def test_sr_b4_z1_mehrere_regeln(self):
        regel = s3.policy_fuer("synthetic-bucket")["Statement"][0]
        andere = {**regel, "Condition": {"Bool": {"aws:SecureTransport": "true"}}}
        teil = {**regel, "Resource": "arn:aws:s3:::synthetic-bucket/teil/*"}
        for regeln in ([andere, regel], [regel, andere]):
            with self.subTest(regeln=regeln):
                self.assertTrue(s3.policy_schuetzt_bypass({"Statement": regeln}, "synthetic-bucket"))
        for regeln in ([andere, teil], [teil, andere], [andere, {**regel, "Resource": "arn:aws:s3:::other/*"}]):
            with self.subTest(regeln=regeln):
                self.assertFalse(s3.policy_schuetzt_bypass({"Statement": regeln}, "synthetic-bucket"))

    def test_sr_b4_z1_ergebnis(self):
        class FakeBucketS3:
            def __init__(self, policy):
                self.policy = policy

            def call(self, operation, *args):
                if operation == "get-bucket-versioning":
                    return {"Status": "Enabled"}
                if operation == "get-object-lock-configuration":
                    return {"ObjectLockConfiguration": {"ObjectLockEnabled": "Enabled"}}
                if operation == "get-bucket-policy":
                    return {"Policy": self.policy}
                if operation == "list-object-versions":
                    return {"Versions": [], "DeleteMarkers": [], "IsTruncated": False}
                if operation == "list-multipart-uploads":
                    return {"Uploads": [], "IsTruncated": False}
                raise AssertionError(operation)

        policy = s3.policy_fuer("synthetic-bucket")
        ausgabe = io.StringIO()
        with contextlib.redirect_stdout(ausgabe):
            s3.produktiv_pruefen(FakeBucketS3(json.dumps(policy)), "synthetic-bucket")
        self.assertIn("Wirksame Policy und Provider-Berechtigungen zusätzlich unabhängig bestätigen", ausgabe.getvalue())

        policy["Statement"][0]["Condition"] = {"Bool": {"aws:SecureTransport": "true"}}
        with self.assertRaisesRegex(WechselFehler, "nicht bestätigt.*unbedingte Deny-Regel"):
            s3.produktiv_pruefen(FakeBucketS3(json.dumps(policy)), "synthetic-bucket")
        with self.assertRaisesRegex(WechselFehler, "nicht bestätigt.*ungültig"):
            s3.produktiv_pruefen(FakeBucketS3('{"Statement": [], "Statement": []}'), "synthetic-bucket")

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
                if operation == "list-object-versions":
                    return {"Versions": [], "DeleteMarkers": [], "IsTruncated": False}
                return {"Policy": json.dumps(s3.policy_fuer("synthetic-bucket"))}

        with self.assertRaisesRegex(WechselFehler, "Default-Retention"):
            s3.produktiv_pruefen(FakeBucketS3(), "synthetic-bucket")

    def test_produktiv_anlegen_ist_standardmaessig_trocken(self):
        class NoCall:
            region = "region-1"

            def call(self, *args):
                raise AssertionError("Trockenlauf darf keinen S3-Aufruf machen.")

        s3.produktiv_anlegen(
            NoCall(), "urinet-archiv-synthetic", anwenden=False,
            bucket_praefix=s3.PRODUCTIVE_BUCKET_PREFIX,
        )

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
                    return {"Policy": json.dumps(s3.policy_fuer("urinet-archiv-synthetic"))}
                if operation == "list-object-versions":
                    return {"Versions": [], "DeleteMarkers": [], "IsTruncated": False}
                if operation == "list-multipart-uploads":
                    return {"Uploads": [], "IsTruncated": False}
                if operation == "list-buckets":
                    return {"Buckets": []}
                return {}

        client = FakeBucketS3()
        ausgabe = io.StringIO()
        with contextlib.redirect_stdout(ausgabe):
            s3.produktiv_anlegen(
                client, "urinet-archiv-synthetic", anwenden=True,
                ziel_bestaetigen="urinet-archiv-synthetic",
                bucket_praefix=s3.PRODUCTIVE_BUCKET_PREFIX,
            )
        self.assertEqual(
            ["list-buckets", "create-bucket", "put-bucket-versioning", "put-bucket-policy",
             "get-bucket-versioning", "get-object-lock-configuration", "get-bucket-policy",
             "list-object-versions", "list-multipart-uploads"],
            [operation for operation, _ in client.calls],
        )
        self.assertIn("--object-lock-enabled-for-bucket", client.calls[1][1])
        self.assertNotIn("put-object-lock-configuration", [op for op, _ in client.calls])
        self.assertIn("Bucket urinet-archiv-synthetic", ausgabe.getvalue())

    def test_produktiv_anlegen_verlangt_exakte_zielbestaetigung(self):
        class NoCall:
            region = "us-east-1"

            def call(self, *args):
                raise AssertionError("Falsche Bestätigung darf keinen S3-Aufruf machen.")

        with self.assertRaisesRegex(WechselFehler, "exakt"):
            s3.produktiv_anlegen(
                NoCall(), "urinet-archiv-synthetic", True, ziel_bestaetigen="anderes-ziel",
                bucket_praefix=s3.PRODUCTIVE_BUCKET_PREFIX,
            )

    def test_produktiv_anlegen_lehnt_probe_test_und_falschen_praefix_ab(self):
        class NoCall:
            region = "us-east-1"

            def call(self, *args):
                raise AssertionError("Ungültiges Ziel darf keinen S3-Aufruf machen.")

        with self.assertRaisesRegex(WechselFehler, "ausgeschlossen"):
            s3.produktiv_anlegen(
                NoCall(), "urinet-archiv-p-demo", True, ziel_bestaetigen="urinet-archiv-p-demo",
                bucket_praefix=s3.PRODUCTIVE_BUCKET_PREFIX,
            )
        with self.assertRaisesRegex(WechselFehler, "Präfix"):
            s3.produktiv_anlegen(
                NoCall(), "urinet-archiv-urinet", True, ziel_bestaetigen="urinet-archiv-urinet",
                bucket_praefix="urinet-archiv",
            )

    def test_produktiv_anlegen_lehnt_bestehenden_bucket_ab_vor_policy_aenderung(self):
        class ExistingBucket:
            region = "us-east-1"

            def __init__(self):
                self.calls = []

            def call(self, operation, *args):
                self.calls.append(operation)
                return {"Buckets": [{"Name": "urinet-archiv-synthetic"}]}

        client = ExistingBucket()
        with self.assertRaisesRegex(WechselFehler, "existiert bereits"):
            s3.produktiv_anlegen(
                client, "urinet-archiv-synthetic", True, ziel_bestaetigen="urinet-archiv-synthetic",
                bucket_praefix=s3.PRODUCTIVE_BUCKET_PREFIX,
            )
        self.assertEqual(["list-buckets"], client.calls)

    def test_produktiv_pruefen_lehnt_nicht_leeren_bucket_ab(self):
        class NotEmpty:
            def call(self, operation, *args):
                if operation == "get-bucket-versioning":
                    return {"Status": "Enabled"}
                if operation == "get-object-lock-configuration":
                    return {"ObjectLockConfiguration": {"ObjectLockEnabled": "Enabled"}}
                if operation == "get-bucket-policy":
                    return {"Policy": json.dumps(s3.policy_fuer("synthetic-bucket"))}
                if operation == "list-object-versions":
                    return {"Versions": [{"Key": "synthetic/key", "VersionId": "v1"}],
                            "DeleteMarkers": [], "IsTruncated": False}
                return {"Uploads": [], "IsTruncated": False}

        with self.assertRaisesRegex(WechselFehler, "nicht leer"):
            s3.produktiv_pruefen(NotEmpty(), "synthetic-bucket")

    def test_unvollstaendige_multipart_uploads_werden_abgebrochen(self):
        class MultipartS3(FakeS3):
            def __init__(self):
                super().__init__()
                self.abgebrochen = False

            def call(self, operation, *args):
                self.calls.append((operation, args))
                if operation == "list-object-versions":
                    return {"Versions": [], "DeleteMarkers": [], "IsTruncated": False}
                if operation == "list-multipart-uploads":
                    upload = {"Key": "x"}
                    upload["UploadId"] = "test"
                    uploads = [] if self.abgebrochen else [upload]
                    return {"Uploads": uploads, "IsTruncated": False}
                if operation == "abort-multipart-upload":
                    self.abgebrochen = True
                    return {}
                return {}

        client = MultipartS3()
        self.assertEqual(0, s3.loesche_test_bucket(client, "test-bucket", loeschen=True))
        self.assertIn("abort-multipart-upload", [name for name, _ in client.calls])
        self.assertEqual("delete-bucket", client.calls[-1][0])

    def test_eingang_trockenlauf_ruft_docker_nicht_auf(self):
        with tempfile.TemporaryDirectory() as temp:
            compose = Path(temp) / "compose.yml"
            compose.write_text("services: {}\n")
            docker = EingangsDocker()
            with patch("tools.wechsel.gemeinsam.socket.gethostname", return_value="workstation"):
                eingang.eingang_steuern(
                    docker, compose, "test-project", "stoppen", "workstation",
                )
            self.assertFalse(any(args[-3:] == ["stop", "api", "sftp"] for args in docker.calls))

    def test_eingang_stoppt_nur_api_und_sftp_und_prueft_ergebnis(self):
        with tempfile.TemporaryDirectory() as temp:
            compose = Path(temp) / "compose.yml"
            compose.write_text("services: {}\n")
            docker = EingangsDocker()
            with patch("tools.wechsel.gemeinsam.socket.gethostname", return_value="workstation"):
                eingang.eingang_steuern(
                    docker, compose, "test-project", "stoppen", "workstation", ausfuehren=True,
                )
            self.assertFalse(docker.running)
            self.assertTrue(any(args[-3:] == ["stop", "api", "sftp"] for args in docker.calls))

    def test_eingang_startet_beide_dienste_und_prueft_ergebnis(self):
        with tempfile.TemporaryDirectory() as temp:
            compose = Path(temp) / "compose.yml"
            compose.write_text("services: {}\n")
            docker = EingangsDocker()
            docker.running.clear()
            with patch("tools.wechsel.gemeinsam.socket.gethostname", return_value="workstation"):
                eingang.eingang_steuern(
                    docker, compose, "test-project", "starten", "workstation", ausfuehren=True,
                )
            self.assertEqual({"api", "sftp"}, docker.running)
            self.assertTrue(any(args[-3:] == ["start", "api", "sftp"] for args in docker.calls))

    def test_eingang_verweigert_falschen_rechner_vor_dockerzugriff(self):
        with tempfile.TemporaryDirectory() as temp:
            compose = Path(temp) / "compose.yml"
            compose.write_text("services: {}\n")
            docker = EingangsDocker()
            with patch("tools.wechsel.gemeinsam.socket.gethostname", return_value="right-host"):
                with self.assertRaisesRegex(WechselFehler, "Rechnerbestätigung"):
                    eingang.eingang_steuern(
                        docker, compose, "test-project", "stoppen", "wrong-host", ausfuehren=True,
                    )
            self.assertEqual([], docker.calls)

    def test_eingang_verweigert_falsches_projekt_ohne_eingangscontainer(self):
        with tempfile.TemporaryDirectory() as temp:
            compose = Path(temp) / "compose.yml"
            compose.write_text("services: {}\n")
            docker = EingangsDocker(containers=("api",))
            with patch("tools.wechsel.gemeinsam.socket.gethostname", return_value="workstation"):
                with self.assertRaisesRegex(WechselFehler, "keine vorhandenen Container"):
                    eingang.eingang_steuern(
                        docker, compose, "wrong-project", "stoppen", "workstation", ausfuehren=True,
                    )
            self.assertFalse(any(args[-3:] == ["stop", "api", "sftp"] for args in docker.calls))

    def test_eingang_arbeitet_mit_env_datei_am_compose_pfad(self):
        with tempfile.TemporaryDirectory() as temp:
            compose = Path(temp) / "compose.yml"
            compose.write_text("services: {}\n")
            (Path(temp) / ".env").write_text("SYNTHETIC=local\n")
            basis = eingang.compose_basis(FakeDocker(), compose, "test-project")
            self.assertIn("--project-directory", basis)
            self.assertIn(str(Path(temp).resolve()), basis)
            self.assertIn("--env-file", basis)
            self.assertIn(str((Path(temp) / ".env").resolve()), basis)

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
            docker = FakeDocker()

            def run(args):
                docker.calls.append(args)
                if args[-3:] == ["config", "--format", "json"]:
                    stufe = "A" if args[args.index("--file") + 1] == str(a.resolve()) else "B"
                    return json.dumps(compose_volumenmodell(stufe))
                if args[:2] == ["volume", "ls"]:
                    return "archiv_eingang\n"
                return ""

            docker.run = run
            volumen.pruefe_neue_volumen(docker, a, b, "archiv")

    def test_pruefung_stimmt_mit_pr757_ueberein_drei_neue_volumes_eingang_geteilt(self):
        modell_a = compose_volumenmodell("A")
        modell_b = compose_volumenmodell("B")
        self.assertEqual("archiv_eingang", modell_a["volumes"]["eingang"]["name"])
        self.assertEqual("archiv_eingang", modell_b["volumes"]["eingang"]["name"])
        self.assertEqual(
            ["archiv_daten_b", "archiv_arbeit_b", "archiv_ocr_arbeit_b"],
            [modell_b["volumes"][alias]["name"] for alias in volumen.NEU_ALIASE],
        )
        self.assertEqual("A", modell_a["services"]["api"]["environment"]["ARCHIV_STUFE"])
        self.assertEqual("B", modell_b["services"]["api"]["environment"]["ARCHIV_STUFE"])

    def test_volumenpruefung_und_loeschung_verweigern_falsche_a_und_b_namen(self):
        with tempfile.TemporaryDirectory() as temp:
            a, b = Path(temp) / "a.yml", Path(temp) / "b.yml"
            a.touch()
            b.touch()
            calls = []

            for falsche_stufe, falscher_name in (
                ("A", "archiv_probe_daten"),
                ("B", "archiv_probe_daten"),
            ):
                with self.subTest(stufe=falsche_stufe):
                    calls.clear()

                    def run(args):
                        calls.append(args)
                        if args[-3:] == ["config", "--format", "json"]:
                            stufe = (
                                "A" if args[args.index("--file") + 1] == str(a.resolve()) else "B"
                            )
                            modell = compose_volumenmodell(stufe)
                            if stufe == falsche_stufe:
                                modell["volumes"]["daten"]["name"] = falscher_name
                            return json.dumps(modell)
                        raise AssertionError("Ungeprüfte Volumes dürfen nicht inventarisiert werden.")

                    docker = FakeDocker()
                    docker.run = run
                    meldung = (
                        "freigegebenen A-Volume-Namen"
                        if falsche_stufe == "A"
                        else "freigegebenen B-Volume-Namen"
                    )
                    with self.assertRaisesRegex(WechselFehler, meldung):
                        volumen.pruefe_neue_volumen(docker, a, b, "archiv")
                    with self.assertRaisesRegex(WechselFehler, meldung):
                        volumen.entferne_alte_volumen(docker, a, b, "archiv", loeschen=True)
                    self.assertFalse(any(args[:2] in (["volume", "ls"], ["volume", "rm"])
                                         for args in calls))

    def test_volumen_cli_verweigert_falschen_rechner_vor_dockerzugriff(self):
        with patch("tools.wechsel.gemeinsam.socket.gethostname", return_value="target-host"), patch(
            "tools.wechsel.volumen.Docker"
        ) as docker:
            with self.assertRaises(SystemExit) as fehler:
                volumen.main([
                    "pruefen", "--stufe-a-compose", "a.yml", "--stufe-b-compose", "b.yml",
                    "--projekt", "archiv", "--rechner-bestaetigen", "other-host",
                ])
        self.assertEqual(2, fehler.exception.code)
        docker.assert_not_called()

    def test_volumenpruefung_verweigert_probe_projekt_vor_composezugriff(self):
        docker = FakeDocker()
        with self.assertRaisesRegex(WechselFehler, "freigegebene Compose-Projekt archiv"):
            volumen.pruefe_neue_volumen(docker, "a.yml", "b.yml", "archiv-probe")
        self.assertEqual([], docker.calls)

    def test_neue_volumen_die_bereits_existieren_blockieren(self):
        with tempfile.TemporaryDirectory() as temp:
            a, b = Path(temp) / "a.yml", Path(temp) / "b.yml"
            a.touch()
            b.touch()

            def run(args):
                if args[-3:] == ["config", "--format", "json"]:
                    stufe = "A" if args[args.index("--file") + 1] == str(a.resolve()) else "B"
                    return json.dumps(compose_volumenmodell(stufe))
                return "archiv_daten_b\n"

            docker = FakeDocker()
            docker.run = run
            with self.assertRaisesRegex(WechselFehler, "existiert bereits"):
                volumen.pruefe_neue_volumen(docker, a, b, "archiv")

    def test_alte_volumen_arbeiten_mit_pr757_und_wiederaufnahme_nach_teilfehler(self):
        with tempfile.TemporaryDirectory() as temp:
            a, b = Path(temp) / "a.yml", Path(temp) / "b.yml"
            a.touch()
            b.touch()
            alte = {alias: compose_volumenmodell("A")["volumes"][alias]["name"] for alias in volumen.ALIASE}
            neue = {alias: compose_volumenmodell("B")["volumes"][alias]["name"] for alias in volumen.ALIASE}
            loeschbar = {alte[alias] for alias in volumen.NEU_ALIASE}
            vorhanden = set(loeschbar) | set(neue.values())
            calls = []

            def run(args):
                calls.append(args)
                if args[-3:] == ["config", "--format", "json"]:
                    stufe = "A" if args[args.index("--file") + 1] == str(a.resolve()) else "B"
                    return json.dumps(compose_volumenmodell(stufe))
                if args[:2] == ["volume", "ls"]:
                    return "\n".join(sorted(vorhanden))
                if args[:2] == ["volume", "rm"]:
                    vorhanden.discard(args[2])
                    return args[2]
                if args[:2] == ["volume", "inspect"]:
                    name = args[2]
                    alias = next(alias for alias, volume in [*alte.items(), *neue.items()] if volume == name)
                    project = "archiv"
                    return json.dumps([{"Labels": {
                        volumen.PROJEKT_LABEL: project,
                        volumen.VOLUMEN_LABEL: alias,
                    }}])
                if args[:2] == ["ps", "-aq"]:
                    return ""
                return ""

            docker = FakeDocker()
            docker.run = run
            volumen.entferne_alte_volumen(docker, a, b, "archiv")
            self.assertFalse(any(args[:2] == ["volume", "rm"] for args in calls))
            self.assertIn(alte["eingang"], vorhanden)
            docker.run = run
            vorhanden.remove(alte["daten"])
            volumen.entferne_alte_volumen(docker, a, b, "archiv", loeschen=True)
            self.assertNotIn(alte["daten"], vorhanden)
            self.assertFalse(loeschbar & vorhanden)
            self.assertIn(alte["eingang"], vorhanden)

    def test_volumen_pruefung_verweigert_vertedrehte_stufen(self):
        with tempfile.TemporaryDirectory() as temp:
            a, b = Path(temp) / "a.yml", Path(temp) / "b.yml"
            a.touch()
            b.touch()

            def run(args):
                if args[-3:] == ["config", "--format", "json"]:
                    stufe = "B" if args[args.index("--file") + 1] == str(a.resolve()) else "A"
                    return json.dumps(compose_volumenmodell(stufe))
                raise AssertionError("Bei falscher Stufe darf keine Volumenliste gelesen werden.")

            docker = FakeDocker()
            docker.run = run
            with self.assertRaisesRegex(WechselFehler, "Erwartet wurde Stufe A"):
                volumen.pruefe_neue_volumen(docker, a, b, "archiv")

    def test_fremde_b_volume_labels_blockieren_alte_bereinigung(self):
        with tempfile.TemporaryDirectory() as temp:
            a, b = Path(temp) / "a.yml", Path(temp) / "b.yml"
            a.touch()
            b.touch()
            alte = {alias: compose_volumenmodell("A")["volumes"][alias]["name"] for alias in volumen.ALIASE}
            neue = {alias: compose_volumenmodell("B")["volumes"][alias]["name"] for alias in volumen.ALIASE}
            vorhanden = {alte[alias] for alias in volumen.NEU_ALIASE} | set(neue.values())

            def run(args):
                if args[-3:] == ["config", "--format", "json"]:
                    stufe = "A" if args[args.index("--file") + 1] == str(a.resolve()) else "B"
                    return json.dumps(compose_volumenmodell(stufe))
                if args[:2] == ["volume", "ls"]:
                    return "\n".join(sorted(vorhanden))
                if args[:2] == ["volume", "inspect"]:
                    return json.dumps([{"Labels": {
                        volumen.PROJEKT_LABEL: "wrong-project",
                        volumen.VOLUMEN_LABEL: "daten",
                    }}])
                raise AssertionError("Fremde Eigentümerschaft muss vor Containerprüfung abbrechen.")

            docker = FakeDocker()
            docker.run = run
            with self.assertRaisesRegex(WechselFehler, "gehört nicht eindeutig"):
                volumen.entferne_alte_volumen(docker, a, b, "archiv", loeschen=True)


if __name__ == "__main__":
    unittest.main()

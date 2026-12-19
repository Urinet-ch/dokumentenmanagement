import hashlib
import os
import pathlib
import subprocess
import tempfile
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "tools/restore_uebung.sh"
IMAGE_SCRIPT = ROOT / "tools/restore_uebung_images.sh"
DOCKER_CONFIG = '{"name":"archiv-restore-uebung","networks":{"intern":{"internal":true}},"services":{}}'


class RestoreUebungTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(dir=ROOT)
        self.addCleanup(self.temp.cleanup)
        self.root = pathlib.Path(self.temp.name)
        self.run = self.root / "ausgewaehlter-lauf"
        self.cleartext = self.root / "klartext"
        self.run.mkdir()
        (self.cleartext / "kette").mkdir(parents=True)
        (self.run / "FERTIG").write_text("fertig\n", encoding="utf-8")
        (self.run / "LAUF-MANIFEST").write_text("", encoding="utf-8")
        self.arbeit = self.root / "arbeit"
        self.bin = self.root / "bin"
        self.bin.mkdir()
        docker = self.bin / "docker"
        docker.write_text(
            "#!/bin/sh\n"
            "case \"$*\" in\n"
            "  'context inspect --format {{.Endpoints.docker.Host}}') printf '%s\\n' 'unix:///var/run/docker.sock' ;;\n"
            "  'ps -aq --filter label=com.docker.compose.project=archiv-restore-uebung'|"
            "'volume ls -q --filter label=com.docker.compose.project=archiv-restore-uebung'|"
            "'network ls -q --filter label=com.docker.compose.project=archiv-restore-uebung') ;;\n"
            "  *' config --format json') printf '%s\\n' '" + DOCKER_CONFIG + "' ;;\n"
            "  'image inspect archiv:restore-roundtrip-archiv-restore-uebung') exit 1 ;;\n"
            "  'image inspect archiv:restore-roundtrip-kc-archiv-restore-uebung') "
            "[ \"${DOCKER_OCCUPIED_KEYCLOAK:-}\" = 1 ] ;;\n"
            "  'image inspect archiv:source-api'|'image inspect archiv:source-keycloak') ;;\n"
            "  'image tag '*) ;;\n"
            "  'image save --output '*) output=${4}; printf 'synthetic image\\n' > \"$output\" ;;\n"
            "  'image load --input '*) test -s \"${4}\" ;;\n"
            "  *) printf 'unerwarteter Docker-Aufruf: %s\\n' \"$*\" >&2; exit 2 ;;\n"
            "esac\n",
            encoding="utf-8",
        )
        docker.chmod(0o755)
        uname = self.bin / "uname"
        uname.write_text("#!/bin/sh\nprintf 'Darwin\\n'\n", encoding="utf-8")
        uname.chmod(0o755)
        self.env = os.environ.copy()
        self.env["PATH"] = f"{self.bin}:{os.environ['PATH']}"
        self.env["TMPDIR"] = str(self.root)
        self.create_guide_output()

    def create_guide_output(self, tenant="urinet"):
        key = self.run / "manifest.key.age"
        encrypted = [
            ("db", "-", "-", "archiv.dump.age", b"db cipher"),
            ("keycloak", "-", "-", "keycloak.dump.age", b"keycloak cipher"),
            ("realm", "-", "-", "keycloak-realm.tar.age", b"realm cipher"),
            ("schluessel", "-", "-", "manifest.key.age", b"key cipher"),
            ("inventar", tenant, "-", f"inventar-{tenant}.jsonl.age", b"inventory cipher"),
            ("bucket", tenant, "0", f"bucket-{tenant}.bin.age", b"bucket cipher"),
        ]
        key.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(
            ["openssl", "genpkey", "-algorithm", "Ed25519", "-out", str(key)],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        (self.cleartext / "archiv.dump").write_bytes(b"synthetic database")
        (self.cleartext / "keycloak.dump").write_bytes(b"synthetic keycloak")
        (self.cleartext / "keycloak-realm.tar").write_bytes(b"synthetic realm")
        (self.cleartext / "manifest.key").write_bytes(key.read_bytes())
        (self.cleartext / f"inventar-{tenant}.jsonl").write_text('{"version":"V2"}\n', encoding="utf-8")
        (self.cleartext / "kette" / f"{tenant}-0.bin").write_bytes(b"synthetic bucket")
        lines = ["urinet-probe-lauf-v1\tlauf-test-01"]
        sums = []
        for art, mandant, position, name, data in encrypted:
            path = self.run / name
            path.write_bytes(data)
            digest = hashlib.sha256(data).hexdigest()
            lines.append(f"{art}\t{mandant}\t{position}\t{digest}")
            sums.append(f"{digest}  {name}")
        (self.run / "LAUF-MANIFEST").write_text("\n".join(lines) + "\n", encoding="utf-8")
        (self.run / "SHA256SUMS").write_text("\n".join(sums) + "\n", encoding="utf-8")

    def aufruf(self, *args, env=None):
        return subprocess.run(
            ["bash", str(SCRIPT), *map(str, args)], text=True,
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=env or self.env,
        )

    def vorbereiten(self, stage="A"):
        return self.aufruf("vorbereiten", self.arbeit, self.run, self.cleartext, stage)

    def test_vorbereiten_verwendet_ausgabeformat_der_anleitung(self):
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertIn("schluessel\t-\t-\t", (self.arbeit / "entschluesselt-probe/index").read_text())
        self.assertTrue((self.arbeit / "entschluesselt-probe/archiv.dump").is_file() is False)
        hashes = [line.split("\t")[3] for line in (self.arbeit / "entschluesselt-probe/index").read_text().splitlines()]
        self.assertTrue(all((self.arbeit / "entschluesselt-probe" / digest).is_file() for digest in hashes))
        self.assertTrue((self.cleartext / "archiv.dump").is_file())
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())

    def test_vorbereiten_uebernimmt_synthetische_test_ca(self):
        test_ca = self.cleartext.parent / "tsa-test-ca.pem"
        test_ca.write_text("synthetische Test-CA\n", encoding="utf-8")
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertEqual((self.arbeit / "secrets/tsa_test_ca").read_text(encoding="utf-8"),
                         test_ca.read_text(encoding="utf-8"))
        self.assertTrue((self.arbeit / ".restore-test-tsa").is_file())
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)

    def test_ungueltiger_lauf_hinterlaesst_keine_arbeitsdateien(self):
        (self.run / "LAUF-MANIFEST").write_text("ungueltig\n", encoding="utf-8")
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 1)
        self.assertFalse(self.arbeit.exists())

    def test_fehlender_klartext_wird_vorbereitung_sicher_abgelehnt(self):
        (self.cleartext / "keycloak.dump").unlink()
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn("Klartext keycloak.dump fehlt", ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())

    def test_veraenderte_verschluesselte_datei_wird_ueber_sha256_abgelehnt(self):
        (self.run / "archiv.dump.age").write_text("verändert\n", encoding="utf-8")
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn("Prüfsumme", ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())

    def test_stufe_b_verlangt_repository_manifest_schluessel(self):
        ergebnis = self.vorbereiten(stage="B")
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn("stimmt nicht mit dem öffentlichen Schlüssel", ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())

    def test_aufraeumen_entfernt_unvollstaendige_vorbereitung(self):
        lock = ROOT / ".restore-uebung.lock"
        lock.mkdir()
        (lock / "markierung").write_text("a" * 64 + "\n", encoding="ascii")
        (lock / "arbeitsverzeichnis").write_text(f"{self.arbeit}\n", encoding="utf-8")
        (self.arbeit / "secrets").mkdir(parents=True)
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())
        self.assertFalse(lock.exists())

    def test_aufraeumen_verweigert_fremdes_verzeichnis(self):
        self.arbeit.mkdir()
        fremd = self.arbeit / "fremd"
        fremd.write_text("unberuehrt", encoding="utf-8")
        self.assertEqual(self.aufruf("aufraeumen", self.arbeit).returncode, 1)
        self.assertEqual(fremd.read_text(encoding="utf-8"), "unberuehrt")

    def test_vorbereiten_verweigert_ungueltigen_mandanten(self):
        manifest = self.run / "LAUF-MANIFEST"
        manifest.write_text(manifest.read_text(encoding="utf-8").replace(
            "inventar\turinet\t-", "inventar\t../fremd\t-"), encoding="utf-8")
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn("ungültigen Mandanten", ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())

    def test_pruefen_verweigert_nicht_eingespielte_sicherung(self):
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        try:
            ergebnis = self.aufruf("pruefen", self.arbeit)
            self.assertEqual(ergebnis.returncode, 1)
            self.assertIn("NICHT BESTANDEN", ergebnis.stderr)
        finally:
            ergebnis = self.aufruf("aufraeumen", self.arbeit)
            self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)

    def test_image_export_prueft_pruefsummen_vor_docker_load(self):
        images = self.root / "images"
        api = "archiv:source-api"
        keycloak = "archiv:source-keycloak"
        export = subprocess.run(
            ["bash", str(IMAGE_SCRIPT), "export", str(images), "archiv-restore-uebung", api, keycloak],
            text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=self.env,
        )
        self.assertEqual(export.returncode, 0, export.stderr)
        pruefung = subprocess.run(
            ["bash", str(IMAGE_SCRIPT), "pruefen", str(images)],
            text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=self.env,
        )
        self.assertEqual(pruefung.returncode, 0, pruefung.stderr)
        archiv = images / "archiv-api.tar"
        archiv.chmod(0o644)
        archiv.write_text("changed image\n", encoding="utf-8")
        laden = subprocess.run(
            ["bash", str(IMAGE_SCRIPT), "laden", str(images)],
            text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=self.env,
        )
        self.assertEqual(laden.returncode, 1)
        self.assertIn("Prüfsumme", laden.stderr)
        archiv.write_text("synthetic image\n", encoding="utf-8")
        archiv.chmod(0o444)
        laden = subprocess.run(
            ["bash", str(IMAGE_SCRIPT), "laden", str(images)],
            text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=self.env,
        )
        self.assertEqual(laden.returncode, 0, laden.stderr)

    def test_image_export_prueft_beide_ziel_tags_vor_dem_taggen(self):
        images = self.root / "images"
        export = subprocess.run(
            [
                "bash", str(IMAGE_SCRIPT), "export", str(images),
                "archiv-restore-uebung", "archiv:source-api", "archiv:source-keycloak",
            ],
            text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
            env={**self.env, "DOCKER_OCCUPIED_KEYCLOAK": "1"},
        )
        self.assertEqual(export.returncode, 1)
        self.assertIn("Keycloak-Image-Tag ist bereits belegt", export.stderr)
        self.assertFalse(images.exists())


if __name__ == "__main__":
    unittest.main()

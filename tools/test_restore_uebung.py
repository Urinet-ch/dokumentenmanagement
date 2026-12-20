import hashlib
import io
import json
import os
import pathlib
import subprocess
import tarfile
import tempfile
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "tools/restore_uebung.sh"
IMAGE_SCRIPT = ROOT / "tools/restore_uebung_images.sh"
DOCKER_CONFIG = json.dumps({
    "name": "archiv-restore-uebung",
    "networks": {"intern": {"internal": True}},
    "services": {
        name: {"image": image, "labels": {"ch.urinet.restore-uebung": "__MARK__"}}
        for name, image in (
            ("db", "test-db"), ("minio", "test-minio"),
            ("restore", "test-api"), ("keycloak", "test-keycloak"),
        )
    },
})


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
        self.image_archive = self.root / "image.tar"
        self.write_image_archive(self.image_archive, "arm64")
        docker = self.bin / "docker"
        docker.write_text(
            "#!/bin/sh\n"
            "case \"$*\" in\n"
            "  'context inspect --format {{.Endpoints.docker.Host}}') printf '%s\\n' 'unix:///var/run/docker.sock' ;;\n"
            "  'info --format {{.Architecture}}') printf '%s\\n' 'aarch64' ;;\n"
            "  'ps -aq --filter label=com.docker.compose.project=archiv-restore-uebung'|"
            "'volume ls -q --filter label=com.docker.compose.project=archiv-restore-uebung'|"
            "'network ls -q --filter label=com.docker.compose.project=archiv-restore-uebung') ;;\n"
            "  *'ps -aq --filter label=ch.urinet.restore-uebung='*) "
            "[ \"${DOCKER_LEFTOVER_CONTAINER:-}\" != 1 ] || printf 'container-id\\n' ;;\n"
            "  *'volume ls -q --filter label=ch.urinet.restore-uebung='*) "
            "[ ! -f \"$(dirname \"$0\")/leftover-volume\" ] || printf 'volume-id\\n' ;;\n"
            "  *'network ls -q --filter label=ch.urinet.restore-uebung='*) "
            "[ \"${DOCKER_LEFTOVER_NETWORK:-}\" != 1 ] || printf 'network-id\\n' ;;\n"
            "  *' config --format json') printf '%s\\n' '" + DOCKER_CONFIG + "' | sed \"s/__MARK__/$ARCHIV_RESTORE_MARKIERUNG/g\" ;;\n"
            "  'run --rm --pull never --network none '*) [ ! -f \"$(dirname \"$0\")/mount-fail\" ] ;;\n"
            "  *' down --volumes --remove-orphans') ;;\n"
            "  'image inspect archiv:restore-roundtrip-archiv-restore-uebung') exit 1 ;;\n"
            "  'image inspect archiv:restore-roundtrip-kc-archiv-restore-uebung') "
            "[ \"${DOCKER_OCCUPIED_KEYCLOAK:-}\" = 1 ] ;;\n"
            "  'image inspect archiv:source-api'|'image inspect archiv:source-keycloak') ;;\n"
            "  'image inspect test-db'|'image inspect test-minio'|'image inspect test-api'|'image inspect test-keycloak') "
            "[ ! -f \"$(dirname \"$0\")/missing-$3\" ] ;;\n"
            "  'image tag '*) ;;\n"
            "  'image save --output '*) cp \"$MOCK_IMAGE_ARCHIVE\" \"$4\" ;;\n"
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
        self.env["MOCK_IMAGE_ARCHIVE"] = str(self.image_archive)
        self.create_guide_output()

    @staticmethod
    def write_image_archive(path, architecture):
        with tarfile.open(path, "w") as archive:
            for name, value in (
                ("manifest.json", [{"Config": "config.json"}]),
                ("config.json", {"architecture": architecture, "os": "linux"}),
            ):
                data = json.dumps(value).encode()
                member = tarfile.TarInfo(name)
                member.size = len(data)
                archive.addfile(member, io.BytesIO(data))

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
        self.assertEqual("archiv-restore-uebung\n", (self.arbeit / ".projekt").read_text())
        self.assertEqual(
            "archiv-restore-uebung\n",
            (ROOT / ".restore-uebung.lock/projekt").read_text(),
        )
        self.assertTrue((self.arbeit / "entschluesselt-probe/archiv.dump").is_file() is False)
        hashes = [line.split("\t")[3] for line in (self.arbeit / "entschluesselt-probe/index").read_text().splitlines()]
        self.assertTrue(all((self.arbeit / "entschluesselt-probe" / digest).is_file() for digest in hashes))
        self.assertTrue((self.cleartext / "archiv.dump").is_file())
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())

    def test_aufraeumen_lehnt_abweichenden_projektnamen_ab(self):
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        env = {**self.env, "ARCHIV_RESTORE_UEBUNG_PROJEKT": "anderes-projekt"}
        ergebnis = self.aufruf("aufraeumen", self.arbeit, env=env)
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn("weicht von der Vorbereitung ab", ergebnis.stderr)
        self.assertTrue(self.arbeit.is_dir())
        self.assertTrue((ROOT / ".restore-uebung.lock").is_dir())
        self.assertEqual(0, self.aufruf("aufraeumen", self.arbeit).returncode)

    def test_arbeitsverzeichnis_mit_schraegstrich(self):
        ergebnis = self.aufruf("vorbereiten", f"{self.arbeit}/", self.run, self.cleartext, "A")
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        ergebnis = self.aufruf("aufraeumen", f"{self.arbeit}/")
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)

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

    def test_vorbereiten_meldet_nicht_freigegebenen_docker_pfad(self):
        (self.bin / "mount-fail").touch()
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn("Gib den Ordner in Docker frei", ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())

    def test_fehlende_images_vor_der_pfadpruefung_melden(self):
        (self.bin / "mount-fail").touch()
        for image, schritt in (("test-db", "docker-pull"), ("test-minio", "docker-pull"),
                               ("test-api", "laden"), ("test-keycloak", "laden")):
            with self.subTest(image=image):
                marker = self.bin / f"missing-{image}"
                marker.touch()
                try:
                    ergebnis = self.vorbereiten()
                    self.assertEqual(ergebnis.returncode, 1)
                    self.assertIn(image, ergebnis.stderr)
                    self.assertIn(schritt, ergebnis.stderr)
                    self.assertNotIn("Gib den Ordner in Docker frei", ergebnis.stderr)
                    self.assertFalse(self.arbeit.exists())
                finally:
                    marker.unlink()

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
        (lock / "projekt").write_text("archiv-restore-uebung\n", encoding="ascii")
        (self.arbeit / ".projekt").write_text("archiv-restore-uebung\n", encoding="ascii")
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())
        self.assertFalse(lock.exists())

    def test_aufraeumen_vor_geschriebenem_projekt(self):
        mkdir = self.bin / "mkdir"
        mkdir.write_text(
            '#!/bin/sh\n/bin/mkdir "$@" || exit $?\n'
            f'[ "$4" != "{self.arbeit}" ] || kill -KILL "$PPID"\n',
            encoding="utf-8",
        )
        mkdir.chmod(0o755)
        ergebnis = self.vorbereiten()
        self.assertNotEqual(ergebnis.returncode, 0)
        mkdir.unlink()
        lock = ROOT / ".restore-uebung.lock"
        self.assertTrue(lock.is_dir())
        self.assertTrue(self.arbeit.is_dir())
        self.assertFalse((self.arbeit / ".projekt").exists())
        fremd = self.arbeit / "fremd"
        fremd.write_text("unberührt", encoding="utf-8")
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn(str(fremd), ergebnis.stderr)
        self.assertTrue(lock.exists())
        self.assertEqual(fremd.read_text(encoding="utf-8"), "unberührt")
        fremd.unlink()
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())
        self.assertFalse(lock.exists())

    def test_aufraeumen_vor_geschriebenem_projekt_auch_bei_leerer_datei(self):
        for markierung, projekt in (("", None), ("a" * 64, ""), ("a" * 64, "archiv-restore")):
            with self.subTest(markierung=markierung, projekt=projekt):
                lock = ROOT / ".restore-uebung.lock"
                lock.mkdir()
                (lock / "markierung").write_text("a" * 64 + "\n", encoding="ascii")
                (lock / "arbeitsverzeichnis").write_text(f"{self.arbeit}\n", encoding="utf-8")
                (lock / "projekt").write_text("archiv-restore-uebung\n", encoding="ascii")
                self.arbeit.mkdir()
                (self.arbeit / ".restore-uebung").write_text(markierung, encoding="ascii")
                if projekt is not None:
                    (self.arbeit / ".projekt").write_text(projekt, encoding="ascii")
                ergebnis = self.aufruf("aufraeumen", self.arbeit)
                self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
                self.assertFalse(self.arbeit.exists())
                self.assertFalse(lock.exists())

    def test_aufraeumen_entfernt_finder_datei_aber_keine_unbekannte_datei(self):
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        (self.arbeit / ".DS_Store").touch()
        fremd = self.arbeit / "fremd"
        fremd.write_text("unberührt", encoding="utf-8")
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn(str(fremd), ergebnis.stderr)
        self.assertEqual(fremd.read_text(encoding="utf-8"), "unberührt")
        self.assertTrue((ROOT / ".restore-uebung.lock").exists())
        fremd.unlink()
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())

    def test_aufraeumen_meldet_keinen_erfolg_mit_markiertem_rest(self):
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        (self.arbeit / ".gestartet").touch()
        (self.bin / "leftover-volume").touch()
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn("Markierte volume sind übrig", ergebnis.stderr)
        self.assertNotIn("Übungsdaten entfernt", ergebnis.stdout)
        self.assertTrue(self.arbeit.is_dir())
        (self.bin / "leftover-volume").unlink()
        self.assertEqual(0, self.aufruf("aufraeumen", self.arbeit).returncode)

    def test_vorbereiten_verlangt_ed25519_und_meldet_abhilfe(self):
        openssl = self.bin / "openssl"
        openssl.write_text("#!/bin/sh\nexit 1\n", encoding="utf-8")
        openssl.chmod(0o755)
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 1)
        self.assertIn("OpenSSL unterstützt Ed25519 nicht", ergebnis.stderr)
        self.assertIn("OpenSSL 3 installieren und prüfen", ergebnis.stderr)
        anleitung = (ROOT / "docs/betrieb/restore-uebung.md").read_text(encoding="utf-8")
        self.assertIn("/opt/homebrew/bin/brew install openssl@3", anleitung)
        self.assertIn('export PATH="/opt/homebrew/opt/openssl@3/bin:$PATH"', anleitung)
        self.assertIn("openssl genpkey -algorithm Ed25519", anleitung)
        self.assertFalse(self.arbeit.exists())
        self.assertFalse((ROOT / ".restore-uebung.lock").exists())

    def test_anleitung_nennt_schreibgeschuetzte_sammlung_beim_aufraeumen(self):
        anleitung = (ROOT / "docs/betrieb/restore-uebung.md").read_text(encoding="utf-8")
        aufraeumen = anleitung.split("## Aufräumen\n", 1)[1].split("\n## ", 1)[0]
        self.assertIn("`sammlung/`", aufraeumen)
        self.assertIn("schreibgeschützt", aufraeumen)

    def test_aufraeumen_verweigert_fremdes_verzeichnis(self):
        self.arbeit.mkdir()
        fremd = self.arbeit / "fremd"
        fremd.write_text("unberuehrt", encoding="utf-8")
        self.assertEqual(self.aufruf("aufraeumen", self.arbeit).returncode, 1)
        self.assertEqual(fremd.read_text(encoding="utf-8"), "unberuehrt")

    def test_aufraeumen_schreibgeschuetzt_ohne_symlinks_zu_verfolgen(self):
        ergebnis = self.vorbereiten()
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        fremd = self.root / "fremd"
        fremd.mkdir(mode=0o500)
        (self.arbeit / "entschluesselt-probe" / "verweis").symlink_to(fremd)
        (self.arbeit / "entschluesselt-probe").chmod(0o500)
        (self.arbeit / "secrets").chmod(0o500)
        ergebnis = self.aufruf("aufraeumen", self.arbeit)
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertFalse(self.arbeit.exists())
        self.assertEqual(fremd.stat().st_mode & 0o777, 0o500)
        fremd.chmod(0o700)

    def test_probe_rechte_ohne_symlinks_zu_verfolgen(self):
        temp = self.root / "probe"
        temp.mkdir()
        innen = temp / "lauf"
        innen.mkdir()
        fremd = self.root / "fremd"
        fremd.mkdir(mode=0o500)
        (innen / "verweis").symlink_to(fremd)
        innen.chmod(0o500)
        helper = ROOT / "tools/restore_uebung_rechte.sh"
        ergebnis = subprocess.run(
            ["bash", "-c", 'source "$1"; restore_verzeichnisse_schreibbar "$2"', "_", str(helper), str(temp)],
            text=True, capture_output=True,
        )
        self.assertEqual(ergebnis.returncode, 0, ergebnis.stderr)
        self.assertEqual(innen.stat().st_mode & 0o700, 0o700)
        self.assertEqual(fremd.stat().st_mode & 0o777, 0o500)
        fremd.chmod(0o700)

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
        archiv.write_bytes(self.image_archive.read_bytes())
        archiv.chmod(0o444)
        laden = subprocess.run(
            ["bash", str(IMAGE_SCRIPT), "laden", str(images)],
            text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=self.env,
        )
        self.assertEqual(laden.returncode, 0, laden.stderr)

    def test_image_laden_verweigert_falsche_architektur(self):
        self.write_image_archive(self.image_archive, "amd64")
        images = self.root / "images"
        export = subprocess.run(
            ["bash", str(IMAGE_SCRIPT), "export", str(images), "archiv-restore-uebung",
             "archiv:source-api", "archiv:source-keycloak"],
            text=True, capture_output=True, env=self.env,
        )
        self.assertEqual(export.returncode, 0, export.stderr)
        laden = subprocess.run(
            ["bash", str(IMAGE_SCRIPT), "laden", str(images)],
            text=True, capture_output=True, env=self.env,
        )
        self.assertEqual(laden.returncode, 1)
        self.assertIn("Architektur", laden.stderr)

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

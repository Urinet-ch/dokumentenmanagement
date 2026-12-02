"""Optionaler SQL-Trockenlauf auf eigener PostgreSQL-Instanz, keine Ports."""

import os
import csv
import base64
import hashlib
import hmac
import io
import subprocess
import tempfile
import time
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

import bestand
import auftrags_export
import auftragsauswertung
from uuid import UUID, uuid4


def scram_verifier():
    salt = b"archiv-last-sql-test"
    password = b"synthetic-test-only"
    abgeleitet = hashlib.pbkdf2_hmac("sha256", password, salt, 4096)
    client_key = hmac.new(abgeleitet, b"Client Key", hashlib.sha256).digest()
    stored_key = hashlib.sha256(client_key).digest()
    server_key = hmac.new(abgeleitet, b"Server Key", hashlib.sha256).digest()
    def b64(wert):
        return base64.b64encode(wert).decode("ascii")

    return f"SCRAM-SHA-256$4096:{b64(salt)}${b64(stored_key)}:{b64(server_key)}"


@unittest.skipUnless(os.environ.get("LAST_TEST_DB_IMAGE"), "Kein Image für optionalen SQL-Trockenlauf gewählt")
class SqlTest(unittest.TestCase):
    def test_sql_mit_dokument_schema_und_rueckbau(self):
        image = os.environ["LAST_TEST_DB_IMAGE"]
        subprocess.run(["docker", "image", "inspect", image], check=True, capture_output=True)
        volume = f"archiv-last-test-{uuid4().hex}"
        container = None
        volume_created = False
        secrets_dir = tempfile.TemporaryDirectory(prefix="archiv-last-secrets-")
        secrets_path = Path(secrets_dir.name)
        try:
            secrets_path.chmod(0o755)
            for name in ("archiv_db_owner_scram", "archiv_db_app_scram", "keycloak_db_scram"):
                datei = secrets_path / name
                datei.write_text(scram_verifier() + "\n", encoding="ascii")
                datei.chmod(0o444)
            vorhanden = subprocess.run(["docker", "volume", "inspect", volume], capture_output=True)
            self.assertNotEqual(vorhanden.returncode, 0, "Wegwerf-Volume besteht bereits.")
            subprocess.run(["docker", "volume", "create", volume], check=True, capture_output=True)
            volume_created = True
            container = subprocess.check_output(
                ["docker", "run", "-d", "--network", "none", "--read-only", "--user", "999:999",
                 "--memory", "256m", "--cpus", "0.3",
                 "--mount", f"type=volume,source={volume},target=/var/lib/postgresql/data",
                 "--mount", f"type=bind,source={secrets_path},target=/run/secrets,readonly",
                 "--tmpfs", "/var/run/postgresql:uid=999,gid=999",
                 "--tmpfs", "/tmp", "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
                 "-e", "POSTGRES_HOST_AUTH_METHOD=trust", image,
                 "postgres", "-c", "shared_buffers=16MB"], text=True).strip()
            for _ in range(60):
                bereit = subprocess.run(
                    ["docker", "exec", container, "pg_isready", "-h", "127.0.0.1", "-U", "postgres", "-d", "archiv"],
                    capture_output=True)
                if bereit.returncode == 0:
                    break
                time.sleep(1)
            else:
                logs = subprocess.run(["docker", "logs", container], capture_output=True, text=True)
                self.fail(f"Wegwerf-Datenbank nicht bereit: {logs.stdout}{logs.stderr}")
            repo = Path(__file__).resolve().parents[2]
            xml = ET.parse(repo / "backend/src/main/resources/db/mandant/changesets/005-dokument.xml")
            ns = {"db": "http://www.liquibase.org/xml/ns/dbchangelog"}
            schema = "\n".join(k.text.rstrip().rstrip(";") + ";" for k in xml.findall(".//db:sql", ns))
            init = """CREATE TABLE public.mandant (code text, bucket text);
INSERT INTO public.mandant VALUES ('last','urinet-archiv-a-last');
CREATE TABLE public.auftrag (id bigint);
CREATE SCHEMA m_last; SET search_path=m_last,public;
CREATE TABLE m_last.ki_texte (id integer PRIMARY KEY, ki_freigegeben boolean NOT NULL);
INSERT INTO m_last.ki_texte VALUES (1, false);
CREATE TABLE dokumentart(code text PRIMARY KEY);
""" + "INSERT INTO dokumentart VALUES " + ",".join(f"('{art}')" for art in bestand.ARTEN) + \
                ";\n" + schema + "\nALTER TABLE dokument ADD COLUMN dateiname text;\n"
            def psql(sql):
                return subprocess.run(["docker", "exec", "-i", container, "psql", "-U", "postgres",
                                       "-v", "ON_ERROR_STOP=1", "-q"], input=sql, text=True,
                                      capture_output=True, timeout=120)
            lauf = psql(init + bestand.sql())
            self.assertEqual(lauf.returncode, 0, lauf.stderr)
            self.assertIn("50000", lauf.stdout)
            self.assertNotEqual(psql(bestand.sql()).returncode, 0, "Bestehender Bestand muss geschützt sein.")
            self.assertEqual(psql(bestand.kontroll_sql()).returncode, 0)
            self.assertEqual(psql("""
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM m_last.dokument d JOIN m_last.dokument_finanz f ON f.dokument_id=d.id
            WHERE (d.art='AUSGANGSRECHNUNG' AND f.richtung<>'EINNAHME')
               OR (d.art='LIEFERANTENBELEG' AND f.richtung<>'AUSGABE')
               OR d.art NOT IN ('AUSGANGSRECHNUNG','LIEFERANTENBELEG'))
 THEN RAISE EXCEPTION 'Unpassende synthetische Finanzfelder'; END IF;
END $$;
""").returncode, 0)
            auftraege = """
ALTER TABLE public.auftrag ADD COLUMN status text, ADD COLUMN versuche int,
 ADD COLUMN mandant text, ADD COLUMN typ text, ADD COLUMN nutzlast jsonb,
 ADD COLUMN gestartet timestamptz, ADD COLUMN beendet timestamptz;
INSERT INTO public.auftrag
SELECT n*2, 'FERTIG', 0, 'last', 'VERARBEITEN',
 jsonb_build_object('dokumentId', md5('archiv-last-' || n)::uuid),
 '2026-01-01T00:00:00Z'::timestamptz,
 '2026-01-01T00:00:30Z'::timestamptz
FROM generate_series(1,50) n;
UPDATE m_last.dokument SET status='EINGANGSKORB', volltext='Synthetischer OCR-Text', seiten=1
 WHERE id IN (SELECT md5('archiv-last-' || n)::uuid FROM generate_series(1,50) n);
"""
            self.assertEqual(psql(auftraege).returncode, 0)
            ids = [str(UUID(hashlib.md5(f"archiv-last-{n}".encode()).hexdigest())) for n in range(1, 51)]
            export = psql(auftrags_export.sql(ids))
            self.assertEqual(export.returncode, 0, export.stderr)
            zeilen = list(csv.DictReader(io.StringIO(export.stdout)))
            self.assertTrue(auftragsauswertung.auswerten(zeilen)["bestanden"])
            self.assertEqual(zeilen[0]["ki_status"], "NICHT_GEMESSEN")
            self.assertEqual(zeilen[0]["auftraege"], "1")
            self.assertEqual(psql("UPDATE m_last.ki_texte SET ki_freigegeben=true WHERE id=1;").returncode, 0)
            export = psql(auftrags_export.sql(ids))
            self.assertEqual(export.returncode, 0, export.stderr)
            with self.assertRaises(ValueError):
                auftragsauswertung.auswerten(list(csv.DictReader(io.StringIO(export.stdout))))
            self.assertEqual(psql("UPDATE m_last.ki_texte SET ki_freigegeben=false WHERE id=1;").returncode, 0)
            self.assertEqual(psql("""
INSERT INTO public.auftrag
SELECT 999, 'FERTIG', 0, 'last', 'KI_VORSCHLAG',
 jsonb_build_object('dokumentId', md5('archiv-last-1')::uuid),
 '2026-01-01T00:00:00Z'::timestamptz, '2026-01-01T00:00:30Z'::timestamptz;
""").returncode, 0)
            export = psql(auftrags_export.sql(ids))
            self.assertEqual(export.returncode, 0, export.stderr)
            with self.assertRaises(ValueError):
                auftragsauswertung.auswerten(list(csv.DictReader(io.StringIO(export.stdout))))
            self.assertEqual(psql("DELETE FROM public.auftrag WHERE id=999;").returncode, 0)
            self.assertEqual(psql("UPDATE public.auftrag SET beendet=NULL WHERE id=2;").returncode, 0)
            export = psql(auftrags_export.sql(ids))
            self.assertEqual(export.returncode, 0, export.stderr)
            with self.assertRaises(ValueError):
                auftragsauswertung.auswerten(list(csv.DictReader(io.StringIO(export.stdout))))
            self.assertEqual(psql("DELETE FROM m_last.dokument_finanz; DELETE FROM m_last.dokument; "
                                  "DELETE FROM public.auftrag;").returncode, 0)
            probe = psql(bestand.sql(anzahl=120))
            self.assertEqual(probe.returncode, 0, probe.stderr)
            self.assertIn("PROBELAUF: KEIN LEISTUNGSNACHWEIS", probe.stdout)
            self.assertEqual(psql(bestand.kontroll_sql(120)).returncode, 0)
            self.assertNotEqual(psql(bestand.kontroll_sql()).returncode, 0)
        finally:
            try:
                if container:
                    subprocess.run(["docker", "rm", "-f", container], check=True, capture_output=True)
            finally:
                try:
                    if volume_created:
                        subprocess.run(["docker", "volume", "rm", volume], check=True, capture_output=True)
                finally:
                    secrets_dir.cleanup()


if __name__ == "__main__":
    unittest.main()

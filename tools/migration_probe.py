#!/usr/bin/env python3
"""Migrate a synthetic, populated PostgreSQL database from a deployed ref to this checkout."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path


POSTGRES_IMAGE = "pgvector/pgvector:0.8.7-pg17-trixie"
TENANTS = (("probe-a", "m_probe_a"), ("probe-b", "m_probe_b"))
METRIC_PREFIX = "MIGRATION_PROBE_CHANGESET|"
NOOP_PREFIX = "MIGRATION_PROBE_NOOP|"
MANIFEST_TABLES = (
    "wissensseite_version_dokument",
    "steuer_nachlauf_vorschlag",
    "steuer_nachlauf_korrektur",
    "dokument_beziehung",
)
MANIFEST_ROWS_PER_TABLE = 100_000
CHAT_CONVERSATIONS_PER_TENANT = 1_000
CHAT_MESSAGES_PER_TENANT = 100_000


def repo_root() -> Path:
    return Path(run(["git", "rev-parse", "--show-toplevel"]).strip())


def run(command: list[str], *, cwd: Path | None = None, input_text: str | None = None) -> str:
    result = subprocess.run(
        command, cwd=cwd, input=input_text, check=False, text=True, capture_output=True
    )
    if result.returncode != 0:
        raise RuntimeError(
            f"Unterbefehl fehlgeschlagen (Exit {result.returncode}):\n"
            f"{subprocess_fehlerausgabe(result.stderr, result.stdout)}"
        )
    return result.stdout


def subprocess_fehlerausgabe(stderr: str, stdout: str = "") -> str:
    ausgaben = []
    if stderr.strip():
        ausgaben.append("stderr:\n" + stderr.strip())
    if stdout.strip():
        ausgaben.append("stdout:\n" + stdout.strip())
    text = "\n".join(ausgaben)
    text = re.sub(
        r"(?i)\b(postgres(?:ql)?://)[^/@\s]+@",
        r"\1[Zugangsdaten redigiert]@",
        text,
    )
    text = re.sub(
        r"(?i)\b(user(?:name)?|password|passwd|secret|token|api[_-]?key)\b"
        r"(\s*[=:]\s*|\s+)(['\"]?)[^\s,'\";&]+",
        r"\1=[Zugangsdaten redigiert]",
        text,
    )
    return text[-12_000:] if text else "Keine Diagnoseausgabe."


def parse_metrics(report_text: str) -> list[dict[str, object]]:
    metrics: list[dict[str, object]] = []
    for line in report_text.splitlines():
        marker = line.find(METRIC_PREFIX)
        if marker < 0:
            continue
        fields = line[marker:].split("|")
        if len(fields) != 10:
            raise RuntimeError("Die Changeset-Messzeile im Testbericht ist unvollständig.")
        (
            _, schema, changeset, filename, duration, samples, granted,
            waiting, relations, strongest_lock,
        ) = fields
        metrics.append(
            {
                "schema": schema,
                "changeset": changeset,
                "datei": filename,
                "dauer_ms": int(duration),
                "sperren_stichproben": int(samples),
                "max_sperren_erteilt": int(granted),
                "max_sperren_wartend": int(waiting),
                "max_relationen_gesperrt": int(relations),
                "staerkste_sperre": strongest_lock,
                "sperre_herleitung": "Stichprobe",
            }
        )
    return metrics


def parse_noop_metrics(report_text: str) -> dict[str, int]:
    result: dict[str, int] = {}
    for line in report_text.splitlines():
        marker = line.find(NOOP_PREFIX)
        if marker < 0:
            continue
        fields = line[marker:].split("|")
        if len(fields) != 3:
            raise RuntimeError("Die Leerlauf-Messzeile im Testbericht ist unvollständig.")
        _, schema, duration = fields
        result[schema] = int(duration)
    return result


def sql_lock_mode(sql: str) -> str | None:
    if re.search(r"\balter\s+table\b", sql, re.IGNORECASE):
        return "AccessExclusiveLock"
    return None


def changelog_lock_mode(source: Path, filename: str, changeset: str) -> str | None:
    changelog = source / "backend/src/main/resources" / filename
    root = ET.parse(changelog).getroot()
    changeset_node = next(
        (
            element for element in root
            if element.tag.rsplit("}", 1)[-1] == "changeSet"
            and element.attrib.get("id") == changeset
        ),
        None,
    )
    if changeset_node is None:
        raise RuntimeError(f"Changeset {changeset} fehlt in {filename}.")
    sql_parts: list[str] = []
    for element in changeset_node:
        element_name = element.tag.rsplit("}", 1)[-1]
        if element_name == "rollback":
            break
        if element_name == "sql":
            sql_parts.append(element.text or "")
    return sql_lock_mode("\n".join(sql_parts))


def apply_sql_lock_modes(source: Path, metrics: list[dict[str, object]]) -> None:
    for metric in metrics:
        lock_mode = changelog_lock_mode(
            source,
            str(metric["datei"]),
            str(metric["changeset"]),
        )
        if lock_mode is not None:
            metric["staerkste_sperre"] = lock_mode
            metric["sperre_herleitung"] = "SQL"


def extract_ref(repository: Path, ref: str, destination: Path, probe_test: Path) -> None:
    process = subprocess.Popen(
        ["git", "archive", "--format=tar", ref],
        cwd=repository,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    assert process.stdout is not None
    with tarfile.open(fileobj=process.stdout, mode="r|") as archive:
        archive.extractall(destination, filter="data")
    stderr = process.stderr.read() if process.stderr else b""
    if process.wait() != 0:
        raise RuntimeError(
            f"Git-Stand {ref} konnte nicht gelesen werden: "
            f"{subprocess_fehlerausgabe(stderr.decode(errors='replace'))}"
        )
    # This fixture intentionally declares a global test resource, which Quarkus starts
    # for every @QuarkusTest when scanning the full test classpath.
    (destination / "backend/src/test/java/ch/urinet/archiv/StartGruppenTest.java").unlink(
        missing_ok=True
    )
    ziel = destination / "backend/src/test/java/ch/urinet/archiv/gemeinsam/MigrationProbeTest.java"
    ziel.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(probe_test, ziel)


def wait_for_database(container: str) -> None:
    until = time.monotonic() + 60
    letzte_ausgabe = ""
    while time.monotonic() < until:
        result = subprocess.run(
            ["docker", "exec", container, "pg_isready", "-U", "postgres", "-d", "archiv"],
            capture_output=True,
            text=True,
        )
        if result.returncode == 0:
            return
        letzte_ausgabe = subprocess_fehlerausgabe(result.stderr, result.stdout)
        time.sleep(0.5)
    raise RuntimeError(
        "Der lokale PostgreSQL-Container wurde nicht bereit.\n" + letzte_ausgabe
    )


def start_database(container: str) -> int:
    run(
        [
            "docker", "run", "--detach", "--rm", "--name", container,
            "--env", "POSTGRES_HOST_AUTH_METHOD=trust",
            "--env", "POSTGRES_DB=archiv",
            "--publish", "127.0.0.1::5432",
            POSTGRES_IMAGE,
        ]
    )
    try:
        wait_for_database(container)
        published = run(["docker", "port", container, "5432/tcp"]).strip().splitlines()[0]
        return int(published.rsplit(":", 1)[1])
    except Exception:
        subprocess.run(["docker", "stop", container], check=False, capture_output=True, text=True)
        raise


def psql(container: str, sql: str, database: str = "archiv") -> str:
    return run(
        [
            "docker", "exec", "-i", container, "psql", "-X", "-v", "ON_ERROR_STOP=1",
            "-U", "postgres", "-d", database, "-At",
        ],
        input_text=sql,
    )


def run_liquibase_probe(
    source: Path, scope: str, jdbc_url: str, *, show_metrics: bool = False
) -> tuple[list[dict[str, object]], dict[str, int]]:
    command = [
        "mvn", "-B", "-ntp", "-Dtest=MigrationProbeTest",
        f"-Darchiv.migration.probe.scope={scope}",
        f"-Darchiv.migration.probe.jdbc-url={jdbc_url}",
        "test",
    ]
    print(f"Liquibase-Probe {scope}: {source.name}", flush=True)
    result = subprocess.run(
        command, cwd=source / "backend", check=False, capture_output=True, text=True
    )
    if result.returncode != 0:
        bericht = source / "backend/target/surefire-reports/ch.urinet.archiv.gemeinsam.MigrationProbeTest.txt"
        details = bericht.read_text(encoding="utf-8")[-8000:] if bericht.exists() else ""
        ausgabe = result.stdout[-8000:]
        fehlerausgabe = result.stderr[-4000:]
        diagnose = subprocess_fehlerausgabe(f"{details}\n{fehlerausgabe}", ausgabe)
        raise RuntimeError(f"Liquibase-Probe fehlgeschlagen (Exit {result.returncode}):\n{diagnose}")
    messzeilen = "\n".join(
        line for line in result.stdout.splitlines()
        if METRIC_PREFIX in line or NOOP_PREFIX in line or "MIGRATION_PROBE_COUNT|" in line
    )
    metrics = parse_metrics(messzeilen)
    apply_sql_lock_modes(source, metrics)
    noop_metrics = parse_noop_metrics(messzeilen)
    if show_metrics:
        for metric in metrics:
            print(
                f"Changeset {metric['schema']} {metric['changeset']}: "
                f"{metric['staerkste_sperre']} ({metric['sperre_herleitung']})",
                flush=True,
            )
        for schema, duration in noop_metrics.items():
            print(f"Liquibase-Leerlauf {schema}: {duration} ms", flush=True)
    return metrics, noop_metrics


def prepare_database(container: str) -> None:
    psql(
        container,
        """
        create schema m_probe_a;
        create schema m_probe_b;
        insert into public.mandant (code, name, schema_name, bucket, aktiv)
        values ('probe-a', 'Synthetischer Probe-Mandant A', 'm_probe_a', 'urinet-archiv-probe-a', true),
               ('probe-b', 'Synthetischer Probe-Mandant B', 'm_probe_b', 'urinet-archiv-probe-b', true);
        """,
    )


def seed_database(
    container: str, documents_per_tenant: int, protocol_rows_per_tenant: int
) -> tuple[dict[str, int], dict[str, dict[str, int]]]:
    for _code, schema in TENANTS:
        psql(
            container,
            f"""
                insert into {schema}.dokument (id, titel, datum, quelle, erstellt_von, status, geschaeftsjahr)
                select gen_random_uuid(), 'Synthetischer Migrationsbeleg ' || n,
                       date '2024-01-01' + (n % 730), 'UPLOAD', 'migration-probe', 'EINGANGSKORB', 2024
                from generate_series(1, {documents_per_tenant}) n;
                insert into {schema}.zugriff_protokoll
                    (benutzer, bearbeiter, rolle, aktion, details)
                select 'migration-probe', 'migration-probe', 'INHABER', 'ANZEIGEN',
                       '{{"quelle":"migration-probe"}}'::jsonb
                from generate_series(1, {protocol_rows_per_tenant});
                insert into {schema}.stapel
                    (id, profil, eingang, sha256, groesse, s3_schluessel, status, empfangen)
                select gen_random_uuid(), 'STAPEL', 'SFTP', lpad(to_hex(n), 64, '0'), 1024,
                       'synthetisch/migration-probe/' || n, 'EMPFANGEN', clock_timestamp()
                from generate_series(1, 100) n;
                insert into {schema}.ki_verbrauch (zweck, modell, tokens_ein, tokens_aus)
                select 'ERFASSUNG', 'synthetisch', 100, 25
                from generate_series(1, 250);
            """,
        )
    chat_data = seed_chat_data(container)
    return (
        {
            "dokumente": documents_per_tenant * len(TENANTS),
            "zugriff_protokoll": protocol_rows_per_tenant * len(TENANTS),
            "protokollzeilen_je_mandant": protocol_rows_per_tenant,
            "stapel": 200,
            "ki_verbrauch": 500,
        },
        chat_data,
    )


def seed_chat_data(container: str) -> dict[str, dict[str, int]]:
    result: dict[str, dict[str, int]] = {}
    for _code, schema in TENANTS:
        psql(
            container,
            f"""
                insert into {schema}.chat_gespraech
                    (id, benutzer, titel, erstellt, geaendert)
                select ('00000000-0000-4000-8000-' || lpad(to_hex(n), 12, '0'))::uuid,
                       'migration-probe', 'Synthetisches Migrationsgespraech ' || n,
                       timestamptz '2024-01-01 00:00:00+00' + n * interval '1 minute',
                       timestamptz '2024-01-01 00:00:00+00' + n * interval '1 minute'
                from generate_series(1, {CHAT_CONVERSATIONS_PER_TENANT}) n;
            """,
        )
        psql(
            container,
            f"""
                insert into {schema}.chat_nachricht
                    (gespraech_id, rolle, inhalt, status, zeit)
                select ('00000000-0000-4000-8000-' ||
                        lpad(to_hex(((n - 1) / 100) + 1), 12, '0'))::uuid,
                       case when n % 2 = 1 then 'BENUTZER' else 'ASSISTENT' end,
                       'Synthetischer Chattext ' || n || ' (Migrationsprobe).',
                       case when n % 2 = 1 then null else 'OK' end,
                       timestamptz '2024-01-01 00:00:00+00' + n * interval '1 second'
                from generate_series(1, {CHAT_MESSAGES_PER_TENANT}) n;
            """,
        )
        actual = psql(
            container,
            f"""
                select (select count(*) from {schema}.chat_gespraech),
                       (select count(*) from {schema}.chat_nachricht);
            """,
        ).strip()
        expected = (
            f"{CHAT_CONVERSATIONS_PER_TENANT}|{CHAT_MESSAGES_PER_TENANT}"
        )
        if actual != expected:
            raise RuntimeError(
                f"Der synthetische Chatbestand in {schema} ist unvollständig "
                f"(erwartet {expected}, erhalten {actual})."
            )
        result[schema] = {
            "gespraeche": CHAT_CONVERSATIONS_PER_TENANT,
            "nachrichten": CHAT_MESSAGES_PER_TENANT,
        }
    return result


def seed_manifest_tables(container: str) -> dict[str, dict[str, int]]:
    result: dict[str, dict[str, int]] = {}
    page_id = "00000000-0000-4000-8000-000000000001"
    markierung_id = "00000000-0000-4000-8000-000000000002"
    auftrag_start = 8_100_000
    for _code, schema in TENANTS:
        document_count = int(
            psql(container, f"select count(*) from {schema}.dokument;").strip()
        )
        if document_count < 2:
            raise RuntimeError(f"Für die Migrationsprobe fehlen Dokumente in {schema}.")
        versions_per_document = (
            MANIFEST_ROWS_PER_TABLE + document_count - 1
        ) // document_count
        jobs_per_document = versions_per_document

        psql(
            container,
            f"""
                insert into {schema}.wissensseite
                    (id, pfad, typ, titel, beschreibung, vertraulichkeit, inhalt, version,
                     erzeugt_von, erzeugt_am, freigegeben_von, freigegeben_am)
                values
                    ('{page_id}', 'migration-probe/manifest', 'Synthese',
                     'Synthetische Migrationsprobe', 'Synthetische Wissensseite',
                     'NORMAL', 'Synthetischer Inhalt', {versions_per_document},
                     'migration-probe', clock_timestamp(), 'migration-probe', clock_timestamp());
                insert into {schema}.wissensseite_version
                    (seite_id, version, daten, inhalt, erzeugt_von, freigegeben_von, zeit)
                select '{page_id}', version, '{{}}'::jsonb, 'Synthetischer Inhalt',
                       'migration-probe', 'migration-probe', clock_timestamp()
                from generate_series(1, {versions_per_document}) version;
                with dokumente as (
                    select id, row_number() over (order by id) as nummer
                    from {schema}.dokument
                )
                insert into {schema}.wissensseite_version_dokument
                    (seite_id, version, dokument_id)
                select '{page_id}', version, dokumente.id
                from dokumente
                cross join generate_series(1, {versions_per_document}) version
                order by dokumente.nummer, version
                limit {MANIFEST_ROWS_PER_TABLE};

                insert into {schema}.steuer_markierung (id, dokument_id, erstellt_von, erstellt_am)
                values (
                    '{markierung_id}',
                    (select id from {schema}.dokument order by id limit 1),
                    'migration-probe', clock_timestamp()
                );
                with dokumente as (
                    select id, row_number() over (order by id) as nummer
                    from {schema}.dokument
                )
                insert into {schema}.steuer_nachlauf_vorschlag
                    (auftrag_id, dokument_id, vorschlaege)
                select {auftrag_start} + job, dokumente.id, '[]'::jsonb
                from dokumente
                cross join generate_series(1, {jobs_per_document}) job
                order by dokumente.nummer, job
                limit {MANIFEST_ROWS_PER_TABLE};
                insert into {schema}.steuer_nachlauf_korrektur
                    (auftrag_id, dokument_id, position, markierung_id)
                select auftrag_id, dokument_id, 0, '{markierung_id}'
                from {schema}.steuer_nachlauf_vorschlag
                order by auftrag_id, dokument_id
                limit {MANIFEST_ROWS_PER_TABLE};

                with dokumente as (
                    select id, row_number() over (order by id) as nummer
                    from {schema}.dokument
                )
                insert into {schema}.dokument_beziehung
                    (id, von_id, zu_id, typ, erstellt_von)
                select gen_random_uuid(), quelle.id, ziel.id, 'ANHANG', 'migration-probe'
                from dokumente quelle
                cross join generate_series(1, {jobs_per_document}) versatz
                join dokumente ziel
                  on ziel.nummer = ((quelle.nummer - 1 + versatz) % {document_count}) + 1
                order by quelle.nummer, versatz
                limit {MANIFEST_ROWS_PER_TABLE};
            """,
        )
        tenant_counts = {
            table: int(psql(container, f"select count(*) from {schema}.{table};").strip())
            for table in MANIFEST_TABLES
        }
        if any(count != MANIFEST_ROWS_PER_TABLE for count in tenant_counts.values()):
            raise RuntimeError(f"Die vier Manifesttabellen in {schema} sind nicht vollständig befüllt.")
        result[schema] = tenant_counts
    return result


def relation_exists(
    container: str, schema: str, table: str, database: str = "archiv"
) -> bool:
    if not re.fullmatch(r"[a-z0-9_]+", schema) or not re.fullmatch(r"[a-z0-9_]+", table):
        raise ValueError("Ungültiger Schema- oder Tabellenname.")
    return psql(
        container, f"select to_regclass('{schema}.{table}') is not null;", database
    ).strip() == "t"


def add_classification_locks(
    container: str,
    locks_per_tenant: int,
    database: str = "archiv",
    schemas: set[str] | None = None,
) -> dict[str, int]:
    result_by_tenant: dict[str, int] = {}
    for _code, schema in TENANTS:
        if schemas is not None and schema not in schemas:
            result_by_tenant[schema] = 0
            continue
        if not relation_exists(container, schema, "klassifizierung_sperre", database):
            result_by_tenant[schema] = 0
            continue
        result = psql(
            container,
            f"""
                with inserted as (
                    insert into {schema}.klassifizierung_sperre
                        (id, dokument_id, token_id, dokument_version, erstellt, ablauf, status)
                    select gen_random_uuid(), id, 'synthetischer-probe-token', version,
                           clock_timestamp(), clock_timestamp() + interval '10 minutes', 'OFFEN'
                    from {schema}.dokument
                    order by id
                    limit {locks_per_tenant}
                    returning id
                )
                select count(*) from inserted;
            """,
            database,
        )
        result_by_tenant[schema] = int(result.strip())
        if result_by_tenant[schema] != locks_per_tenant:
            raise RuntimeError(
                f"Es konnten nicht {locks_per_tenant} Sperren in {schema} angelegt werden."
            )
    return result_by_tenant


def schema_inventory(
    container: str, schema: str, database: str = "archiv"
) -> dict[str, tuple[str, ...]]:
    if not re.fullmatch(r"[a-z0-9_]+", schema):
        raise ValueError("Ungültiger Schemaname.")
    rows = psql(
        container,
        f"""
            select table_name || E'\\t' ||
                   string_agg(column_name, ',' order by ordinal_position)
            from information_schema.columns
            where table_schema = '{schema}'
              and table_name not in ('databasechangelog', 'databasechangeloglock')
            group by table_name
            order by table_name;
        """,
        database,
    )
    inventory: dict[str, tuple[str, ...]] = {}
    for row in rows.splitlines():
        table, columns = row.split("\t", 1)
        inventory[table] = tuple(columns.split(","))
    return inventory


def gemeinsame_spalten(
    before: dict[str, dict[str, tuple[str, ...]]],
    after: dict[str, dict[str, tuple[str, ...]]],
) -> dict[str, dict[str, tuple[str, ...]]]:
    common: dict[str, dict[str, tuple[str, ...]]] = {}
    for schema in sorted(before.keys() & after.keys()):
        common[schema] = {}
        for table in sorted(before[schema].keys() & after[schema].keys()):
            after_columns = set(after[schema][table])
            columns = tuple(column for column in before[schema][table] if column in after_columns)
            if columns:
                common[schema][table] = columns
    return common


def sql_identifier(value: str) -> str:
    return '"' + value.replace('"', '""') + '"'


def sql_literal(value: str) -> str:
    return "'" + value.replace("'", "''") + "'"


def checksum_tables(
    container: str,
    columns_by_schema: dict[str, dict[str, tuple[str, ...]]],
    database: str = "archiv",
) -> dict[str, str]:
    checksums: dict[str, str] = {}
    for schema, tables in columns_by_schema.items():
        selects: list[str] = []
        for table, columns in tables.items():
            chunks = [
                columns[start:start + 50]
                for start in range(0, len(columns), 50)
            ]
            row_value = " || ".join(
                "jsonb_build_object("
                + ", ".join(
                    f"{sql_literal(column)}, t.{sql_identifier(column)}"
                    for column in chunk
                )
                + ")"
                for chunk in chunks
            )
            selects.append(
                f"select {sql_literal(table)}::text as table_name, "
                f"{row_value} as row_value "
                f"from {sql_identifier(schema)}.{sql_identifier(table)} t"
            )
            checksums[f"{schema}.{table}"] = hashlib.sha256().hexdigest()

        if not selects:
            continue
        query = (
            "copy (select table_name, row_value from ("
            + " union all ".join(selects)
            + ") as all_rows order by table_name, row_value) to stdout;"
        )
        process = subprocess.Popen(
            [
                "docker", "exec", "-i", container, "psql", "-X", "-q",
                "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", database, "-At", "-c",
                query,
            ],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
        )
        assert process.stdout is not None
        for line in process.stdout:
            table, _row = line.rstrip(b"\n").split(b"\t", 1)
            key = f"{schema}.{table.decode('utf-8')}"
            digest = hashlib.sha256()
            digest.update(bytes.fromhex(checksums[key]))
            digest.update(line)
            checksums[key] = digest.hexdigest()
        stderr = process.stderr.read() if process.stderr else b""
        if process.wait() != 0:
            raise RuntimeError(
                "Tabellen-Prüfsummen konnten nicht berechnet werden: "
                f"{subprocess_fehlerausgabe(stderr.decode('utf-8', errors='replace'))}"
            )
    return checksums


def clone_database(container: str, target_database: str) -> None:
    if not re.fullmatch(r"[a-z0-9_]+", target_database):
        raise ValueError("Ungültiger Name für die Vergleichsdatenbank.")
    psql(
        container,
        f'create database "{target_database}" with template archiv;',
        "postgres",
    )


def counts(container: str, database: str = "archiv") -> dict[str, int]:
    result: dict[str, int] = {}
    for _code, schema in TENANTS:
        for table in (
            "dokument", "zugriff_protokoll", "stapel", "ki_verbrauch", "klassifizierung_sperre",
            "chat_gespraech", "chat_nachricht", *MANIFEST_TABLES,
        ):
            if table == "klassifizierung_sperre" and psql(
                container, f"select to_regclass('{schema}.{table}') is not null;", database
            ).strip() != "t":
                result[f"{schema}.{table}"] = 0
                continue
            result[f"{schema}.{table}"] = int(
                psql(container, f"select count(*) from {schema}.{table};", database).strip()
            )
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--base-ref", required=True, help="Expliziter letzter Deploy-Stand für den Vergleich"
    )
    parser.add_argument(
        "--dokumente-je-mandant", type=int, default=10_000,
        help="Anzahl synthetischer Dokumente pro Mandant (mindestens 10'000)",
    )
    parser.add_argument(
        "--protokollzeilen-je-mandant", type=int, default=500_000,
        help="Anzahl synthetischer Protokollzeilen je Mandant",
    )
    parser.add_argument(
        "--sperren-je-mandant", type=int, default=5,
        help="Anzahl synthetischer Klassifizierungssperren je Mandant",
    )
    args = parser.parse_args()
    if args.dokumente_je_mandant < 10_000:
        parser.error("--dokumente-je-mandant muss mindestens 10000 betragen.")
    if args.protokollzeilen_je_mandant < 0:
        parser.error("--protokollzeilen-je-mandant darf nicht negativ sein.")
    if args.sperren_je_mandant < 0:
        parser.error("--sperren-je-mandant darf nicht negativ sein.")
    if any(shutil.which(command) is None for command in ("docker", "mvn", "java")):
        raise RuntimeError("Für die Probe müssen Docker, Maven und Java verfügbar sein.")

    repository = repo_root()
    target_ref = run(["git", "rev-parse", "HEAD"], cwd=repository).strip()
    probe_test = repository / "tools/migration_probe/MigrationProbeTest.java"
    container = f"archiv-migrationsprobe-{uuid.uuid4().hex[:12]}"

    temporary_parent = repository / "backend/target"
    temporary_parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(
        prefix="archiv-migration-probe-", dir=temporary_parent
    ) as temporary:
        temporary_root = Path(temporary)
        baseline = temporary_root / "baseline"
        target = temporary_root / "target"
        baseline.mkdir()
        target.mkdir()
        extract_ref(repository, args.base_ref, baseline, probe_test)
        extract_ref(repository, target_ref, target, probe_test)

        port = start_database(container)
        jdbc_url = f"jdbc:postgresql://127.0.0.1:{port}/archiv?ApplicationName=archiv-migration-probe"
        try:
            print(f"Letzter Deploy: {args.base_ref}; Ziel: {target_ref}", flush=True)
            run_liquibase_probe(baseline, "public", jdbc_url)
            prepare_database(container)
            run_liquibase_probe(baseline, "mandanten", jdbc_url)
            prepared, chat_data = seed_database(
                container, args.dokumente_je_mandant, args.protokollzeilen_je_mandant
            )
            manifest_rows = seed_manifest_tables(container)
            tabellen_mit_sperren = {
                schema
                for _code, schema in TENANTS
                if relation_exists(container, schema, "klassifizierung_sperre")
            }
            alle_schemas = {schema for _code, schema in TENANTS}
            sperren = add_classification_locks(
                container, args.sperren_je_mandant, schemas=tabellen_mit_sperren
            )
            if any(
                sperren[schema] != args.sperren_je_mandant
                for schema in tabellen_mit_sperren
            ):
                raise RuntimeError("Die erwartete Anzahl Klassifizierungssperren fehlt.")
            before = counts(container)
            schemas_to_check = ("public", *(schema for _code, schema in TENANTS))
            inventory_before = {
                schema: schema_inventory(container, schema)
                for schema in schemas_to_check
            }
            target_database = "archiv_target"
            clone_database(container, target_database)
            target_jdbc_url = jdbc_url.replace("/archiv?", f"/{target_database}?")

            print("Migriere den gefüllten Bestand Changeset für Changeset.", flush=True)
            measured, noop_durations = run_liquibase_probe(
                target, "alle", target_jdbc_url, show_metrics=True
            )
            if not measured:
                raise RuntimeError("Die Vorwärtsmigration hat keine Changesets ausgeführt.")
            schemas_ohne_tabelle = alle_schemas - tabellen_mit_sperren
            if schemas_ohne_tabelle:
                neue_sperren = add_classification_locks(
                    container, args.sperren_je_mandant, target_database, schemas_ohne_tabelle
                )
                for schema in schemas_ohne_tabelle:
                    sperren[schema] = neue_sperren[schema]
                    before[f"{schema}.klassifizierung_sperre"] = neue_sperren[schema]
            inventory_after = {
                schema: schema_inventory(container, schema, target_database)
                for schema in schemas_to_check
            }
            common_columns = gemeinsame_spalten(inventory_before, inventory_after)
            checksums_before = checksum_tables(container, common_columns)
            checksums_after = checksum_tables(container, common_columns, target_database)
            if checksums_before != checksums_after:
                raise RuntimeError("Die Vorwärtsmigration hat gemeinsame Tabellendaten verändert.")
            if counts(container, target_database) != before:
                raise RuntimeError("Die Vorwärtsmigration hat Bestandszeilen verändert.")
            after_migration = counts(container, target_database)

            print("Prüfe Rückweg mit dem Deploy-Stand und wiederhole die Migration.", flush=True)
            old_metrics, _ = run_liquibase_probe(baseline, "alle", target_jdbc_url)
            checksums_after_old = checksum_tables(container, common_columns, target_database)
            if (
                old_metrics or counts(container, target_database) != after_migration
                or checksums_after_old != checksums_after
            ):
                raise RuntimeError("Der Rückweg war nicht datenverlustfrei oder der alte Stand nicht kompatibel.")
            repeated, _ = run_liquibase_probe(target, "alle", target_jdbc_url)
            checksums_repeated = checksum_tables(container, common_columns, target_database)
            if (
                repeated or counts(container, target_database) != after_migration
                or checksums_repeated != checksums_after
            ):
                raise RuntimeError("Die erneute Migration war nicht idempotent.")

            report = {
                "basis_ref": args.base_ref,
                "ziel_ref": target_ref,
                "postgres_image": POSTGRES_IMAGE,
                "bestand_vor_migration": prepared,
                "zeilen_vor_migration": before,
                "klassifizierungssperren_je_mandant": sperren,
                "chat_daten_je_mandant": chat_data,
                "chat_daten_gesamt": {
                    "gespraeche": sum(tenant["gespraeche"] for tenant in chat_data.values()),
                    "nachrichten": sum(tenant["nachrichten"] for tenant in chat_data.values()),
                },
                "262_tabellenzeilen_je_mandant": manifest_rows,
                "zeilen_nach_migration_und_rueckweg": after_migration,
                "tabellen_mit_pruefsummen_gemeinsamer_spalten": len(checksums_after),
                "pruefsummen_vergleich": (
                    "Gemeinsame Spalten von public und beiden Mandantenschemas vor und nach "
                    "Vorwärtsmigration, Rückweg und Wiederholung unverändert."
                ),
                "changesets_gemessen": measured,
                "liquibase_leerlauf_ms_je_schema": noop_durations,
                "rueckweg": "Älterer Changelog auf dem vorwärts migrierten Schema ohne Änderungen ausgeführt.",
                "erneute_migration": "keine ausstehenden Changesets; Bestand unverändert.",
                "einschraenkung": (
                    "Prüfsummen umfassen die gemeinsamen Spalten der vor und nach der Migration "
                    "vorhandenen Tabellen; Liquibase-Metadatentabellen sind ausgenommen."
                ),
            }
            print(json.dumps(report, ensure_ascii=False, indent=2))
        finally:
            subprocess.run(["docker", "stop", container], check=False, capture_output=True, text=True)
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, RuntimeError, subprocess.CalledProcessError) as error:
        print(f"Migration-Probe fehlgeschlagen: {error}", file=sys.stderr)
        raise SystemExit(1) from error

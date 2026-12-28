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
from pathlib import Path


POSTGRES_IMAGE = "pgvector/pgvector:0.8.7-pg17-trixie"
TENANTS = (("probe-a", "m_probe_a"), ("probe-b", "m_probe_b"))
METRIC_PREFIX = "MIGRATION_PROBE_CHANGESET|"


def repo_root() -> Path:
    result = subprocess.run(
        ["git", "rev-parse", "--show-toplevel"], check=True, capture_output=True, text=True
    )
    return Path(result.stdout.strip())


def run(command: list[str], *, cwd: Path | None = None, input_text: str | None = None) -> str:
    result = subprocess.run(
        command, cwd=cwd, input=input_text, check=True, text=True, capture_output=True
    )
    return result.stdout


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
            }
        )
    return metrics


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
        raise RuntimeError(f"Git-Stand {ref} konnte nicht gelesen werden: {stderr.decode().strip()}")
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
    while time.monotonic() < until:
        result = subprocess.run(
            ["docker", "exec", container, "pg_isready", "-U", "postgres", "-d", "archiv"],
            capture_output=True,
            text=True,
        )
        if result.returncode == 0:
            return
        time.sleep(0.5)
    raise RuntimeError("Der lokale PostgreSQL-Container wurde nicht bereit.")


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
) -> list[dict[str, object]]:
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
        raise RuntimeError(
            f"Liquibase-Probe fehlgeschlagen (Exit {result.returncode}):\n"
            f"{details}\n{ausgabe}\n{fehlerausgabe}"
        )
    messzeilen = "\n".join(
        line for line in result.stdout.splitlines()
        if METRIC_PREFIX in line or "MIGRATION_PROBE_COUNT|" in line
    )
    if show_metrics:
        for line in messzeilen.splitlines():
            print(line, flush=True)
    return parse_metrics(messzeilen)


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
) -> dict[str, int]:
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
    return {
        "dokumente": documents_per_tenant * len(TENANTS),
        "zugriff_protokoll": protocol_rows_per_tenant * len(TENANTS),
        "protokollzeilen_je_mandant": protocol_rows_per_tenant,
        "stapel": 200,
        "ki_verbrauch": 500,
    }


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
                f"{stderr.decode('utf-8', errors='replace').strip()}"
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
            "dokument", "zugriff_protokoll", "stapel", "ki_verbrauch", "klassifizierung_sperre"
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

    with tempfile.TemporaryDirectory(prefix="archiv-migration-probe-") as temporary:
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
            prepared = seed_database(
                container, args.dokumente_je_mandant, args.protokollzeilen_je_mandant
            )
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
            measured = run_liquibase_probe(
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
            old_metrics = run_liquibase_probe(baseline, "alle", target_jdbc_url)
            checksums_after_old = checksum_tables(container, common_columns, target_database)
            if (
                old_metrics or counts(container, target_database) != after_migration
                or checksums_after_old != checksums_after
            ):
                raise RuntimeError("Der Rückweg war nicht datenverlustfrei oder der alte Stand nicht kompatibel.")
            repeated = run_liquibase_probe(target, "alle", target_jdbc_url)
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
                "zeilen_nach_migration_und_rueckweg": after_migration,
                "tabellen_mit_pruefsummen_gemeinsamer_spalten": len(checksums_after),
                "pruefsummen_vergleich": (
                    "Gemeinsame Spalten von public und beiden Mandantenschemas vor und nach "
                    "Vorwärtsmigration, Rückweg und Wiederholung unverändert."
                ),
                "changesets_gemessen": measured,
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

#!/usr/bin/env python3
"""Migrate a synthetic, populated PostgreSQL database from a deployed ref to this checkout."""

from __future__ import annotations

import argparse
import json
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
        if len(fields) != 9:
            raise RuntimeError("Die Changeset-Messzeile im Testbericht ist unvollständig.")
        _, schema, changeset, filename, duration, samples, granted, waiting, relations = fields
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
    (destination / "backend/src/test/java/ch/urinet/archiv/StartGruppenTest.java").unlink()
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


def psql(container: str, sql: str) -> str:
    return run(
        [
            "docker", "exec", "-i", container, "psql", "-X", "-v", "ON_ERROR_STOP=1",
            "-U", "postgres", "-d", "archiv", "-At",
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
        raise RuntimeError(
            f"Liquibase-Probe fehlgeschlagen (Exit {result.returncode}):\n{details}\n{ausgabe}"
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


def seed_database(container: str, documents_per_tenant: int) -> dict[str, int]:
    for _code, schema in TENANTS:
        psql(
            container,
            f"""
                insert into {schema}.dokument (id, titel, datum, quelle, erstellt_von, status, geschaeftsjahr)
                select gen_random_uuid(), 'Synthetischer Migrationsbeleg ' || n,
                       date '2024-01-01' + (n % 730), 'UPLOAD', 'migration-probe', 'EINGANGSKORB', 2024
                from generate_series(1, {documents_per_tenant}) n;
                insert into {schema}.zugriff_protokoll (benutzer, rolle, aktion, details)
                select 'migration-probe', 'INHABER', 'ANZEIGEN', '{{"quelle":"migration-probe"}}'::jsonb
                from generate_series(1, 500);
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
        "zugriff_protokoll": 1000,
        "stapel": 200,
        "ki_verbrauch": 500,
    }


def add_classification_locks(container: str) -> int:
    total = 0
    for _code, schema in TENANTS:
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
                    limit 50
                    returning id
                )
                select count(*) from inserted;
            """,
        )
        total += int(result.strip())
    return total


def counts(container: str) -> dict[str, int]:
    result: dict[str, int] = {}
    for _code, schema in TENANTS:
        for table in (
            "dokument", "zugriff_protokoll", "stapel", "ki_verbrauch", "klassifizierung_sperre"
        ):
            if table == "klassifizierung_sperre" and psql(
                container, f"select to_regclass('{schema}.{table}') is not null;"
            ).strip() != "t":
                result[f"{schema}.{table}"] = 0
                continue
            result[f"{schema}.{table}"] = int(psql(container, f"select count(*) from {schema}.{table};").strip())
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-ref", default="v1.0.0", help="Letzter Deploy-Stand (Standard: v1.0.0)")
    parser.add_argument(
        "--dokumente-je-mandant", type=int, default=10_000,
        help="Anzahl synthetischer Dokumente pro Mandant (mindestens 10'000)",
    )
    args = parser.parse_args()
    if args.dokumente_je_mandant < 10_000:
        parser.error("--dokumente-je-mandant muss mindestens 10000 betragen.")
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
            prepared = seed_database(container, args.dokumente_je_mandant)
            before = counts(container)

            print("Migriere den gefüllten Bestand Changeset für Changeset.", flush=True)
            measured = run_liquibase_probe(target, "alle", jdbc_url, show_metrics=True)
            if not measured:
                raise RuntimeError("Die Vorwärtsmigration hat keine Changesets ausgeführt.")
            if counts(container) != before:
                raise RuntimeError("Die Vorwärtsmigration hat Bestandszeilen verändert.")
            locks = add_classification_locks(container)
            after_migration = counts(container)

            print("Prüfe Rückweg mit dem Deploy-Stand und wiederhole die Migration.", flush=True)
            old_metrics = run_liquibase_probe(baseline, "alle", jdbc_url)
            if old_metrics or counts(container) != after_migration:
                raise RuntimeError("Der Rückweg war nicht datenverlustfrei oder der alte Stand nicht kompatibel.")
            repeated = run_liquibase_probe(target, "alle", jdbc_url)
            if repeated or counts(container) != after_migration:
                raise RuntimeError("Die erneute Migration war nicht idempotent.")

            report = {
                "basis_ref": args.base_ref,
                "ziel_ref": target_ref,
                "postgres_image": POSTGRES_IMAGE,
                "bestand_vor_migration": prepared,
                "zeilen_vor_migration": before,
                "klassifizierungssperren_nach_migration": locks,
                "zeilen_nach_migration_und_rueckweg": after_migration,
                "changesets_gemessen": measured,
                "rueckweg": "Älterer Changelog auf dem vorwärts migrierten Schema ohne Änderungen ausgeführt.",
                "erneute_migration": "keine ausstehenden Changesets; Bestand unverändert.",
                "einschraenkung": (
                    "Changeset 253 legt klassifizierung_sperre erstmals an; Sperren konnten deshalb nicht vor "
                    "der Erst-Migration eingefügt werden. 100 synthetische Sperren wurden danach gespeichert."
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

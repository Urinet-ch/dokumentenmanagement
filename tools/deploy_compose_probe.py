#!/usr/bin/env python3
"""Startet das Deploy-Compose lokal mit Wegwerf-Daten und synthetischen Zugangsdaten."""

import argparse
import base64
import hashlib
import hmac
import json
import os
import re
import secrets
import shutil
import signal
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.parse
import xml.etree.ElementTree as ET
from contextlib import contextmanager
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
COMPOSE_FILE = ROOT / "deploy/infomaniak/compose.yml"
SECRET_NAMES = (
    "archiv_db_app",
    "archiv_api_token_pepper",
    "archiv_db_owner",
    "s3_app_zugang_id",
    "s3_app_zugang_geheimnis",
    "infomaniak_ai_token",
    "archiv_manifest_key",
    "archiv_data_key",
    "archiv_data_key_vorher",
    "archiv_smtp_passwort",
    "namenssperre_salz",
    "keycloak_verwaltung_secret",
    "keycloak_smtp_passwort",
    "archiv_db_postgres",
    "archiv_db_owner_scram",
    "archiv_db_app_scram",
    "keycloak_db_scram",
    "keycloak_db",
    "keycloak_admin",
    "google_client_id",
    "google_client_secret",
    "archiv_sftp_hostkey",
    "archiv_sftp_schluessel",
)
PROBE_MANDANTEN = ("urinet", "fabian-aschwanden")


class ProbeFehler(RuntimeError):
    """Ein Schritt der lokalen Deploy-Probe ist fehlgeschlagen."""


def abbruch(signum, _frame):
    raise SystemExit(128 + signum)


@contextmanager
def sigterm_ignorieren():
    vorher = signal.signal(signal.SIGTERM, signal.SIG_IGN)
    try:
        yield
    finally:
        signal.signal(signal.SIGTERM, vorher)


def ausfuehren(command, *, cwd=None, env=None, timeout=1800, ausgabe_bei_fehler=True):
    try:
        result = subprocess.run(
            command,
            cwd=cwd,
            env=env,
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            timeout=timeout,
            check=False,
        )
    except subprocess.TimeoutExpired as exc:
        ausgabe = exc.stdout or ""
        if isinstance(ausgabe, bytes):
            ausgabe = ausgabe.decode(errors="replace")
        if ausgabe:
            print(ausgabe, file=sys.stderr, end="" if ausgabe.endswith("\n") else "\n")
        raise ProbeFehler(f"Zeitüberschreitung bei: {command[0]}") from exc
    if result.returncode != 0:
        if ausgabe_bei_fehler and result.stdout:
            print(result.stdout, file=sys.stderr, end="" if result.stdout.endswith("\n") else "\n")
        raise ProbeFehler(f"Befehl fehlgeschlagen (Exit {result.returncode}): {command[0]}")
    return result.stdout.strip()


def pruefe_voraussetzungen():
    for programm in ("docker", "git", "mvn", "npm", "openssl", "tar"):
        if shutil.which(programm) is None:
            raise ProbeFehler(f"Voraussetzung fehlt: {programm}")
    ausfuehren(["docker", "info"], timeout=30, ausgabe_bei_fehler=False)
    ausfuehren(["docker", "compose", "version"], timeout=30)


def schreibe_secret(secrets_dir, name, value):
    path = secrets_dir / name
    path.write_bytes(value)
    path.chmod(0o600)


def scram_verifier(password):
    salt = secrets.token_bytes(16)
    salted = hashlib.pbkdf2_hmac("sha256", password, salt, 4096)
    stored_key = hashlib.sha256(hmac.new(salted, b"Client Key", hashlib.sha256).digest()).digest()
    server_key = hmac.new(salted, b"Server Key", hashlib.sha256).digest()
    return "SCRAM-SHA-256$4096:{}${}:{}\n".format(
        base64.b64encode(salt).decode("ascii"),
        base64.b64encode(stored_key).decode("ascii"),
        base64.b64encode(server_key).decode("ascii"),
    ).encode("ascii")


def bereite_secrets(temp):
    secrets_dir = temp / "secrets"
    secrets_dir.mkdir(mode=0o700)
    passwoerter = {}
    for name in ("archiv_db_owner", "archiv_db_app", "keycloak_db"):
        passwort = secrets.token_urlsafe(32).encode("ascii")
        passwoerter[name] = passwort
        schreibe_secret(secrets_dir, name, passwort + b"\n")
        schreibe_secret(secrets_dir, name + "_scram", scram_verifier(passwort))
    for name in SECRET_NAMES:
        if name in passwoerter or name in {
            "archiv_db_owner_scram", "archiv_db_app_scram", "keycloak_db_scram", "archiv_manifest_key",
            "archiv_data_key", "archiv_data_key_vorher", "namenssperre_salz",
        }:
            continue
        schreibe_secret(secrets_dir, name, (secrets.token_urlsafe(32) + "\n").encode("ascii"))

    schreibe_secret(secrets_dir, "archiv_data_key", base64.b64encode(secrets.token_bytes(32)) + b"\n")
    schreibe_secret(secrets_dir, "archiv_data_key_vorher", b"")
    schreibe_secret(secrets_dir, "namenssperre_salz", base64.b64encode(secrets.token_bytes(32)) + b"\n")
    ausfuehren(
        [
            "openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:2048",
            "-out", str(secrets_dir / "archiv_manifest_key"),
        ],
        timeout=30,
    )
    (secrets_dir / "archiv_manifest_key").chmod(0o600)
    return secrets_dir


def yaml_override(temp, project, db_image, migration_image, api_image, *, migration_dev=False, override_name="compose",
                  werkzeuge_image=None, mail_pruefung=False, proxy_pruefung=False):
    secrets_dir = temp / "secrets"
    lines = [
        "services:",
        "  db:",
        f"    image: {db_image}",
        "    networks: !override [intern]",
        "  migration:",
        f"    image: {migration_image}",
        "    networks: !override [intern]",
        "  api:",
        f"    image: {api_image}",
        "    environment:",
        "      ARCHIV_ROLLE: api",
        '      ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM: "urinet,fabian-aschwanden"',
        '      ARCHIV_KEYCLOAK_ADMIN_URL: ""',
        '      QUARKUS_OIDC_TENANT_ENABLED: "false"',
        '      ARCHIV_OIDC_JWKS_BEREITSCHAFT_ENABLED: "false"',
        "    depends_on: !reset []",
        "    labels: !reset {}",
        "    networks: !override [intern]",
        "  kc:",
        "    networks: !override [intern]",
        "    labels: !reset {}",
        "  sftp:",
        "    networks: !override [intern]",
        "    labels: !reset {}",
        "networks:",
        "  intern:",
        f"    name: {project}-intern",
        "    internal: true",
        "  web-archiv: !reset {}",
        "volumes:",
    ]
    index = lines.index("  web-archiv: !reset {}")
    lines[index:index] = ["  werkzeuge:", f"    name: {project}-werkzeuge", "    internal: true"]
    if proxy_pruefung:
        index = lines.index("  api:")
        netz = lines.index("    networks: !override [intern]", index)
        lines[netz] = "    networks: !override [intern, web-archiv]"
        index = lines.index("  web-archiv: !reset {}")
        lines[index:index + 1] = [
            "  web-archiv: !override", f"    name: {project}-proxy", "    internal: true",
        ]
    if werkzeuge_image:
        index = lines.index("networks:")
        lines[index:index] = ["  werkzeuge:", f"    image: {werkzeuge_image}"]
    if mail_pruefung:
        index = lines.index("      ARCHIV_ROLLE: api")
        lines[index:index + 1] = [
            "      ARCHIV_ROLLE: api,worker",
            '      ARCHIV_WORKER_INTERVALL: "off"',
            '      ARCHIV_UEBERWACHUNG_INTERVALL: 2s',
            '      ARCHIV_VERWALTUNG_ABGLEICH_BEIM_START: "false"',
            "      ARCHIV_ALARM_EMPFAENGER_URINET: probe@example.invalid",
            "      QUARKUS_MAILER_HOST: mailpit",
            '      QUARKUS_MAILER_PORT: "1025"',
            '      QUARKUS_MAILER_MOCK: "false"',
            "      QUARKUS_MAILER_START_TLS: DISABLED",
            "      QUARKUS_MAILER_LOGIN: DISABLED",
            "      QUARKUS_MAILER_FROM: probe@example.invalid",
        ]
        index = lines.index("  api:")
        netz = lines.index("    networks: !override [intern]", index)
        lines[netz] = "    networks: !override [intern, werkzeuge]"
        index = lines.index("networks:")
        lines[index:index] = [
            "  mailpit:",
            "    image: axllent/mailpit:v1.35.0@sha256:e8e223dffcee725fc0e54371980e4c640a8994bcc38426a381f71988ef0749ec",
            "    networks: [werkzeuge]",
        ]
    for name in ("daten", "arbeit", "eingang"):
        lines.extend((f"  {name}:", f"    name: {project}-{name}"))
    lines.extend(("  ocr_arbeit:", f"    name: {project}-ocr-arbeit"))
    lines.append("secrets:")
    for name in SECRET_NAMES:
        lines.extend((f"  {name}:", f"    file: {json.dumps(str(secrets_dir / name))}"))
    override = temp / f"{override_name}.override.yml"
    if migration_dev:
        migration_index = lines.index("  migration:") + 2
        lines[migration_index:migration_index] = [
            "    read_only: false",
            "    mem_limit: 2g",
            "    cpus: 2.0",
        ]
    override.write_text("\n".join(lines) + "\n", encoding="utf-8")
    override.chmod(0o600)
    return override


def compose_command(project, override, *args, compose_file=COMPOSE_FILE):
    return [
        "docker", "compose", "--project-name", project,
        "--file", str(compose_file), "--file", str(override), *args,
    ]


def probe_env():
    env = os.environ.copy()
    env["ARCHIV_SFTP_ALLOWED_CIDRS"] = "127.0.0.1/32"
    env["ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE"] = "127.0.0.1/32"
    env["ARCHIV_WERKZEUGE_IMAGE"] = "archiv:werkzeuge-current"
    return env


def pruefe_namen_frei(project):
    containers = subprocess.run(
        ["docker", "ps", "--all", "--quiet", "--filter", f"label=com.docker.compose.project={project}"],
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.DEVNULL,
        check=False,
    )
    if containers.returncode != 0:
        raise ProbeFehler("Der Status der isolierten Testressourcen konnte nicht geprüft werden.")
    if containers.stdout.strip():
        raise ProbeFehler("Der zufällig gewählte Compose-Projektname ist bereits belegt.")
    for kind, name in (
        ("volume", f"{project}-daten"),
        ("volume", f"{project}-arbeit"),
        ("volume", f"{project}-eingang"),
        ("network", f"{project}-intern"),
    ):
        result = subprocess.run(
            ["docker", kind, "inspect", name],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            check=False,
        )
        if result.returncode == 0:
            raise ProbeFehler(f"Ressource besteht bereits; sie bleibt unangetastet: {kind}")


def pruefe_compose_isolation(project, override, compose_file, temp, *, pruefe_frei=False):
    modell = json.loads(ausfuehren(
        compose_command(project, override, "config", "--format", "json", compose_file=compose_file),
        env=probe_env(), timeout=30,
    ))
    for art in ("volumes", "networks"):
        for eintrag in modell.get(art, {}).values():
            name = eintrag.get("name", "")
            if eintrag.get("external") or not name.startswith((f"{project}-", f"{project}_")):
                raise ProbeFehler(f"Compose-{art} ist nicht auf das eigene Projekt begrenzt: {name}")
            if pruefe_frei:
                kind = "volume" if art == "volumes" else "network"
                result = subprocess.run(
                    ["docker", kind, "inspect", name], text=True,
                    stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, check=False,
                )
                if result.returncode == 0:
                    raise ProbeFehler(f"Ressource besteht bereits; sie bleibt unangetastet: {kind} {name}")
                meldung = result.stderr.lower()
                if f"no such {kind}" not in meldung and f"{kind} {name.lower()} not found" not in meldung:
                    raise ProbeFehler(f"Ressource konnte nicht geprüft werden: {kind} {name}")
    secrets_dir = (temp / "secrets").resolve()
    for name, eintrag in modell.get("secrets", {}).items():
        datei = eintrag.get("file")
        if eintrag.get("external") or not datei or not Path(datei).resolve().is_relative_to(secrets_dir):
            raise ProbeFehler(f"Compose-Secret liegt nicht im eigenen temporären Verzeichnis: {name}")


def baue_image(tag, backend, timeout=3600):
    # Ohne Keycloak-Dienst soll Readiness trotzdem Datenbank und Mandantenschemas prüfen.
    ausfuehren(
        [
            "mvn", "-ntp", "-f", str(backend / "pom.xml"), "package", "-Dmaven.test.skip=true",
            "-Dquarkus.oidc.health.enabled=false", "-Dquarkus.quinoa=false",
        ],
        cwd=backend.parent,
        timeout=timeout,
    )
    werkzeug = backend / "src/main/docker/werkzeug-dienst.py"
    if werkzeug.is_file():
        shutil.copyfile(werkzeug, backend / "werkzeug-dienst.py")
        with (backend / ".dockerignore").open("a", encoding="utf-8") as ignore:
            ignore.write("\n!werkzeug-dienst.py\n")
    ausfuehren(
        ["docker", "build", "--tag", tag, "--file", str(backend / "src/main/docker/Dockerfile.jvm"), str(backend)],
        timeout=timeout,
    )


def exportiere_stand(ref, target):
    target.mkdir(parents=True)
    archive = target / "quellstand.tar"
    with archive.open("wb") as stream:
        completed = subprocess.run(
            ["git", "-C", str(ROOT), "archive", "--format=tar", ref, "backend", "frontend",
             "deploy/infomaniak/compose.yml", "deploy/infomaniak/keycloak", "deploy/keycloak"],
            stdout=stream,
            stderr=subprocess.PIPE,
            check=False,
        )
    if completed.returncode != 0:
        raise ProbeFehler("Quellstand für die Vorversion konnte nicht gelesen werden.")
    with tarfile.open(archive, mode="r:") as tar:
        tar.extractall(target, filter="data")
    archive.unlink()
    target_frontend = target / "frontend"
    ausfuehren(["npm", "ci", "--include=dev", "--prefix", str(target_frontend)], cwd=target, timeout=1200)
    builder_package = json.loads((target_frontend / "node_modules/@angular/build/package.json").read_text())
    frontend_package = json.loads((target_frontend / "package.json").read_text())
    if builder_package["version"] != frontend_package["devDependencies"]["@angular/build"]:
        raise ProbeFehler("Der Frontend-Build benötigt @angular/build aus den Entwicklungsabhängigkeiten.")
    return target / "backend"


def baue_mandanten_image(backend, temp, tag):
    context = temp / "mandanten-build"
    (context / "backend").parent.mkdir(parents=True)
    shutil.copytree(
        backend,
        context / "backend",
        ignore=shutil.ignore_patterns(".dockerignore", "target", "node_modules", "test"),
    )
    shutil.copytree(backend.parent / "frontend/openapi", context / "frontend/openapi")
    probe_stub = context / "backend/src/main/java/ch/urinet/archiv/mandant/adapter/out/stub"
    probe_stub.mkdir(parents=True)
    (probe_stub / "MandantBucketLokaleProbe.java").write_text(
        """package ch.urinet.archiv.mandant.adapter.out.stub;

import ch.urinet.archiv.mandant.application.MandantBucket;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

@Alternative
@Priority(1)
@ApplicationScoped
public class MandantBucketLokaleProbe implements MandantBucket {
    @Override
    public void einrichten(String bucket) {
    }

    @Override
    public boolean entfernenWennLeer(String bucket) {
        return true;
    }
}
""",
        encoding="utf-8",
    )
    dockerfile = temp / "Dockerfile.mandant"
    namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
    pom = ET.parse(backend / "pom.xml")
    quarkus_version = pom.findtext(
        ".//m:quarkus.platform.version", namespaces=namespace
    )
    if not quarkus_version:
        raise ProbeFehler("Die Quarkus-Version fehlt in der Maven-Konfiguration.")
    cucumber_version = pom.findtext(".//m:quarkus-cucumber.version", namespaces=namespace)
    if not cucumber_version:
        raise ProbeFehler("Die Quarkus-Cucumber-Version fehlt in der Maven-Konfiguration.")
    dockerfile.write_text(
        "\n".join(
            (
                "FROM maven:3.9.11-eclipse-temurin-25",
                "RUN groupadd --system --gid 10001 archiv && useradd --system --uid 10001 --gid archiv "
                "--create-home archiv && install -d -o 10001 -g 10001 /workspace/backend "
                "/workspace/frontend/openapi /opt/maven-repository "
                "/var/lib/archiv/arbeit",
                "WORKDIR /workspace/backend",
                "COPY --chown=10001:10001 backend/ .",
                "COPY --chown=10001:10001 frontend/openapi/ /workspace/frontend/openapi/",
                "USER 10001:10001",
                "RUN mvn -ntp -Dmaven.repo.local=/opt/maven-repository "
                f"dependency:get -Dartifact=io.quarkus:quarkus-devui:{quarkus_version} && "
                "mvn -ntp -Dmaven.repo.local=/opt/maven-repository "
                f"dependency:get -Dartifact=io.quarkus:quarkus-devui-deployment:{quarkus_version} && "
                "mvn -ntp -Dmaven.repo.local=/opt/maven-repository "
                f"dependency:get -Dartifact=io.quarkus.qute:qute-debug:{quarkus_version} && "
                "mvn -ntp -Dmaven.repo.local=/opt/maven-repository "
                f"dependency:get -Dartifact=io.quarkiverse.cucumber:quarkus-cucumber-deployment:{cucumber_version} && "
                "mvn -ntp -Dmaven.repo.local=/opt/maven-repository dependency:resolve-plugins && "
                "mvn -ntp -Dmaven.repo.local=/opt/maven-repository -Dquarkus.quinoa=false "
                "-DincludeScope=test dependency:resolve && mvn -ntp -Dmaven.repo.local=/opt/maven-repository "
                "-Dquarkus.quinoa=false compile",
                "",
            )
        ),
        encoding="utf-8",
    )
    ausfuehren(
        ["docker", "build", "--tag", tag, "--file", str(dockerfile), str(context)],
        timeout=3600,
    )


def image_bauen(base_ref, head_ref, temp, suffix, built_tags):
    base_tag = f"archiv:kbdep-base-{suffix}"
    tenant_tag = f"archiv:kbdep-tenant-{suffix}"
    head_tag = f"archiv:kbdep-head-{suffix}"
    db_tag = f"archiv:db-kbdep-{suffix}"
    werkzeuge_tag = f"archiv:kbdep-werkzeuge-{suffix}"
    for tag in (base_tag, tenant_tag, head_tag, db_tag, werkzeuge_tag):
        result = subprocess.run(
            ["docker", "image", "inspect", tag],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            check=False,
        )
        if result.returncode == 0:
            raise ProbeFehler("Ein zufällig gewählter Test-Image-Name ist bereits belegt.")
    base_backend = exportiere_stand(base_ref, temp / "vorversion")
    head_backend = base_backend if base_ref == head_ref else exportiere_stand(head_ref, temp / "aktuell")
    baue_image(base_tag, base_backend)
    built_tags.append(base_tag)
    baue_mandanten_image(base_backend, temp, tenant_tag)
    built_tags.append(tenant_tag)
    if base_ref == head_ref or subprocess.run(
        ["git", "-C", str(ROOT), "diff", "--quiet", base_ref, head_ref, "--", "backend", "frontend"],
        check=False,
    ).returncode == 0:
        ausfuehren(["docker", "image", "tag", base_tag, head_tag])
        built_tags.append(head_tag)
    else:
        baue_image(head_tag, head_backend)
        built_tags.append(head_tag)
    ausfuehren(
        [
            "docker", "build", "--tag", db_tag,
            "--file", str(ROOT / "deploy/infomaniak/db/Dockerfile"),
            str(ROOT / "deploy/infomaniak/db"),
        ],
        timeout=3600,
    )
    built_tags.append(db_tag)
    docker = head_backend / "src/main/docker"
    ausfuehren(["docker", "build", "--target", "werkzeuge", "--tag", werkzeuge_tag,
                "--file", str(docker / "Dockerfile.jvm"), str(docker)], timeout=3600)
    built_tags.append(werkzeuge_tag)
    return base_tag, head_tag, db_tag, tenant_tag, werkzeuge_tag


def starte_und_warte(project, override, service, compose_file):
    ausfuehren(
        compose_command(project, override, "up", "--detach", "--wait", "--wait-timeout", "600", service,
                        compose_file=compose_file),
        env=probe_env(),
        timeout=660,
    )


def dienst_stoppen(project, override, service, compose_file):
    ausfuehren(
        compose_command(project, override, "stop", service, compose_file=compose_file),
        env=probe_env(),
        timeout=60,
    )


def migration_ausfuehren(project, override, output_file, compose_file):
    start = time.monotonic()
    result = subprocess.run(
        compose_command(project, override, "run", "--rm", "--no-deps", "migration", compose_file=compose_file),
        env=probe_env(),
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        timeout=900,
        check=False,
    )
    output_file.write_text(result.stdout, encoding="utf-8")
    if result.returncode != 0:
        print(result.stdout, file=sys.stderr, end="" if result.stdout.endswith("\n") else "\n")
        raise ProbeFehler(f"Migrationslauf fehlgeschlagen (Exit {result.returncode}).")
    dauer = time.monotonic() - start
    print(f"Migration erfolgreich abgeschlossen ({dauer:.1f} Sekunden).")
    return dauer


def sql_im_db_ausfuehren(project, override, compose_file, sql):
    result = subprocess.run(
        compose_command(
            project, override, "exec", "--no-TTY", "db", "psql", "--no-psqlrc",
            "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", "archiv", "-qAt", "-F", "|",
            compose_file=compose_file,
        ),
        env=probe_env(),
        input=sql,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        timeout=30,
        check=False,
    )
    if result.returncode != 0:
        raise ProbeFehler(f"Lokale SQL-Prüfung fehlgeschlagen (Exit {result.returncode}).")
    return result.stdout.strip()


def alten_fehlerauftrag_anlegen(project, override, compose_file, mandant):
    if mandant not in PROBE_MANDANTEN:
        raise ProbeFehler("Unbekannter synthetischer Mandant für den Altauftrag.")
    ausgabe = sql_im_db_ausfuehren(
        project, override, compose_file,
        f"""
        insert into public.auftrag (mandant, typ, nutzlast, status, fehler, beendet)
        values ('{mandant}', 'TEST_DEPLOY_PROBE_ALT', '{{}}'::jsonb, 'FEHLER', 'synthetisch', clock_timestamp())
        returning id;
        """,
    )
    try:
        return int(ausgabe)
    except ValueError as exc:
        raise ProbeFehler("Der synthetische Vorversionsauftrag erhielt keine gültige ID.") from exc


def alarmtabelle_vorhanden(project, override, compose_file) -> bool:
    """Vor der Migration fragen: Eine Vorversion mit Alarmtabelle meldet auch den Altauftrag."""
    ausgabe = sql_im_db_ausfuehren(
        project, override, compose_file,
        "select (to_regclass('public.auftrag_alarm') is not null)::int;",
    )
    if ausgabe not in ("0", "1"):
        raise ProbeFehler("Der Bestand der Alarmtabelle in der Vorversion ist nicht bestimmbar.")
    return ausgabe == "1"


def alarm_migration_pruefen(project, override, compose_file, alter_auftrag, mandant, *, vorversion_mit_alarm=False):
    if mandant not in PROBE_MANDANTEN:
        raise ProbeFehler("Unbekannter synthetischer Mandant für die Alarmprüfung.")
    ausgabe = sql_im_db_ausfuehren(
        project, override, compose_file,
        f"""
        begin;
        set local role archiv_app;
        insert into public.auftrag (mandant, typ, nutzlast, status, fehler, beendet)
        values ('{mandant}', 'TEST_DEPLOY_PROBE_NEU', '{{}}'::jsonb, 'FEHLER', 'synthetisch', clock_timestamp())
        returning id;
        commit;
        """,
    )
    try:
        neuer_auftrag = int(ausgabe)
    except ValueError as exc:
        raise ProbeFehler("Der synthetische Fehlerauftrag erhielt keine gültige ID.") from exc
    pruefung = sql_im_db_ausfuehren(
        project, override, compose_file,
        f"""
        select
          has_table_privilege('archiv_app', 'public.auftrag_alarm', 'SELECT')::int,
          has_table_privilege('archiv_app', 'public.auftrag_alarm', 'INSERT')::int,
          has_table_privilege('archiv_app', 'public.auftrag_alarm', 'UPDATE')::int,
          has_table_privilege('archiv_app', 'public.auftrag_alarm', 'DELETE')::int,
          has_table_privilege('archiv_app', 'public.auftrag_alarm_takt', 'SELECT')::int,
          has_table_privilege('archiv_app', 'public.auftrag_alarm_takt', 'INSERT')::int,
          has_table_privilege('archiv_app', 'public.auftrag_alarm_takt', 'UPDATE')::int,
          has_table_privilege('archiv_app', 'public.auftrag_alarm_takt', 'DELETE')::int,
          (select count(*) from public.auftrag_alarm where auftrag_id = {alter_auftrag}),
          (select count(*) from public.auftrag_alarm where auftrag_id = {neuer_auftrag});
        """,
    )
    if pruefung != f"1|0|1|1|1|1|1|0|{int(vorversion_mit_alarm)}|1":
        raise ProbeFehler("Auftragsalarm-Migration, App-Rechte oder Altbestandprüfung weicht ab.")
    print("Auftragsalarm-Migration, App-Rechte und Fehlerabgrenzung geprüft.")
    return neuer_auftrag


def alarmtakt_vorstellen(project, override, compose_file):
    mandanten = ", ".join(f"'{mandant}'" for mandant in PROBE_MANDANTEN)
    anzahl = sql_im_db_ausfuehren(
        project, override, compose_file,
        f"""
        with vorgestellt as (
          update public.auftrag_alarm_takt
          set zuletzt_gemeldet = zuletzt_gemeldet - interval '1 hour'
          where mandant in ({mandanten}) and zuletzt_gemeldet is not null
          returning mandant
        )
        select count(*) from vorgestellt;
        """,
    )
    if anzahl != str(len(PROBE_MANDANTEN)):
        raise ProbeFehler("Der Alarmtakt der synthetischen Mandanten konnte nicht vorgestellt werden.")


def alarm_mails(project, override, compose_file):
    def lesen(pfad):
        try:
            antwort = ausfuehren(
                compose_command(
                    project, override, "exec", "--no-TTY", "werkzeuge", "python3", "-c",
                    "import sys, urllib.request; "
                    "o = urllib.request.build_opener(urllib.request.ProxyHandler({})); "
                    "print(o.open('http://mailpit:8025' + sys.argv[1], timeout=5).read().decode())",
                    pfad, compose_file=compose_file,
                ),
                env=probe_env(), timeout=15, ausgabe_bei_fehler=False,
            )
            return json.loads(antwort)
        except (ProbeFehler, ValueError) as exc:
            raise ProbeFehler("Der lokale Mailempfänger konnte nicht gelesen werden.") from exc

    liste = lesen("/api/v1/messages")
    if not isinstance(liste, dict) or not isinstance(liste.get("messages"), list):
        raise ProbeFehler("Der lokale Mailempfänger lieferte eine ungültige Nachrichtenliste.")
    nachrichten = []
    for eintrag in liste["messages"]:
        if eintrag.get("Subject") == "UriNet Archiv: Fehlgeschlagene Aufträge":
            identitaet = eintrag.get("ID")
            if (not isinstance(identitaet, str) or len(identitaet) > 256
                    or not re.fullmatch(r"[A-Za-z0-9_-]+", identitaet)):
                raise ProbeFehler("Der lokale Mailempfänger lieferte eine ungültige Nachrichten-ID.")
            nachricht = lesen("/api/v1/message/" + urllib.parse.quote(identitaet, safe=""))
            if not isinstance(nachricht, dict) or not isinstance(nachricht.get("Text"), str):
                raise ProbeFehler("Der lokale Mailempfänger lieferte eine ungültige Nachricht.")
            if not any(empfaenger.get("Address") == "probe@example.invalid"
                       for empfaenger in nachricht.get("To", []) if isinstance(empfaenger, dict)):
                raise ProbeFehler("Der Auftragsalarm hat nicht den lokalen Testempfänger erreicht.")
            nachrichten.append(nachricht["Text"].replace("\r\n", "\n"))
    return nachrichten


def alarm_zustellung_pruefen(project, override, compose_file, alte_auftraege, neue_auftraege, *,
                            vorversion_mit_alarm, zeitgrenze=90):
    erwartete_auftraege = list(neue_auftraege.items())
    if vorversion_mit_alarm:
        erwartete_auftraege += list(alte_auftraege.items())
    ende = time.monotonic() + zeitgrenze
    while True:
        mails = alarm_mails(project, override, compose_file)
        if not vorversion_mit_alarm:
            for alt in alte_auftraege.values():
                if any(f"Auftrag: {alt}," in mail for mail in mails):
                    raise ProbeFehler("Ein alter Fehlerauftrag wurde per Mail gemeldet.")
        if len(mails) > len(erwartete_auftraege):
            raise ProbeFehler("Zu viele Auftragsalarm-Mails empfangen.")
        if len(mails) == len(erwartete_auftraege):
            if all(
                sum(f"Auftrag: {auftrag}," in mail for mail in mails) == 1
                and sum(f"Mandant: {mandant}\n" in mail and f"Auftrag: {auftrag}," in mail for mail in mails) == 1
                for mandant, auftrag in erwartete_auftraege
            ):
                break
            raise ProbeFehler("Auftragsalarm-Mails stimmen nicht mit den Fehleraufträgen überein.")
        if time.monotonic() >= ende:
            raise ProbeFehler("Auftragsalarm-Mails fehlen oder stimmen nicht mit den Fehleraufträgen überein.")
        time.sleep(2)
    time.sleep(6)
    if alarm_mails(project, override, compose_file) != mails:
        raise ProbeFehler("Auftragsalarm-Mails wurden erneut oder verändert zugestellt.")
    print(f"Auftragsalarm-Zustellung für {len(erwartete_auftraege)} Aufträge geprüft.")


def mandant_anlegen(project, override, temp, db_image, tenant_image, api_image, compose_file, mandant_code):
    tenant_override = yaml_override(
        temp, project, db_image, tenant_image, api_image, migration_dev=True, override_name="mandant"
    )
    pruefe_compose_isolation(project, tenant_override, compose_file, temp)
    output_file = temp / f"tenant-create-{mandant_code}.log"
    command = """
set -eu
mandant_code=$1
log=/tmp/mandant-anlegen.log
mvn -o -ntp -f pom.xml -Dmaven.repo.local=/opt/maven-repository \\
  "-Dquarkus.args=mandant anlegen $mandant_code" -Dquarkus.quinoa=false \\
  -Dquarkus.s3.aws.credentials.type=anonymous \\
  -Dquarkus.test.continuous-testing=disabled quarkus:dev >"$log" 2>&1 &
pid=$!
while kill -0 "$pid" 2>/dev/null; do
  if grep -Fq "Mandant $mandant_code angelegt:" "$log"; then
    kill -TERM "$pid"
    wait "$pid" || true
    cat "$log"
    exit 0
  fi
  if grep -Fq '[INFO] BUILD FAILURE' "$log" || grep -Fq 'Start fehlgeschlagen:' "$log" \\
      || grep -Fq 'Technischer Fehler:' "$log"; then
    kill -TERM "$pid"
    wait "$pid" || true
    cat "$log"
    exit 1
  fi
  sleep 1
done
status=0
wait "$pid" || status=$?
cat "$log"
grep -Fq "Mandant $mandant_code angelegt:" "$log" && exit 0
exit "$status"
"""
    command = [
        *compose_command(
            project,
            tenant_override,
            "run",
            "--rm",
            "--no-deps",
            "-e",
            "QUARKUS_PROFILE=dev",
            "-e",
            "ARCHIV_ABLAGE_MANIFEST_SPERRMODUS=COMPLIANCE",
            "-e",
            "ARCHIV_ABLAGE_MANIFEST_MAX_SPERRFRIST=",
            "-e",
            "ARCHIV_ABLAGE_MAX_SPERRFRIST=",
            "-e",
            "QUARKUS_DATASOURCE_JDBC_URL=jdbc:postgresql://db:5432/archiv",
            "-e",
            "QUARKUS_DATASOURCE_USERNAME=archiv_owner",
            "-e",
            "QUARKUS_DATASOURCE_PASSWORD=${archiv_db_owner}",
            "-e",
            "QUARKUS_LIQUIBASE_USERNAME=archiv_owner",
            "-e",
            "QUARKUS_LIQUIBASE_PASSWORD=${archiv_db_owner}",
            "-e",
            "SMALLRYE_CONFIG_SOURCE_FILE_LOCATIONS=/run/secrets",
            "-e",
            "QUARKUS_S3_AWS_CREDENTIALS_TYPE=anonymous",
            "-e",
            "ARCHIV_ENTWICKLUNG_MINIO_PORT=9000",
            "-e",
            "ARCHIV_ABLAGE_MANIFEST_SPERRMODUS=COMPLIANCE",
            "-e",
            "ARCHIV_ABLAGE_MANIFEST_MAX_SPERRFRIST=",
            "-e",
            "ARCHIV_ABLAGE_MAX_SPERRFRIST=",
            "-e",
            "QUARKUS_OIDC_TENANT_ENABLED=false",
            "-e",
            "QUARKUS_DEVSERVICES_ENABLED=false",
            "-e",
            "QUARKUS_QUINOA=false",
            "-e",
            "QUARKUS_HTTP_HOST_ENABLED=false",
            "-e",
            "MAVEN_OPTS=-Djansi.tmpdir=/tmp -Xmx1024m "
            "-XX:MaxMetaspaceSize=256m -XX:ReservedCodeCacheSize=32m -Xss512k -XX:+UseSerialGC",
            "--entrypoint",
            "/bin/sh",
            "migration",
            "-c",
            command,
            "probe",
            mandant_code,
            compose_file=compose_file,
        ),
    ]
    result = subprocess.run(
        command,
        env=probe_env(),
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        timeout=900,
        check=False,
    )
    output_file.write_text(result.stdout, encoding="utf-8")
    if result.returncode != 0 or f"Mandant {mandant_code} angelegt:" not in result.stdout:
        print(result.stdout, file=sys.stderr, end="" if result.stdout.endswith("\n") else "\n")
        raise ProbeFehler(
            f"Mandant «{mandant_code}» konnte mit der Vorversion nicht angelegt werden (Exit {result.returncode})."
        )
    print("Vorversionsmandant angelegt.")


def api_healthcheck_port(compose_file):
    try:
        lines = compose_file.read_text(encoding="utf-8").splitlines()
    except OSError as exc:
        raise ProbeFehler(f"Healthcheck der API konnte nicht gelesen werden: {compose_file}") from exc

    api_start = next((i for i, line in enumerate(lines) if re.fullmatch(r"  api:\s*", line)), None)
    if api_start is None:
        raise ProbeFehler(f"Dienst api fehlt in der Compose-Datei: {compose_file}")

    api_end = next(
        (i for i in range(api_start + 1, len(lines))
         if re.fullmatch(r"  [^\s:#][^:]*:\s*", lines[i])),
        len(lines),
    )
    healthcheck_start = next(
        (i for i in range(api_start + 1, api_end) if re.fullmatch(r"    healthcheck:\s*", lines[i])),
        None,
    )
    if healthcheck_start is None:
        raise ProbeFehler(f"Healthcheck für Dienst api fehlt in der Compose-Datei: {compose_file}")

    test_start = next(
        (i for i in range(healthcheck_start + 1, api_end) if re.match(r"      test\s*:", lines[i])),
        None,
    )
    if test_start is None:
        raise ProbeFehler(f"Healthcheck-Test für Dienst api fehlt in der Compose-Datei: {compose_file}")

    test_lines = [lines[test_start]]
    for line in lines[test_start + 1:]:
        if line.strip() and len(line) - len(line.lstrip()) <= 6:
            break
        test_lines.append(line)

    match = re.search(r"/dev/tcp/(?:127\.0\.0\.1|localhost)/(\d+)", "\n".join(test_lines))
    if match is None:
        raise ProbeFehler(f"Healthcheck der API enthält keinen erkennbaren Readiness-Port: {compose_file}")
    return int(match.group(1))


def api_bereit(project, override, compose_file):
    port = api_healthcheck_port(compose_file)
    ende = time.monotonic() + 30
    while time.monotonic() < ende:
        result = subprocess.run(
            compose_command(
                project,
                override,
                "exec",
                "--no-TTY",
                "api",
                "bash",
                "-c",
                f"exec 3<>/dev/tcp/127.0.0.1/{port} && "
                "printf 'GET /q/health/ready HTTP/1.0\\r\\nHost: localhost\\r\\n\\r\\n' >&3 && head -n1 <&3",
                compose_file=compose_file,
            ),
            env=probe_env(),
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            timeout=5,
            check=False,
        )
        if result.returncode == 0 and " 200 " in result.stdout:
            print("API meldet bereit.")
            return
        antwort = result.stdout.strip().splitlines()
        letzte_antwort = antwort[-1] if antwort else "keine HTTP-Antwort"
        if result.returncode != 0:
            letzte_antwort = f"Containerprüfung Exit {result.returncode}: {result.stdout.strip()[-300:]}"
        time.sleep(1)
    raise ProbeFehler(f"Die API hat den Readiness-Endpunkt nicht als bereit gemeldet ({letzte_antwort}).")


def mandant_pruefen(project, override, compose_file, mandant) -> tuple[dict[str, str], bool]:
    if mandant not in PROBE_MANDANTEN:
        raise ProbeFehler("Unbekannter synthetischer Mandant für die Mandantenprüfung.")
    result = subprocess.run(
        compose_command(
            project,
            override,
            "run",
            "--rm",
            "--no-deps",
            "--no-TTY",
            "-e",
            "QUARKUS_PROFILE=prod",
            "-e",
            "ARCHIV_ROLLE=kommando",
            "-e",
            "ARCHIV_ABLAGE_MANIFEST_SPERRMODUS=COMPLIANCE",
            "-e",
            "ARCHIV_ABLAGE_MANIFEST_MAX_SPERRFRIST=",
            "-e",
            "ARCHIV_ABLAGE_MAX_SPERRFRIST=",
            "-e",
            "QUARKUS_DATASOURCE_JDBC_URL=jdbc:postgresql://db:5432/archiv",
            "-e",
            "QUARKUS_DATASOURCE_USERNAME=archiv_app",
            "-e",
            "QUARKUS_DATASOURCE_PASSWORD=${archiv_db_app}",
            "-e",
            "QUARKUS_LIQUIBASE_USERNAME=archiv_owner",
            "-e",
            "QUARKUS_LIQUIBASE_PASSWORD=${archiv_db_owner}",
            "-e",
            "SMALLRYE_CONFIG_SOURCE_FILE_LOCATIONS=/run/secrets",
            "-e",
            "QUARKUS_DEVSERVICES_ENABLED=false",
            "-e",
            "QUARKUS_OIDC_TENANT_ENABLED=false",
            "-e",
            "QUARKUS_S3_AWS_CREDENTIALS_TYPE=anonymous",
            "-e",
            "QUARKUS_S3_ENDPOINT_OVERRIDE=http://127.0.0.1:1",
            "-e",
            "QUARKUS_S3_AWS_REGION=us-east-1",
            "-e",
            "ARCHIV_MANDANTEN=urinet fabian-aschwanden",
            "--entrypoint",
            "java",
            "api",
            "-Darchiv.benachrichtigung.empfaenger.urinet=probe@example.invalid",
            "-Darchiv.benachrichtigung.empfaenger.fabian-aschwanden=probe@example.invalid",
            "-jar",
            "/deployments/quarkus-run.jar",
            "mandant",
            "pruefen",
            mandant,
            "--json",
            compose_file=compose_file,
        ),
        env=probe_env(),
        text=True,
        stdin=subprocess.DEVNULL,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        timeout=180,
        check=False,
    )
    if result.returncode not in (0, 1):
        raise ProbeFehler(f"«mandant pruefen» fehlgeschlagen (Exit {result.returncode}).")
    bericht = None
    for zeile in reversed(result.stdout.splitlines()):
        if not zeile.strip().startswith("{"):
            continue
        try:
            kandidat = json.loads(zeile)
        except json.JSONDecodeError:
            continue
        if isinstance(kandidat, dict) and isinstance(kandidat.get("pruefpunkte"), list):
            bericht = kandidat
            break
    if bericht is None:
        raise ProbeFehler("«mandant pruefen» lieferte keinen gültigen Prüfbericht.")
    pruefpunkte = bericht["pruefpunkte"]
    pruefpunkte_nach_name = {punkt.get("name"): punkt.get("status") for punkt in pruefpunkte}
    pflichtpunkte = {
        "Mandant", "Registerzuordnung", "Schema", "Dokumente", "Seed",
        "Dokumentarten", "Klassifikationen", "Regeln",
    }
    abweichungen = [
        f"{punkt.get('name')}: {punkt.get('status')}"
        for punkt in pruefpunkte
        if punkt.get("status") == "FEHLT"
        or punkt.get("name") in pflichtpunkte and punkt.get("status") != "OK"
        or punkt.get("name") == "Konfiguration" and punkt.get("status") != "OK"
    ]
    abweichungen.extend(
        f"{name}: fehlt" for name in sorted(pflichtpunkte - pruefpunkte_nach_name.keys())
    )
    if abweichungen:
        print("«mandant pruefen» meldet: " + ", ".join(sorted(set(abweichungen))))
    nicht_pruefbar = sum(punkt.get("status") == "NICHT_PRUEFBAR" for punkt in pruefpunkte)
    if not abweichungen and result.returncode == 0:
        print(f"«mandant pruefen»: keine Abweichungen; {nicht_pruefbar} Punkte nicht prüfbar.")
    return pruefpunkte_nach_name, result.returncode != 0 or bool(abweichungen)


def mandanten_vergleichen(mandant_code, vorher, nachher) -> bool:
    schlechter = sorted(
        name for name, status in vorher.items() if status == "OK" and nachher.get(name) != "OK"
    )
    if schlechter:
        print(
            f"«mandant pruefen {mandant_code}» nach der Migration schlechter: {', '.join(schlechter)}"
        )
        return True
    print(
        f"«mandant pruefen {mandant_code}» nach der Migration nicht schlechter: "
        + ", ".join(f"{name} {status}" for name, status in sorted(nachher.items()))
    )
    return False


def sicherungskommando_pruefen(project, override, compose_file):
    """Wie deploy/backup/taeglich.sh: Kommando im Wegwerf-Container des API-Dienstes, ohne Eigentümer-Secret."""
    result = subprocess.run(
        compose_command(project, override, "run", "--rm", "--no-deps", "--no-TTY", "api", "sh", "-c",
                        'exec java ${JAVA_OPTS_APPEND:-} -jar /deployments/quarkus-run.jar "$@"', "archiv",
                        "sicherung", "festhalten", "--art", "db", "--sha256", "0" * 64, compose_file=compose_file),
        env=probe_env(),
        text=True,
        stdin=subprocess.DEVNULL,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        timeout=180,
        check=False,
    )
    if result.returncode != 0:
        print(result.stdout[-3000:], file=sys.stderr)
        raise ProbeFehler(f"«sicherung festhalten» ist im API-Dienst fehlgeschlagen (Exit {result.returncode}).")
    print("Sicherungskommando läuft im API-Dienst.")


def logs_ausgeben(project, override, migration_log, compose_file):
    if migration_log.is_file() and migration_log.stat().st_size:
        print("Log des Migrationslaufs:", file=sys.stderr)
        print(migration_log.read_text(encoding="utf-8"), file=sys.stderr, end="")
    result = subprocess.run(
        compose_command(project, override, "logs", "--no-color", "db", "migration", "api", compose_file=compose_file),
        env=probe_env(),
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        timeout=30,
        check=False,
    )
    if result.stdout:
        print("Container-Logs:", file=sys.stderr)
        print(result.stdout, file=sys.stderr, end="" if result.stdout.endswith("\n") else "\n")


def projekt_pruefen(name, project, temp, images, head_compose, base_compose, *, upgrade=False,
                    kc_image=None, kc_test=None):
    base_tag, head_tag, db_tag, tenant_tag, werkzeuge_tag = images
    migration_log = temp / f"{name}.migration.log"
    pruefe_namen_frei(project)
    head_override = yaml_override(temp, project, db_tag, head_tag, head_tag, override_name=f"{name}-head",
                                  werkzeuge_image=werkzeuge_tag, mail_pruefung=upgrade,
                                  proxy_pruefung=kc_image is not None)
    pruefe_compose_isolation(project, head_override, head_compose, temp, pruefe_frei=True)
    if upgrade:
        override = yaml_override(temp, project, db_tag, base_tag, base_tag, override_name=f"{name}-basis")
        compose_file = base_compose
        pruefe_compose_isolation(project, override, compose_file, temp, pruefe_frei=True)
    else:
        override = head_override
        compose_file = head_compose
    mandant_pruefung_abweichend = False
    pruefpunkte_vor_migration = {}
    try:
        starte_und_warte(project, override, "db", compose_file)
        migration_ausfuehren(project, override, migration_log, compose_file)
        if upgrade:
            for mandant_code in PROBE_MANDANTEN:
                mandant_anlegen(
                    project, override, temp, db_tag, tenant_tag, base_tag, compose_file, mandant_code
                )
            vorversion_mit_alarm = alarmtabelle_vorhanden(project, override, compose_file)
            alte_auftraege = {
                mandant_code: alten_fehlerauftrag_anlegen(project, override, compose_file, mandant_code)
                for mandant_code in PROBE_MANDANTEN
            }
            starte_und_warte(project, override, "api", compose_file)
            api_bereit(project, override, compose_file)
            pruefpunkte_vor_migration = {
                mandant_code: mandant_pruefen(project, override, compose_file, mandant_code)[0]
                for mandant_code in PROBE_MANDANTEN
            }
            dienst_stoppen(project, override, "api", compose_file)
            unterbruch_start = time.monotonic()
            override, compose_file = head_override, head_compose
            migration_ausfuehren(project, override, migration_log, compose_file)
            starte_und_warte(project, override, "mailpit", compose_file)
        starte_und_warte(project, override, "werkzeuge", compose_file)
        starte_und_warte(project, override, "api", compose_file)
        api_bereit(project, override, compose_file)
        if kc_image:
            env = probe_env()
            env["KEYCLOAK_TEST_IMAGE"] = kc_image
            env["KEYCLOAK_ZUGANG_TEST_PROXY"] = f"{project}-proxy"
            print("Netztrennung mit Wegwerf-Containern prüfen.")
            ausfuehren(["bash", str(kc_test)], env=env, timeout=600)
        if upgrade:
            print(f"Unterbruch bis Readiness nach dem Upgrade: {time.monotonic() - unterbruch_start:.1f} Sekunden.")
            time.sleep(6)
            alarm_zustellung_pruefen(
                project, override, compose_file, alte_auftraege, {}, vorversion_mit_alarm=vorversion_mit_alarm
            )
            if vorversion_mit_alarm:
                alarmtakt_vorstellen(project, override, compose_file)
            neue_auftraege = {}
            for mandant_code in PROBE_MANDANTEN:
                pruefpunkte_nach_migration, abweichend = mandant_pruefen(
                    project, override, compose_file, mandant_code
                )
                mandant_pruefung_abweichend |= mandanten_vergleichen(
                    mandant_code, pruefpunkte_vor_migration[mandant_code], pruefpunkte_nach_migration
                )
                mandant_pruefung_abweichend |= abweichend
                neue_auftraege[mandant_code] = alarm_migration_pruefen(
                    project, override, compose_file, alte_auftraege[mandant_code], mandant_code,
                    vorversion_mit_alarm=vorversion_mit_alarm,
                )
            alarm_zustellung_pruefen(
                project, override, compose_file, alte_auftraege, neue_auftraege,
                vorversion_mit_alarm=vorversion_mit_alarm,
            )
            sicherungskommando_pruefen(project, override, compose_file)
            dienst_stoppen(project, override, "api", compose_file)
            alte_version_bereit = False
            rueckweg_fehler = None
            try:
                alte_override = yaml_override(
                    temp, project, db_tag, base_tag, base_tag, override_name=f"{name}-rueckweg"
                )
                starte_und_warte(project, alte_override, "api", base_compose)
                api_bereit(project, alte_override, base_compose)
                alte_version_bereit = True
            except ProbeFehler as exc:
                rueckweg_fehler = str(exc)
            finally:
                dienst_stoppen(project, override, "api", head_compose)
            if alte_version_bereit:
                print("Vorversions-API nach der Migration bereit.")
            else:
                print(f"Vorversions-API nach der Migration nicht bereit: {rueckweg_fehler}")
            starte_und_warte(project, head_override, "api", head_compose)
            api_bereit(project, head_override, head_compose)
            if not alte_version_bereit:
                raise ProbeFehler("Rückweg mit der Vorversion war nach der Migration nicht bereit.")
            if mandant_pruefung_abweichend:
                raise ProbeFehler("«mandant pruefen» meldet mindestens eine Abweichung.")
    except (ProbeFehler, subprocess.TimeoutExpired) as exc:
        print(f"Fehler im Fall «{name}»: {exc}", file=sys.stderr)
        logs_ausgeben(project, override, migration_log, compose_file)
        raise
    finally:
        with sigterm_ignorieren():
            cleanup_error = False
            for argumente, meldung in (
                (("rm", "--force", "--stop", "migration"), "Eigener Migrationscontainer konnte nicht entfernt werden"),
                (("down", "--volumes", "--timeout", "20"), "Eigene Compose-Ressourcen konnten nicht vollständig entfernt werden"),
            ):
                try:
                    cleanup = subprocess.run(
                        compose_command(project, override, *argumente, compose_file=compose_file),
                        env=probe_env(),
                        text=True,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.STDOUT,
                        timeout=60,
                        check=False,
                    )
                    if cleanup.returncode == 0:
                        continue
                    detail = cleanup.stdout
                except (OSError, subprocess.TimeoutExpired) as exc:
                    detail = str(exc)
                cleanup_error = True
                print(f"{meldung}:", file=sys.stderr)
                if detail:
                    print(detail, file=sys.stderr, end="" if detail.endswith("\n") else "\n")
            if cleanup_error and sys.exc_info()[0] is None:
                raise ProbeFehler("Compose-Aufräumen fehlgeschlagen.")


def images_entfernen(tags):
    for tag in tags:
        result = subprocess.run(
            ["docker", "image", "rm", tag],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            check=False,
        )
        if result.returncode != 0:
            print(f"Hinweis: Eigenes Test-Image nicht entfernt ({tag}).", file=sys.stderr)


def keycloak_image_bauen(head_dir, suffix, tags):
    kc_image = f"archiv:kbdep-kc-{suffix}"
    if subprocess.run(["docker", "image", "inspect", kc_image], stdout=subprocess.DEVNULL,
                      stderr=subprocess.DEVNULL, check=False).returncode == 0:
        raise ProbeFehler("Ein zufällig gewählter Test-Image-Name ist bereits belegt.")
    ausfuehren(["docker", "build", "--tag", kc_image, "--file",
                str(head_dir / "deploy/infomaniak/keycloak/Dockerfile"), str(head_dir / "deploy")], timeout=3600)
    tags.append(kc_image)
    return kc_image


def main():
    start = time.monotonic()
    signal.signal(signal.SIGTERM, abbruch)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--head", default="HEAD", help="Zu prüfender Git-Ref (Standard: HEAD)")
    parser.add_argument("--base", default="origin/main", help="Vorversions-Ref (Standard: origin/main)")
    args = parser.parse_args()
    pruefe_voraussetzungen()
    suffix = secrets.token_hex(6)
    temp = Path(tempfile.mkdtemp(prefix=".archiv-deploy-probe-", dir=ROOT))
    temp.chmod(0o700)
    tags = []
    try:
        bereite_secrets(temp)
        head_ref = ausfuehren(
            ["git", "-C", str(ROOT), "rev-parse", "--verify", f"{args.head}^{{commit}}"], timeout=30
        )
        base_ref = ausfuehren(
            ["git", "-C", str(ROOT), "rev-parse", "--verify", f"{args.base}^{{commit}}"], timeout=30
        )
        images = image_bauen(base_ref, head_ref, temp, suffix, tags)
        head_dir = temp / ("vorversion" if base_ref == head_ref else "aktuell")
        kc_image = keycloak_image_bauen(head_dir, suffix, tags)
        base_compose = temp / "vorversion/deploy/infomaniak/compose.yml"
        head_compose = (temp / ("vorversion" if base_ref == head_ref else "aktuell")
                        / "deploy/infomaniak/compose.yml")
        projekt_pruefen(
            "leer",
            f"kbdep-leer-{suffix}",
            temp,
            images,
            head_compose,
            base_compose,
            kc_image=kc_image,
            kc_test=head_dir / "deploy/infomaniak/keycloak/test/zugang-keycloak-test.sh",
        )
        projekt_pruefen(
            "upgrade",
            f"kbdep-upgrade-{suffix}",
            temp,
            images,
            head_compose,
            base_compose,
            upgrade=True,
        )
        print("Deploy-Probe erfolgreich: leere und vorversionsmigrierte Datenbank.")
        return 0
    finally:
        with sigterm_ignorieren():
            images_entfernen(tags)
            shutil.rmtree(temp)
        print(f"Gesamtdauer der Deploy-Probe: {time.monotonic() - start:.1f} Sekunden.")


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except ProbeFehler as exc:
        print(f"Deploy-Probe fehlgeschlagen: {exc}", file=sys.stderr)
        raise SystemExit(1) from exc

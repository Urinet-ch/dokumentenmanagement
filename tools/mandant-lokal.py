#!/usr/bin/env python3
"""Startet lokale Mandantenkommandos mit argumentgetreuem Quarkus-Dev-Aufruf."""

import argparse
import os
import subprocess
from pathlib import Path


def quarkus_argument(wert: str) -> str:
    return "'" + wert.replace("\\", "\\\\").replace("'", "'\\''") + "'"


def jdk_java_options(argumente: list[str]) -> str:
    wert = "-Dquarkus.args=" + " ".join(quarkus_argument(argument) for argument in argumente)
    return '"' + wert.replace("\\", "\\\\").replace('"', '\\"') + '"'


def parser_erstellen() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Startet ein Mandantenkommando in der lokalen Quarkus-Dev-Instanz."
    )
    unterbefehle = parser.add_subparsers(dest="befehl", required=True)

    anlegen = unterbefehle.add_parser("anlegen")
    anlegen.add_argument("code")
    anlegen.add_argument("name")
    anlegen.add_argument("--datenbank-konfiguration", required=True, type=Path)

    einspielen = unterbefehle.add_parser("einspielen")
    einspielen.add_argument("code")
    einspielen.add_argument("name")
    einspielen.add_argument("export_datei", type=Path)
    einspielen.add_argument("--datenbank-konfiguration", required=True, type=Path)
    return parser


def main() -> int:
    aufruf = parser_erstellen().parse_args()
    if aufruf.befehl == "anlegen":
        argumente = ["mandant", "anlegen", aufruf.code, "--name", aufruf.name]
    else:
        argumente = [
            "mandant", "konfiguration", "einspielen", aufruf.code,
            str(aufruf.export_datei.expanduser().resolve()),
            "--wer", aufruf.name, "--grund", "Prompt-Vorbereitung",
        ]

    umgebung = os.environ.copy()
    umgebung.pop("JDK_JAVA_OPTIONS", None)
    umgebung["JDK_JAVA_OPTIONS"] = jdk_java_options(argumente)
    backend = Path(__file__).resolve().parent.parent / "backend"
    return subprocess.run(
        [
            "mvn", "quarkus:dev", "-Dquarkus.profile=lokal",
            f"-Dsmallrye.config.source.file.locations="
            f"{aufruf.datenbank_konfiguration.expanduser().resolve()}",
        ],
        cwd=backend,
        env=umgebung,
        check=False,
    ).returncode


if __name__ == "__main__":
    raise SystemExit(main())

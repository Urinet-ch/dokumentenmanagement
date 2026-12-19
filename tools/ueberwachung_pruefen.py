#!/usr/bin/env python3
"""Liest Zustand und Ressourcenlimits der Archiv-Dienste aus Docker."""

import re
import subprocess
import sys
from fractions import Fraction

DIENSTE = {
    "api": (1024, Fraction(1, 5)),
    "db": (256, Fraction(3, 10)),
    "kc": (640, Fraction(3, 5)),
    "sftp": (96, Fraction(1, 10)),
    "werkzeuge": (1024, Fraction(1, 2)),
}
FORMAT = ('{{index .Config.Labels "com.docker.compose.project"}} '
          '{{index .Config.Labels "com.docker.compose.service"}} '
          '{{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}} '
          '{{.State.OOMKilled}} {{.HostConfig.Memory}} {{.HostConfig.NanoCpus}} '
          '{{.HostConfig.CpuPeriod}} {{.HostConfig.CpuQuota}}')


class PruefFehler(ValueError):
    pass


def docker(*argumente: str) -> str:
    try:
        lauf = subprocess.run(["docker", *argumente], capture_output=True, text=True, timeout=30, check=False)
    except (OSError, subprocess.TimeoutExpired) as fehler:
        raise PruefFehler("Docker nicht erreichbar oder Zeitgrenze überschritten.") from fehler
    if lauf.returncode:
        raise PruefFehler("Docker-Abfrage fehlgeschlagen.")
    return lauf.stdout.strip()


def pruefen() -> bool:
    sauber = True
    for dienst, (mib, cpu) in DIENSTE.items():
        ids = docker("ps", "-aq", "--no-trunc", "--filter", "label=com.docker.compose.project=archiv",
                     "--filter", f"label=com.docker.compose.service={dienst}").splitlines()
        if len(ids) != 1 or not re.fullmatch(r"[a-f0-9]{64}", ids[0]):
            print(f"{dienst}: nicht genau ein Container gefunden.")
            sauber = False
            continue
        felder = docker("inspect", "--format", FORMAT, ids[0]).split()
        if len(felder) != 9 or felder[:2] != ["archiv", dienst]:
            raise PruefFehler(f"{dienst}: ungültige Docker-Antwort oder falsche Zuordnung.")
        _, _, status, health, oom, speicher, nano, periode, quota = felder
        if oom not in ("true", "false") or any(not re.fullmatch(r"-?\d+", x)
                                                 for x in (speicher, nano, periode, quota)):
            raise PruefFehler(f"{dienst}: ungültige Docker-Antwort.")
        speicher, nano, periode, quota = map(int, (speicher, nano, periode, quota))
        if nano > 0:
            cpu_ist = Fraction(nano, 1_000_000_000)
        elif quota > 0 and periode > 0:
            cpu_ist = Fraction(quota, periode)
        else:
            cpu_ist = Fraction(0)
        gesund = (status == "running" and health == "healthy" and oom == "false"
                   and speicher == mib * 1024 * 1024 and cpu_ist == cpu)
        print(f"{dienst}: {'OK' if gesund else 'ABWEICHUNG'} "
              f"(Status {status}, Health {health}, OOM {oom}; Limits {'OK' if speicher == mib * 1024 * 1024 and cpu_ist == cpu else 'abweichend'})")
        sauber &= gesund
    migrationen = docker("ps", "-q", "--no-trunc", "--filter", "label=com.docker.compose.project=archiv",
                         "--filter", "label=com.docker.compose.service=migration").splitlines()
    if any(not re.fullmatch(r"[a-f0-9]{64}", container_id) for container_id in migrationen):
        raise PruefFehler("migration: ungültige Docker-Antwort.")
    if migrationen:
        print("migration: ABWEICHUNG (aktiver Container während der Betriebsprüfung).")
        sauber = False
    return sauber


def main() -> int:
    if len(sys.argv) != 1:
        print("Prüfung erwartet keine Argumente.", file=sys.stderr)
        return 2
    try:
        return 0 if pruefen() else 1
    except PruefFehler as fehler:
        print(f"Prüfung unvollständig: {fehler}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""Erzeugt eine deterministische Surefire-Includes-Liste für einen von zwei Backend-Shards."""
import hashlib
import pathlib
import re
import sys

MUSTER = re.compile(r"^(Test.*|.*Test|.*Tests|.*TestCase)\.java$")


def klassen(quellen, shard):
    if shard not in (1, 2):
        raise ValueError("Shard muss 1 oder 2 sein")
    for datei in sorted(quellen.rglob("*.java")):
        if MUSTER.fullmatch(datei.name):
            relativ = datei.relative_to(quellen).as_posix()
            zuordnung = int.from_bytes(hashlib.sha256(relativ.encode("utf-8")).digest()[:8], "big") % 2 + 1
            if zuordnung == shard:
                yield f"**/{relativ}"


def main(argv):
    if len(argv) != 3 or argv[2] not in ("1", "2"):
        raise SystemExit("Aufruf: backend-test-shard.py <testquellen> <1|2>")
    quellen = pathlib.Path(argv[1])
    if not quellen.is_dir():
        raise SystemExit("Testquellen nicht gefunden")
    ergebnis = list(klassen(quellen, int(argv[2])))
    if not ergebnis:
        raise SystemExit("Shard enthält keine Testquellen")
    print("\n".join(ergebnis))


if __name__ == "__main__":
    main(sys.argv)

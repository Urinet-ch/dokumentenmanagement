#!/usr/bin/env python3
"""Prüft die Netzlisten des Deploys, ohne ihre Werte auszugeben."""

import ipaddress
import os
import sys


VARIABLEN = ("ARCHIV_SFTP_ALLOWED_CIDRS", "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE")


def gueltige_netzliste(wert: str) -> bool:
    if not wert:
        return False
    for teil in wert.split(","):
        adresse, trenner, prefix = teil.partition("/")
        if not adresse or not trenner or not prefix.isascii() or not prefix.isdecimal():
            return False
        try:
            netz = ipaddress.ip_network(teil, strict=True)
        except ValueError:
            return False
        if netz.prefixlen < (8 if netz.version == 4 else 32):
            return False
    return True


def main() -> int:
    fehler = False
    for name in VARIABLEN:
        if not gueltige_netzliste(os.environ.get(name, "")):
            print(f"::error::{name} fehlt oder enthält eine ungültige Netzliste; kein Deploy.", file=sys.stderr)
            fehler = True
    return int(fehler)


if __name__ == "__main__":
    sys.exit(main())

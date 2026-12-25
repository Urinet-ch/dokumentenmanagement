#!/usr/bin/env python3
"""Prüft die Netzlisten des Deploys, ohne ihre Werte auszugeben."""

import ipaddress
import os
import sys


VARIABLEN = ("ARCHIV_SFTP_ALLOWED_CIDRS", "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE")
# Spec 16, 7.2: Quellbereiche der Anmeldevariante «nur Tailnet»; nur mit --tailnet geprüft
TAILNET_VARIABLE = "ARCHIV_TAILNET_BEREICHE"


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


TAILNET_NETZ = ipaddress.ip_network("100.64.0.0/10")


def gueltige_tailnet_bereiche(wert: str) -> bool:
    """Wie gueltige_netzliste, zusätzlich nur Teilnetze des IPv4-Tailnet-Bereichs (gleiche Regel wie die
    Compose-Policy der VPS): Jeder andere Bereich würde den Anmelde-Host am Tailnet vorbei öffnen."""
    if not gueltige_netzliste(wert):
        return False
    netze = [ipaddress.ip_network(teil, strict=True) for teil in wert.split(",")]
    return all(netz.version == 4 and netz.subnet_of(TAILNET_NETZ) for netz in netze)


def main(argv: list[str]) -> int:
    if argv == ["--tailnet"]:
        if gueltige_tailnet_bereiche(os.environ.get(TAILNET_VARIABLE, "")):
            return 0
        print(f"::error::{TAILNET_VARIABLE} fehlt oder enthält eine ungültige Netzliste; kein Deploy.", file=sys.stderr)
        return 1
    if argv:
        print("Aufruf: pruefe_deploy_netze.py [--tailnet]", file=sys.stderr)
        return 2
    fehler = False
    for name in VARIABLEN:
        if not gueltige_netzliste(os.environ.get(name, "")):
            print(f"::error::{name} fehlt oder enthält eine ungültige Netzliste; kein Deploy.", file=sys.stderr)
            fehler = True
    return int(fehler)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

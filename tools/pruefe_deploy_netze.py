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


def gueltige_tailnet_bereiche(wert: str) -> bool:
    """Wie gueltige_netzliste, zusätzlich keine global gerouteten Bereiche: Der Tailnet-Weg nutzt nur private
    beziehungsweise geteilte Adressräume, ein öffentlicher Bereich würde den Anmelde-Host am Tailnet vorbei öffnen."""
    if not gueltige_netzliste(wert):
        return False
    return not any(ipaddress.ip_network(teil, strict=True).is_global for teil in wert.split(","))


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

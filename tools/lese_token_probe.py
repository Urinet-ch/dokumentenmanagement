#!/usr/bin/env python3
"""Vorbereitete Lese-Token-Probe für Spec 15, Aufgabe 51.3."""

from __future__ import annotations

import argparse
import concurrent.futures
import email.utils
import http.client
import secrets
import string
import sys
import threading
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

if __package__:
    from . import archiv_lesen
else:
    import archiv_lesen

MAX_SPITZE = 1000
MAX_PARALLEL = 8


def _basisadresse(konfiguration: dict) -> str:
    adresse = archiv_lesen.adresse_pruefen(konfiguration.get("url"))
    if urllib.parse.urlsplit(adresse).path:
        raise archiv_lesen.LeseFehler("Die Basisadresse darf keinen Pfad enthalten.")
    return adresse


def _ursprung(adresse: str) -> tuple[str, str, int]:
    teile = urllib.parse.urlsplit(adresse)
    return teile.scheme, teile.hostname, teile.port or (443 if teile.scheme == "https" else 80)


def _antwort(adresse: str, pfad: str, token, methode: str = "GET",
             merkmal: bool = False) -> tuple[int | None, str | None]:
    kopf = {"Authorization": "Bearer " + token.wert(), "Accept": "application/json",
            "User-Agent": "lese-token-probe/1"}
    if merkmal:
        kopf["X-Archiv-Zugangsweg"] = "tailnet"
    anfrage = urllib.request.Request(adresse + pfad, method=methode, headers=kopf)
    try:
        with archiv_lesen._oeffner().open(anfrage, timeout=archiv_lesen.ZEITLIMIT) as antwort:
            return antwort.status, None
    except urllib.error.HTTPError as fehler:
        try:
            return fehler.code, fehler.headers.get("Retry-After") if fehler.code == 429 else None
        finally:
            fehler.close()
    except (urllib.error.URLError, OSError, http.client.HTTPException, ValueError):
        return None, None


def _status(adresse: str, pfad: str, token, methode: str = "GET", merkmal: bool = False) -> int | None:
    return _antwort(adresse, pfad, token, methode, merkmal)[0]


def _retry_after(wert: str | None) -> str:
    if wert is None:
        return "nicht vorhanden"
    wert = wert.strip()
    if wert.isascii() and wert.isdecimal() and len(wert) <= 10:
        return wert
    try:
        datum = email.utils.parsedate_to_datetime(wert)
        if datum is not None and datum.utcoffset() is not None:
            return email.utils.format_datetime(datum)
    except (ValueError, TypeError, OverflowError):
        pass
    return "ungültig"


def _grenzprobe(adresse: str, token, spitze: int) -> bool:
    sperre = threading.Lock()
    angenommen = 0
    gefunden = False
    retry_after = None
    unerwartet = False

    def anfrage():
        nonlocal angenommen, gefunden, retry_after, unerwartet
        status, retry = _antwort(adresse, "/api/v1/dokumentarten", token)
        with sperre:
            if status == 200 and not gefunden:
                angenommen += 1
            elif status == 429 and not gefunden:
                gefunden = True
                retry_after = retry
            elif status not in (200, 429):
                unerwartet = True

    with concurrent.futures.ThreadPoolExecutor(max_workers=MAX_PARALLEL) as pool:
        laufend = set()
        gesendet = 0
        while True:
            with sperre:
                while not gefunden and len(laufend) < MAX_PARALLEL and gesendet < 5 * spitze:
                    laufend.add(pool.submit(anfrage))
                    gesendet += 1
            if not laufend:
                break
            fertig, laufend = concurrent.futures.wait(laufend, return_when=concurrent.futures.FIRST_COMPLETED)
            for auftrag in fertig:
                auftrag.result()

    hinweis = ("unerwartete Antwort" if unerwartet else
               "HTTP 429 erhalten" if gefunden else "kein HTTP 429")
    details = f"; angenommen bis HTTP 429: {angenommen}; Retry-After: {_retry_after(retry_after)}" if gefunden else ""
    ok = gefunden and not unerwartet
    print(f"{'OK' if ok else 'FEHLER'}: Anfragegrenze ({hinweis}{details})")
    return ok


def _melden(name: str, status: int | None, erwartet: tuple[int, ...]) -> bool:
    ok = status in erwartet
    ist = f"HTTP {status}" if status is not None else "nicht erreichbar"
    soll = " oder ".join(str(wert) for wert in erwartet)
    print(f"{'OK' if ok else 'FEHLER'}: {name} ({ist}; erwartet {soll})")
    return ok


def _spitze(wert: str) -> int:
    try:
        zahl = int(wert)
    except ValueError:
        raise argparse.ArgumentTypeError("Die Spitze muss eine ganze Zahl sein.") from None
    if not 1 <= zahl <= MAX_SPITZE:
        raise argparse.ArgumentTypeError(f"Die Spitze muss zwischen 1 und {MAX_SPITZE} liegen.")
    return zahl


def _ungueltiges_token(token):
    while True:
        kennung = "".join(secrets.choice(string.ascii_lowercase + string.digits) for _ in range(12))
        wert = f"ua_{kennung}_{secrets.token_urlsafe(32)}"
        if wert != token.wert():
            return archiv_lesen._Geheimnis(wert)


def parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description="Vorbereitete Lese-Token-Probe mit synthetischen Daten.")
    p.add_argument("--konfiguration", type=Path, default=archiv_lesen.STANDARD_KONFIGURATION,
                   help="Konfiguration für den Tailnet-Weg")
    p.add_argument("--oeffentlich-konfiguration", type=Path, required=True,
                   help="Konfiguration für den öffentlichen Weg")
    p.add_argument("--dokument-id", required=True, help="UUID eines vorhandenen synthetischen Dokuments")
    p.add_argument("--spitze", type=_spitze, help="Anfragespitze; aktiviert die begrenzte 429-Probe")
    p.add_argument("--oeffentlich-mit-echtem-token", action="store_true",
                   help="Echtes Token für die öffentliche Probe mit Merkmal verwenden")
    return p


def main(argv: list[str] | None = None) -> int:
    args = parser().parse_args(argv)
    try:
        try:
            dokument_id = str(uuid.UUID(args.dokument_id))
        except ValueError:
            raise archiv_lesen.LeseFehler("Die Dokument-ID muss eine UUID sein.") from None
        intern = archiv_lesen.konfiguration_lesen(args.konfiguration)
        extern = archiv_lesen.konfiguration_lesen(args.oeffentlich_konfiguration)
        tailnet = _basisadresse(intern)
        oeffentlich = _basisadresse(extern)
        if _ursprung(tailnet) == _ursprung(oeffentlich):
            raise archiv_lesen.LeseFehler("Die Zugangswege müssen unterschiedliche Ursprünge verwenden.")
        token_datei = Path(intern["token_datei"]).expanduser() if intern.get("token_datei") else None
        token = archiv_lesen.token_lesen(intern.get("dienst") or archiv_lesen.STANDARD_DIENST,
                                        intern.get("konto"), token_datei)
    except archiv_lesen.LeseFehler:
        print("FEHLER: Konfiguration, Dokument-ID oder Token prüfen.", file=sys.stderr)
        return 1

    ungueltig = _ungueltiges_token(token)
    if args.oeffentlich_mit_echtem_token:
        print("WARNUNG: Die öffentliche Probe mit Merkmal verwendet das echte Token.")
    oeffentliches_token = token if args.oeffentlich_mit_echtem_token else ungueltig
    proben = (
        ("Dokumentarten", tailnet, "/api/v1/dokumentarten", token, "GET", False, (200,)),
        ("Suche", tailnet, "/api/v1/dokumente", token, "GET", False, (200,)),
        ("Metadaten", tailnet, f"/api/v1/dokumente/{dokument_id}", token, "GET", False, (200,)),
        ("Öffentlicher Weg", oeffentlich, "/api/v1/dokumentarten", oeffentliches_token, "GET", True, (401,)),
        ("Öffentlicher Weg ohne Merkmal", oeffentlich, "/api/v1/dokumentarten", ungueltig, "GET", False, (401,)),
        ("Chat", tailnet, "/api/v1/chat/gespraeche", token, "GET", False, (403,)),
        ("Wissen", tailnet, "/api/v1/wissensseiten", token, "GET", False, (403,)),
        ("POST", tailnet, "/api/v1/dokumentarten", token, "POST", False, (403, 405)),
        ("PUT", tailnet, "/api/v1/dokumentarten", token, "PUT", False, (403, 405)),
        ("DELETE", tailnet, "/api/v1/dokumentarten", token, "DELETE", False, (403, 405)),
        ("Pfad ausserhalb der API", tailnet, "/lese-token-probe", token, "GET", False, (404,)),
    )
    ergebnisse = []
    try:
        for name, adresse, pfad, probe_token, methode, merkmal, erwartet in proben:
            ergebnisse.append(_melden(name, _status(adresse, pfad, probe_token, methode, merkmal), erwartet))
        if args.spitze is not None:
            if not all(ergebnisse):
                print("FEHLER: Grenzprobe wegen vorheriger Fehler nicht ausgeführt.")
                ergebnisse.append(False)
            else:
                ergebnisse.append(_grenzprobe(tailnet, token, args.spitze))
        else:
            print("NICHT AUSGEFÜHRT: Anfragegrenze (optional).")
    except KeyboardInterrupt:
        print("FEHLER: Probe abgebrochen.", file=sys.stderr)
        return 130
    return 0 if all(ergebnisse) else 1


if __name__ == "__main__":
    sys.exit(main())

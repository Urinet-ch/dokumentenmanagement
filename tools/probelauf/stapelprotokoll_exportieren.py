"""Exportiert ein Stapelprotokoll in den lokalen synthetischen Probelauf-Ordner."""

from __future__ import annotations

import argparse
import json
import os
import stat
import sys
import urllib.error
import urllib.request
from pathlib import Path
from urllib.parse import urlsplit
from uuid import UUID

REPO = Path(__file__).resolve().parents[2]
AUSGABEORDNER = Path.home() / "urinet-archiv-probelauf"
TOKEN_DATEI = Path.home() / ".config" / "urinet-archiv" / "token"
MARKER = ".urinet-probelauf"
MAX_ANTWORT_BYTES = 10 * 1024 * 1024
LOKALE_HOSTS = {"localhost", "127.0.0.1", "::1"}


class _KeineWeiterleitung(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *argumente, **benannt):
        return None


_OEFFNER = urllib.request.build_opener(_KeineWeiterleitung)


def _basis_url_pruefen(basis_url: str) -> str:
    if not basis_url or basis_url != basis_url.strip():
        raise ValueError("Die Basis-URL ist ungültig.")
    try:
        teile = urlsplit(basis_url)
        hostname = teile.hostname
        teile.port
    except ValueError:
        raise ValueError("Die Basis-URL ist ungültig.") from None
    if (
        not hostname
        or teile.username is not None
        or teile.password is not None
        or teile.query
        or teile.fragment
        or not (
            teile.scheme == "https"
            or teile.scheme == "http" and hostname in LOKALE_HOSTS
        )
    ):
        raise ValueError("Die Basis-URL muss HTTPS verwenden (HTTP ist nur für localhost erlaubt).")
    return basis_url.rstrip("/")


def _stapel_id_pruefen(stapel_id: str) -> str:
    try:
        return str(UUID(stapel_id))
    except (ValueError, AttributeError):
        raise ValueError("Die Stapel-ID muss eine UUID sein.") from None


def _token_lesen() -> str:
    if not TOKEN_DATEI.is_file():
        raise ValueError("Die Token-Datei fehlt. Bitte das API-Token dort ablegen (Rechte 600).")
    if stat.S_IMODE(TOKEN_DATEI.stat().st_mode) & 0o077:
        raise ValueError("Die Token-Datei ist für andere lesbar. Bitte mit «chmod 600» schützen.")
    token = TOKEN_DATEI.read_text(encoding="utf-8").strip()
    if not token:
        raise ValueError("Die Token-Datei ist leer.")
    return token


def _ziel_pruefen() -> Path:
    zielordner = AUSGABEORDNER.expanduser().resolve()
    golden_wurzel = Path(
        os.environ.get("ARCHIV_GOLDEN_DIR", "~/urinet-archiv-golden")
    ).expanduser().resolve()
    if (
        zielordner == REPO
        or zielordner.is_relative_to(REPO)
        or zielordner.is_relative_to(golden_wurzel)
        or golden_wurzel.is_relative_to(zielordner)
    ):
        raise ValueError("Der Ausgabeordner muss ausserhalb des Repositorys und der Golden-Wurzel liegen.")
    if not zielordner.is_dir() or not (zielordner / MARKER).is_file():
        raise ValueError("Der Ausgabeordner fehlt oder stammt nicht vom Probelauf-Generator.")
    ziel = zielordner / "stapelprotokoll.json"
    if ziel.exists():
        raise ValueError("stapelprotokoll.json existiert bereits; zuerst die vorhandene Datei prüfen.")
    return ziel


def _protokoll_abrufen(url: str, token: str) -> bytes:
    anfrage = urllib.request.Request(
        url,
        headers={"Authorization": f"Bearer {token}", "Accept": "application/json"},
    )
    try:
        with _OEFFNER.open(anfrage, timeout=120) as antwort:
            inhalt = antwort.read(MAX_ANTWORT_BYTES + 1)
            status = antwort.status
    except urllib.error.HTTPError as fehler:
        if 300 <= fehler.code < 400:
            raise ValueError("Das Archiv antwortet mit einer Weiterleitung; diese wird nicht verfolgt.") from None
        raise ValueError(f"Das Archiv antwortet mit HTTP-Status {fehler.code}.") from None
    except (urllib.error.URLError, OSError, TimeoutError):
        raise ValueError("Das Stapelprotokoll konnte nicht abgerufen werden; Verbindung bitte prüfen.") from None
    if status != 200:
        raise ValueError(f"Das Archiv antwortet mit HTTP-Status {status}.")
    if len(inhalt) > MAX_ANTWORT_BYTES:
        raise ValueError("Das Stapelprotokoll überschreitet die erlaubte Antwortgrösse.")
    try:
        protokoll = json.loads(inhalt)
    except (UnicodeDecodeError, json.JSONDecodeError):
        raise ValueError("Das Archiv hat kein gültiges JSON-Stapelprotokoll geliefert.") from None
    if not isinstance(protokoll, dict):
        raise ValueError("Das Archiv hat kein gültiges JSON-Stapelprotokoll geliefert.")
    return inhalt


def exportieren(basis_url: str, stapel_id: str) -> Path:
    basis = _basis_url_pruefen(basis_url)
    identitaet = _stapel_id_pruefen(stapel_id)
    ziel = _ziel_pruefen()
    token = _token_lesen()
    inhalt = _protokoll_abrufen(f"{basis}/api/v1/stapel/{identitaet}", token)
    with ziel.open("xb") as datei:
        datei.write(inhalt)
    return ziel


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--basis-url", required=True, help="Basis-URL des Archivs")
    parser.add_argument("--stapel-id", required=True, help="UUID des zu exportierenden Stapels")
    argumente = parser.parse_args(argv)
    try:
        ziel = exportieren(argumente.basis_url, argumente.stapel_id)
    except (OSError, ValueError) as fehler:
        print(f"Export abgebrochen: {fehler}", file=sys.stderr)
        return 2
    print(f"Stapelprotokoll gespeichert: {ziel}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

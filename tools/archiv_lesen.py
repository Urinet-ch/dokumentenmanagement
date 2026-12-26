#!/usr/bin/env python3
"""Abfrage-Skript für den Lesezugriff per API-Token (Spec 15, Requirement 9 und 3.7).

Befehle:
    python3 tools/archiv_lesen.py suchen "<begriff>" [--hybrid] [--seite N ab 1] [--groesse N] [Filter] [--json]
    python3 tools/archiv_lesen.py partner "<begriff>" [--json]
    python3 tools/archiv_lesen.py zeigen <id>
    python3 tools/archiv_lesen.py holen <id> [--variante pdfa|original] --ziel <datei oder ordner> [--ueberschreiben]

Token (tech.md, Regel 7, Nachtrag Spec 15): Standard ist der macOS-Schlüsselbund, Eintrag vom Typ «generisches
Passwort» mit dem Dienstnamen `urinet-archiv-lesen` (anpassbar mit --dienst) und dem Mandanten als Konto (--konto,
Pflicht; das Skript meldet den verwendeten Mandanten auf stderr). Gelesen wird mit
`security find-generic-password -s <dienst> -a <konto> -w` als Unterprozess; der Wert steht damit weder in der
Prozessliste noch in einer Umgebungsvariable. Rückfall: Datei mit Rechten 600 (--token-datei,
sonst ~/.config/urinet-archiv/lesen-token, falls vorhanden). Ein Token als Argument oder Umgebungsvariable gibt es
nicht. Das Token steht nur im Header «Authorization» der Anfrage und nie in Ausgabe, Fehlermeldung oder Datei.

Adresse: --url oder `url` in der Konfigurationsdatei (~/.config/urinet-archiv/lesen.json, anpassbar mit
--konfiguration; weitere erlaubte Schlüssel `dienst`, `konto`, `token_datei`, sonst Abbruch). Nur `https://` mit
TLS-Prüfung; `http://` nur für localhost, 127.0.0.1 und ::1. Weiterleitungen werden nie verfolgt, Proxys aus der
Umgebung nicht verwendet.

Anleitung zur Ablage: tools/README.md, Abschnitt «Lesezugriff vom Mac». Nur Python-Standardbibliothek.
"""

from __future__ import annotations

import argparse
import http.client
import json
import os
import re
import ssl
import stat
import subprocess
import sys
import tempfile
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

STANDARD_DIENST = "urinet-archiv-lesen"
STANDARD_KONFIGURATION = Path.home() / ".config" / "urinet-archiv" / "lesen.json"
STANDARD_TOKEN_DATEI = Path.home() / ".config" / "urinet-archiv" / "lesen-token"
LOKALE_HOSTS = ("localhost", "127.0.0.1", "::1")
REPO = Path(__file__).resolve().parents[1]
ZEITLIMIT = 60
BLOCK = 64 * 1024
GESCHUETZT = "[geschützt]"
# ANSI-Folgen, Steuerzeichen (ohne \t und \n) und Unicode-Richtungszeichen (Trojan Source)
STEUERZEICHEN = re.compile(r"\x1b\[[0-?]*[ -/]*[@-~]"
                           r"|[\x00-\x08\x0b-\x1f\x7f-\x9f\u200e\u200f\u202a-\u202e\u2066-\u2069]")
FELDZEICHEN = re.compile(r"[\t\n\r]+")
KONFIGURATION_SCHLUESSEL = frozenset({"url", "dienst", "konto", "token_datei"})
EXIT_FEHLER = 1
EXIT_ZU_VIELE = 75


class LeseFehler(Exception):
    """Fehler mit einer Meldung, die das Token nie enthält."""

    def __init__(self, meldung: str, exit_code: int = EXIT_FEHLER):
        super().__init__(meldung)
        self.exit_code = exit_code


class _Geheimnis:
    """Hält das Token im Speicher; repr und str verraten den Wert nicht."""

    def __init__(self, wert: str):
        self._wert = wert

    def wert(self) -> str:
        return self._wert

    def __repr__(self) -> str:
        return GESCHUETZT

    __str__ = __repr__


def _token_pruefen(roh: bytes, quelle: str) -> _Geheimnis:
    if roh.endswith(b"\r\n"):
        roh = roh[:-2]
    elif roh.endswith(b"\n"):
        roh = roh[:-1]
    if not roh or any(byte < 0x21 or byte > 0x7E for byte in roh):
        raise LeseFehler(f"Das Token aus {quelle} muss genau eine Zeile druckbares ASCII ohne Leerzeichen sein.")
    return _Geheimnis(roh.decode("ascii"))


def token_aus_schluesselbund(dienst: str, konto: str) -> _Geheimnis | None:
    """Liest das Token mit `security`; None, wenn kein Eintrag oder kein Schlüsselbund vorhanden ist.

    Das Konto (Mandant) ist Pflicht: ohne `-a` lieferte `security` den ersten Eintrag des Dienstes, womöglich das
    Token eines anderen Mandanten.
    """
    befehl = ["security", "find-generic-password", "-s", dienst, "-a", konto, "-w"]
    try:
        ergebnis = subprocess.run(befehl, capture_output=True, timeout=30, check=False)
    except (FileNotFoundError, PermissionError, subprocess.TimeoutExpired):
        return None
    if ergebnis.returncode != 0:
        return None
    return _token_pruefen(ergebnis.stdout, "dem Schlüsselbund")


def token_aus_datei(pfad: Path) -> _Geheimnis:
    # Öffnen ohne Symlink und Prüfen auf demselben Deskriptor: kein Wechsel der Datei zwischen Prüfung und Lesen.
    try:
        deskriptor = os.open(pfad, os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0) | getattr(os, "O_NONBLOCK", 0))
    except FileNotFoundError:
        raise LeseFehler(f"Keine Token-Datei unter {pfad}.") from None
    except OSError:
        raise LeseFehler(f"Die Token-Datei {pfad} kann nicht geöffnet werden (kein Symlink erlaubt).") from None
    with os.fdopen(deskriptor, "rb") as datei:
        info = os.fstat(datei.fileno())
        if not stat.S_ISREG(info.st_mode):
            raise LeseFehler(f"{pfad} ist keine gewöhnliche Datei.")
        if stat.S_IMODE(info.st_mode) & 0o077:
            raise LeseFehler(f"Die Token-Datei {pfad} ist für andere lesbar. "
                             f"Bitte mit «chmod 600 {pfad}» schützen.")
        if hasattr(os, "getuid") and info.st_uid != os.getuid():
            raise LeseFehler(f"Die Token-Datei {pfad} gehört einem anderen Benutzer.")
        try:
            roh = datei.read(4096)
        except OSError:
            raise LeseFehler("Die Token-Datei kann nicht gelesen werden.") from None
    return _token_pruefen(roh, "der Token-Datei")


def token_lesen(dienst: str, konto: str | None, token_datei: Path | None,
                rueckfall: Path | None = None) -> _Geheimnis:
    if not konto:
        raise LeseFehler("Kein Mandant: bitte --konto <mandant> angeben oder «konto» in der Konfigurationsdatei "
                         "eintragen (Konto des Eintrags im Schlüsselbund).")
    if token_datei is not None:
        return token_aus_datei(token_datei)
    token = token_aus_schluesselbund(dienst, konto)
    if token is not None:
        return token
    rueckfall = rueckfall or STANDARD_TOKEN_DATEI
    if rueckfall.exists():
        return token_aus_datei(rueckfall)
    raise LeseFehler(f"Kein Token im Schlüsselbund (Dienst «{dienst}», Konto «{_sauber(konto)}») und keine "
                     "Token-Datei. Ablage siehe tools/README.md, «Lesezugriff vom Mac».")


def adresse_pruefen(url: str | None) -> str:
    if not url:
        raise LeseFehler("Keine Adresse: bitte --url angeben oder «url» in der Konfigurationsdatei eintragen.")
    adresse = url.rstrip("/")
    try:
        teile = urllib.parse.urlsplit(adresse)
        teile.port
    except ValueError:
        raise LeseFehler(f"Die Adresse {_sauber(adresse)} ist ungültig (Port oder Schreibweise).") from None
    erlaubt = teile.scheme == "https" or teile.scheme == "http" and teile.hostname in LOKALE_HOSTS
    if (not teile.hostname or not erlaubt or "@" in teile.netloc or teile.query or teile.fragment
            or STEUERZEICHEN.search(adresse) or any(z.isspace() for z in adresse)):
        raise LeseFehler(f"Die Adresse {_sauber(adresse)} ist nicht erlaubt. Bitte https:// ohne Anmeldedaten "
                         "verwenden (http:// nur für localhost).")
    return adresse


class _KeineWeiterleitung(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *argumente, **benannt):
        return None


def _oeffner() -> urllib.request.OpenerDirector:
    kontext = ssl.create_default_context()
    return urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPSHandler(context=kontext),
                                       _KeineWeiterleitung)


def _sauber(text: str, token: _Geheimnis | None = None) -> str:
    if token is not None:
        text = text.replace(token.wert(), GESCHUETZT)
    text = re.sub(r"(?i)\b(authorization|bearer)\s*[:=]?\s*\S+", "[geschützter Header]", text)
    return STEUERZEICHEN.sub("", text)


def _problem(fehler: urllib.error.HTTPError) -> dict:
    try:
        daten = json.loads(fehler.read(64 * 1024) or b"{}")
    except (ValueError, OSError):
        return {}
    return daten if isinstance(daten, dict) else {}


def _http_fehler(fehler: urllib.error.HTTPError, token: _Geheimnis) -> LeseFehler:
    status = fehler.code
    if 300 <= status < 400:
        return LeseFehler(f"Das Archiv antwortet mit einer Weiterleitung (HTTP {status}); ihr wird nicht gefolgt, "
                          "damit das Token an keine andere Adresse geht. Bitte die Adresse prüfen.")
    problem = _problem(fehler)
    code = problem.get("fehlercode")
    detail = problem.get("detail") or problem.get("title") or ""
    zusatz = f" ({code})" if isinstance(code, str) else ""
    if status == 429:
        warten = (fehler.headers.get("Retry-After") or "").strip()
        hinweis = f" Erneut versuchen in {warten} Sekunden." if warten.isdigit() else " Später erneut versuchen."
        return LeseFehler(f"Zu viele Anfragen (HTTP 429{zusatz}).{hinweis}", EXIT_ZU_VIELE)
    texte = {
        401: "Das Token ist ungültig, abgelaufen oder widerrufen, oder dieser Zugangsweg nimmt kein Lese-Token an",
        403: "Das Token darf diese Anfrage nicht stellen",
        404: "Nicht gefunden",
    }
    text = texte.get(status, "Das Archiv lehnt die Anfrage ab")
    if detail and status not in texte:
        text = f"{text}: {detail}"
    return LeseFehler(_sauber(f"{text} (HTTP {status}{zusatz}).", token))


def _anfrage(adresse: str, pfad: str, token: _Geheimnis, parameter: list[tuple[str, str]] | None = None,
             accept: str = "application/json"):
    url = adresse + pfad + ("?" + urllib.parse.urlencode(parameter) if parameter else "")
    anfrage = urllib.request.Request(url, method="GET", headers={
        "Authorization": "Bearer " + token.wert(), "Accept": accept, "User-Agent": "archiv-lesen/1"})
    try:
        return _oeffner().open(anfrage, timeout=ZEITLIMIT)
    except urllib.error.HTTPError as fehler:
        raise _http_fehler(fehler, token) from None
    except (urllib.error.URLError, OSError, http.client.HTTPException, ValueError) as fehler:
        grund = getattr(fehler, "reason", None) or type(fehler).__name__
        raise LeseFehler(_sauber(f"Das Archiv ist nicht erreichbar: {grund}", token)) from None


def _json_lesen(antwort, token: _Geheimnis):
    with antwort:
        if antwort.status != 200:
            raise LeseFehler(f"Unerwartete Antwort (HTTP {antwort.status}).")
        try:
            return json.loads(antwort.read())
        except ValueError:
            raise LeseFehler("Das Archiv hat kein gültiges JSON geliefert.") from None


def _uuid(wert: str) -> str:
    try:
        return str(uuid.UUID(wert))
    except ValueError:
        raise LeseFehler(f"«{_sauber(wert)}» ist keine Dokument-ID (UUID).") from None


def suchen(adresse: str, token: _Geheimnis, argumente) -> dict:
    parameter: list[tuple[str, str]] = []
    if argumente.begriff:
        parameter.append(("q", argumente.begriff))
    if argumente.hybrid:
        if not argumente.begriff:
            raise LeseFehler("Die hybride Suche braucht einen Suchbegriff.")
        if argumente.seite is not None or argumente.groesse is not None:
            raise LeseFehler("Die hybride Suche liefert höchstens 30 Treffer ohne Blättern; --seite und --groesse "
                             "sind dort nicht erlaubt.")
        parameter.append(("modus", "hybrid"))
    # Die Kommandozeile zählt Seiten ab 1, die API ab 0.
    seite = argumente.seite - 1 if argumente.seite is not None else None
    for name, wert in (("seite", seite), ("groesse", argumente.groesse), ("art", argumente.art),
                       ("status", argumente.status), ("datumVon", argumente.von), ("datumBis", argumente.bis),
                       ("geschaeftsjahr", argumente.geschaeftsjahr)):
        if wert is not None:
            parameter.append((name, str(wert)))
    return _json_lesen(_anfrage(adresse, "/api/v1/dokumente", token, parameter), token)


def treffer_text(ergebnis: dict) -> str:
    treffer = ergebnis.get("treffer") or []
    gesamt = ergebnis.get("gesamt", len(treffer))
    seite = ergebnis.get("seite", 0)
    seite = seite + 1 if isinstance(seite, int) else 1
    zeilen = [f"{gesamt} Treffer"
              + (" (hybrid)" if ergebnis.get("modus") == "hybrid" else f", Seite {seite}")
              + (", nur Volltext (Rückfall)" if ergebnis.get("degradiert") else "")]
    if not treffer and isinstance(gesamt, int) and gesamt > 0:
        zeilen.append("  keine Treffer auf dieser Seite")
    for t in treffer:
        status = t.get("status") or ""
        marke = " [ungeprüft]" if status == "EINGANGSKORB" else ""
        felder = [t.get("id") or "", t.get("datum") or "-", t.get("art") or "-", (t.get("titel") or "") + marke]
        zeilen.append("  ".join(FELDZEICHEN.sub(" ", STEUERZEICHEN.sub("", str(f))) for f in felder))
    return "\n".join(zeilen)


def zeigen(adresse: str, token: _Geheimnis, dokument_id: str) -> dict:
    return _json_lesen(_anfrage(adresse, f"/api/v1/dokumente/{_uuid(dokument_id)}", token), token)


def partner(adresse: str, token: _Geheimnis, begriff: str) -> list[dict]:
    """Liest nur die feldbeschränkte Kontaktantwort des Lese-Endpunkts."""
    ergebnis = _json_lesen(_anfrage(adresse, "/api/v1/kontakte/treffer", token, [("suche", begriff)]), token)
    if not isinstance(ergebnis, list) or any(not isinstance(treffer, dict) for treffer in ergebnis):
        raise LeseFehler("Das Archiv hat eine unerwartete Antwort für die Partnersuche geliefert.")
    return ergebnis


def partner_text(treffer: list[dict]) -> str:
    zeilen = [f"{len(treffer)} Partner"]
    for kontakt in treffer:
        felder = (kontakt.get("id") or "", kontakt.get("name") or "", kontakt.get("vorname") or "",
                  kontakt.get("uid") or "", kontakt.get("ort") or "", kontakt.get("kategorie") or "")
        zeilen.append("  ".join(FELDZEICHEN.sub(" ", STEUERZEICHEN.sub("", str(feld))) for feld in felder))
    return "\n".join(zeilen)


def _dateiname(kopf: str | None, ersatz: str) -> str:
    name = ""
    if kopf:
        treffer = re.search(r"filename\*\s*=\s*UTF-8''([^;]+)", kopf, re.I)
        if treffer:
            name = urllib.parse.unquote(treffer.group(1))
        else:
            treffer = re.search(r'filename\s*=\s*"?([^";]+)"?', kopf, re.I)
            name = treffer.group(1) if treffer else ""
    name = re.sub(r"[^\w.\- ]", "_", Path(name.replace("\\", "/")).name).strip(" .")
    return name or ersatz


def _im_repository(ziel: Path) -> bool:
    if not (REPO / ".git").exists():
        return False
    try:
        ziel.resolve().relative_to(REPO.resolve())
        return True
    except ValueError:
        return False


def holen(adresse: str, token: _Geheimnis, dokument_id: str, variante: str, ziel: Path,
          ueberschreiben: bool) -> Path:
    dokument_id = _uuid(dokument_id)
    if ziel.is_dir() and _im_repository(ziel) or not ziel.is_dir() and _im_repository(ziel.parent):
        raise LeseFehler("Das Ziel liegt im Repository; Dokumente gehören nicht ins Repository.")
    antwort = _anfrage(adresse, f"/api/v1/dokumente/{dokument_id}/datei", token,
                       [("variante", variante), ("ansicht", "download")], accept="application/octet-stream")
    with antwort:
        if antwort.status != 200:
            raise LeseFehler(f"Unerwartete Antwort (HTTP {antwort.status}).")
        if (antwort.headers.get("Content-Type") or "").startswith("application/json"):
            raise LeseFehler("Das Archiv liefert eine Adresse statt der Datei; das Skript erwartet einen Stream.")
        if ziel.is_dir():
            endung = ".pdf" if variante == "pdfa" else ""
            ziel = ziel / _dateiname(antwort.headers.get("Content-Disposition"), dokument_id + endung)
        if ziel.exists() and not ueberschreiben:
            raise LeseFehler(f"{ziel} besteht schon; mit --ueberschreiben ersetzen.")
        ziel.parent.mkdir(parents=True, exist_ok=True)
        deskriptor, temporaer = tempfile.mkstemp(prefix=".archiv-lesen-", dir=ziel.parent)
        try:
            erwartet = antwort.headers.get("Content-Length")
            geschrieben = 0
            with os.fdopen(deskriptor, "wb") as datei:
                while block := antwort.read(BLOCK):
                    datei.write(block)
                    geschrieben += len(block)
                datei.flush()
                os.fsync(datei.fileno())
            if erwartet and erwartet.isdigit() and int(erwartet) != geschrieben:
                raise LeseFehler("Die Übertragung ist unvollständig; die Datei wurde verworfen.")
            if ueberschreiben:
                os.replace(temporaer, ziel)
            else:
                try:
                    os.link(temporaer, ziel)
                except FileExistsError:
                    raise LeseFehler(f"{ziel} besteht schon; mit --ueberschreiben ersetzen.") from None
                os.unlink(temporaer)
        except BaseException:
            if os.path.exists(temporaer):
                os.unlink(temporaer)
            raise
    return ziel


def konfiguration_lesen(pfad: Path) -> dict:
    if not pfad.is_file():
        return {}
    try:
        daten = json.loads(pfad.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        raise LeseFehler(f"Die Konfigurationsdatei {pfad} ist kein gültiges JSON.") from None
    if not isinstance(daten, dict):
        raise LeseFehler(f"Die Konfigurationsdatei {pfad} muss ein JSON-Objekt enthalten.")
    fremd = set(daten) - KONFIGURATION_SCHLUESSEL
    if fremd:
        # Weder Werte noch Namen nennen: auch ein Schlüsselname könnte ein versehentlich eingefügtes Token sein.
        raise LeseFehler(f"Die Konfigurationsdatei {pfad} enthält {len(fremd)} unbekannte Schlüssel; erlaubt sind "
                         + ", ".join(sorted(KONFIGURATION_SCHLUESSEL)) + ". Ein Token gehört nie in diese Datei.")
    if any(not isinstance(wert, str) for wert in daten.values()):
        raise LeseFehler(f"Die Konfigurationsdatei {pfad} darf nur Zeichenketten enthalten.")
    return daten


def _seite(wert: str) -> int:
    try:
        seite = int(wert)
    except ValueError:
        seite = 0
    if seite < 1:
        raise argparse.ArgumentTypeError("die Seite zählt ab 1")
    return seite


def parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(prog="archiv_lesen.py", description="Lesezugriff auf das Archiv per Lese-Token.")
    p.add_argument("--url", help="Basis-Adresse des Archivs (https://…)")
    p.add_argument("--konfiguration", type=Path, default=STANDARD_KONFIGURATION, help="JSON-Konfigurationsdatei")
    p.add_argument("--dienst", help=f"Dienstname im Schlüsselbund (Standard {STANDARD_DIENST})")
    p.add_argument("--konto", help="Konto im Schlüsselbund = Mandant (Pflicht, auch über die Konfiguration)")
    p.add_argument("--token-datei", type=Path, help="Rückfall: Datei mit Rechten 600 statt Schlüsselbund")
    befehle = p.add_subparsers(dest="befehl", required=True)
    s = befehle.add_parser("suchen", help="Volltext- oder hybride Suche")
    s.add_argument("begriff", nargs="?")
    s.add_argument("--hybrid", action="store_true", help="hybride Suche (Embedding und Reranker)")
    s.add_argument("--seite", type=_seite, help="Seite ab 1 (Standard 1)")
    s.add_argument("--groesse", type=int)
    s.add_argument("--art")
    s.add_argument("--status")
    s.add_argument("--von", help="Belegdatum ab (JJJJ-MM-TT)")
    s.add_argument("--bis", help="Belegdatum bis (JJJJ-MM-TT)")
    s.add_argument("--geschaeftsjahr", type=int)
    s.add_argument("--json", action="store_true", help="Antwort als JSON ausgeben")
    partner_parser = befehle.add_parser("partner", help="Kontakte mit feldbeschränkter Leseantwort suchen")
    partner_parser.add_argument("begriff", help="Suchbegriff, 1–200 Zeichen")
    partner_parser.add_argument("--json", action="store_true", help="Antwort als JSON ausgeben")
    z = befehle.add_parser("zeigen", help="Metadaten eines Dokuments")
    z.add_argument("id")
    h = befehle.add_parser("holen", help="Datei eines Dokuments herunterladen")
    h.add_argument("id")
    h.add_argument("--variante", choices=("pdfa", "original"), default="pdfa")
    h.add_argument("--ziel", type=Path, required=True, help="Zieldatei oder Zielordner (nicht im Repository)")
    h.add_argument("--ueberschreiben", action="store_true", help="bestehende Zieldatei ersetzen")
    return p


def main(argv: list[str] | None = None) -> int:
    argumente = parser().parse_args(argv)
    try:
        konfiguration = konfiguration_lesen(argumente.konfiguration)
        adresse = adresse_pruefen(argumente.url or konfiguration.get("url"))
        datei = argumente.token_datei or (Path(konfiguration["token_datei"]).expanduser()
                                          if konfiguration.get("token_datei") else None)
        konto = argumente.konto or konfiguration.get("konto")
        token = token_lesen(argumente.dienst or konfiguration.get("dienst") or STANDARD_DIENST, konto, datei)
        print(f"archiv_lesen: Mandant «{_sauber(konto)}»", file=sys.stderr)
        if argumente.befehl == "suchen":
            ergebnis = suchen(adresse, token, argumente)
            text = json.dumps(ergebnis, ensure_ascii=False, indent=2) if argumente.json else treffer_text(ergebnis)
        elif argumente.befehl == "partner":
            treffer = partner(adresse, token, argumente.begriff)
            text = json.dumps(treffer, ensure_ascii=False, indent=2) if argumente.json else partner_text(treffer)
        elif argumente.befehl == "zeigen":
            text = json.dumps(zeigen(adresse, token, argumente.id), ensure_ascii=False, indent=2)
        else:
            pfad = holen(adresse, token, argumente.id, argumente.variante, argumente.ziel.expanduser(),
                         argumente.ueberschreiben)
            text = f"Gespeichert: {pfad}"
        print(STEUERZEICHEN.sub("", text.replace(token.wert(), GESCHUETZT)))
        return 0
    except LeseFehler as fehler:
        print(f"archiv_lesen: {fehler}", file=sys.stderr)
        return fehler.exit_code
    except KeyboardInterrupt:
        print("archiv_lesen: abgebrochen.", file=sys.stderr)
        return 130


if __name__ == "__main__":
    sys.exit(main())
